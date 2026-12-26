/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
// Starts the portable PC app, and puts a downloaded update in place first. The folder's layout is
// described in PortableFolder.kt. Built by make-portable.ps1 with the C# compiler that Windows has.
//
// Every state can be read from the folders alone, so a power cut at any point is picked up at the next start:
//   app missing, old there    the exchange, or going back, was cut off: old goes back
//   old there, started there  the new version works: old is removed
//   old there, no started     the new version is still on trial
//
// The app is a window, DUMusic.exe, and its server, which ends by itself soon after the window. A version before the
// window came is one Java program.
using System;
using System.ComponentModel;
using System.Diagnostics;
using System.IO;
using System.Text;
using System.Threading;
using System.Windows.Forms;

static class Launcher
{
    const string Name = "DUMusic";
#if TEST
    const int TrialSeconds = 4;
    const int ServerSeconds = 3;
#else
    const int TrialSeconds = 180;
    const int ServerSeconds = 25;
#endif

    static readonly string Root = AppDomain.CurrentDomain.BaseDirectory.TrimEnd('\\');
    static readonly string App = Path.Combine(Root, "app");
    static readonly string Window = Path.Combine(App, Name + ".exe");
    static readonly string Server = Path.Combine(App, "runtime", "bin", Name + " Server.exe");
    static readonly string Java = Path.Combine(App, "runtime", "bin", "javaw.exe");
    static readonly string Update = Path.Combine(Root, "update");
    static readonly string New = Path.Combine(Update, "new");
    static readonly string Old = Path.Combine(Update, "old");
    static readonly string Failed = Path.Combine(Update, "failed");
    static readonly string Started = Path.Combine(Update, "started");
    static readonly string Kept = Path.Combine(Update, "data-before");
    static readonly string Restored = Path.Combine(Update, "data-restored");
    static readonly string Data = Path.Combine(Root, "data", ".simpmusic");

    [STAThread]
    static int Main(string[] args)
    {
        try
        {
            if (!CanWrite())
            {
                Say(Name + " can't write to its folder:\n" + Root + "\n\nMove the folder to a place you can write to, such as your Documents, and start it again.");
                return 1;
            }
            // A second click while the app runs: it only comes to the front.
            if (IsRunning(Window) || IsRunning(Java)) { Start(args); return 0; }
            // And a double click too many is not a second start.
            bool first;
            using (new Mutex(true, Name + Root.ToLowerInvariant().Replace('\\', '/'), out first))
            {
                if (!first) return 0;
                // Nothing is moved while a server still saves.
                if (!HasEnded(Server)) { Start(args); return 0; }
                PutUpdateInPlace();
                Process app = null;
                try { app = Start(args); }
                catch (Win32Exception) { if (!Directory.Exists(Old)) throw; }
                if (Directory.Exists(Old)) Watch(app, args);
            }
            return 0;
        }
        catch (Exception e)
        {
            Say(Name + " could not start.\n\n" + e.Message);
            return 1;
        }
    }

    static void PutUpdateInPlace()
    {
        if (!Directory.Exists(App) && Directory.Exists(Old))
        {
            if (Directory.Exists(Failed)) RestoreData();
            Move(Old, App);
        }
        if (File.Exists(Started)) FinishTrial();
        Remove(Failed);
        Remove(Restored);
        if (!Directory.Exists(New) || Directory.Exists(Old)) return;
        try
        {
            KeepData();
            Move(App, Old);
        }
        catch (Exception e)
        {
            // Nothing has changed yet: the old version starts, and the next start tries again.
            if (!(e is IOException || e is UnauthorizedAccessException)) throw;
            return;
        }
        try { Move(New, App); }
        catch { Move(Old, App); throw; }
    }

    // The new version is kept once it says it has started, and goes when it stops with an error or never says so.
    static void Watch(Process app, string[] args)
    {
        Stopwatch time = Stopwatch.StartNew();
        while (app != null && time.Elapsed.TotalSeconds < TrialSeconds)
        {
            bool stopped = app.WaitForExit(250);
            if (File.Exists(Started)) { FinishTrial(); return; }
            // Closed by the user before it could say so: the trial goes on at the next start.
            if (stopped && app.ExitCode == 0) return;
            if (stopped) break;
        }
        if (app != null && !app.HasExited) { app.Kill(); app.WaitForExit(); }
        if (!HasEnded(Server)) KillServer();
        GoBack();
        Start(args);
        Say("The new version did not start, so the version before it is back. Your music and settings are as they were.");
    }

    static void GoBack()
    {
        string build = Path.Combine(App, "build.txt");
        if (File.Exists(build)) File.Copy(build, Path.Combine(Update, "failed.txt"), true);
        Move(App, Failed);
        RestoreData();
        Move(Old, App);
        Remove(Failed);
    }

    static void FinishTrial()
    {
        Remove(Old);
        Remove(Kept);
        if (!Directory.Exists(Old)) File.Delete(Started);
    }

    // A new version may change the database so that the old one can no longer open it.
    static void KeepData()
    {
        Remove(Kept);
        // What is left of an older copy must not mix with this one.
        if (Directory.Exists(Kept)) throw new IOException("can't remove " + Kept);
        if (Directory.Exists(Data)) CopyData(Data, Kept);
    }

    static void RestoreData()
    {
        if (!Directory.Exists(Kept)) return;
        Directory.CreateDirectory(Data);
        // A file only the new version made goes too: a database's -wal left beside the older database would break it.
        foreach (string file in Directory.GetFiles(Data))
        {
            string made = file;
            if (!File.Exists(Path.Combine(Kept, Path.GetFileName(made)))) Retry(delegate { File.Delete(made); });
        }
        string db = Path.Combine(Data, "db");
        Retry(delegate { if (Directory.Exists(db)) Directory.Delete(db, true); });
        CopyData(Kept, Data);
        // Renamed before it is removed: after a power cut a half removed copy must not be restored again.
        Remove(Restored);
        Move(Kept, Restored);
        Remove(Restored);
    }

    // The settings files and the database. Songs, covers and logs are not touched by a version change.
    static void CopyData(string from, string to)
    {
        Directory.CreateDirectory(to);
        foreach (string file in Directory.GetFiles(from)) File.Copy(file, Path.Combine(to, Path.GetFileName(file)), true);
        string db = Path.Combine(from, "db");
        if (!Directory.Exists(db)) return;
        Directory.CreateDirectory(Path.Combine(to, "db"));
        foreach (string file in Directory.GetFiles(db)) File.Copy(file, Path.Combine(to, "db", Path.GetFileName(file)), true);
    }

    static Process Start(string[] args)
    {
        bool window = File.Exists(Window);
        StringBuilder line = new StringBuilder(window ? "" : "@app\\java.args");
        foreach (string arg in args) line.Append(" \"").Append(arg.Replace("\"", "")).Append('"');
        ProcessStartInfo info = new ProcessStartInfo(window ? Window : Java, line.ToString());
        info.WorkingDirectory = Root;
        info.UseShellExecute = false;
        info.EnvironmentVariables["SIMPMUSIC_PORTABLE"] = Root;
        return Process.Start(info);
    }

    // Windows lets nobody write to a program that is running.
    static bool IsRunning(string program)
    {
        if (!File.Exists(program)) return false;
        try { using (File.Open(program, FileMode.Open, FileAccess.ReadWrite, FileShare.None)) return false; }
        catch (IOException) { return true; }
        catch (UnauthorizedAccessException) { return false; }
    }

    static bool HasEnded(string program)
    {
        Stopwatch time = Stopwatch.StartNew();
        while (IsRunning(program))
        {
            if (time.Elapsed.TotalSeconds > ServerSeconds) return false;
            Thread.Sleep(100);
        }
        return true;
    }

    // Only this folder's: another copy of the app may run as well.
    static void KillServer()
    {
        foreach (Process server in Process.GetProcessesByName(Path.GetFileNameWithoutExtension(Server)))
        {
            try
            {
                if (!string.Equals(server.MainModule.FileName, Server, StringComparison.OrdinalIgnoreCase)) continue;
                server.Kill();
                server.WaitForExit();
            }
            catch (Win32Exception) { }
            catch (InvalidOperationException) { }
        }
    }

    static bool CanWrite()
    {
        string test = Path.Combine(Root, "write-test-" + Process.GetCurrentProcess().Id);
        try { using (new FileStream(test, FileMode.Create, FileAccess.Write, FileShare.None, 1, FileOptions.DeleteOnClose)) return true; }
        catch (IOException) { return false; }
        catch (UnauthorizedAccessException) { return false; }
    }

    static void Move(string from, string to) { Retry(delegate { Directory.Move(from, to); }); }

    // A virus scanner can hold a new file for a moment.
    static void Retry(Action action)
    {
        for (int attempt = 0; ; attempt++)
        {
            try { action(); return; }
            catch (Exception e)
            {
                if (!(e is IOException || e is UnauthorizedAccessException) || attempt == 20) throw;
                Thread.Sleep(250);
            }
        }
    }

    static void Remove(string folder)
    {
        try { if (Directory.Exists(folder)) Directory.Delete(folder, true); }
        catch (IOException) { }
        catch (UnauthorizedAccessException) { }
    }

    static void Say(string text)
    {
#if TEST
        File.AppendAllText(Path.Combine(Root, "said.txt"), text + "\n");
#else
        MessageBox.Show(text, Name, MessageBoxButtons.OK, MessageBoxIcon.Warning);
#endif
    }
}

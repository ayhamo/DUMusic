# Makes the portable PC app: a folder, its zip and the update.json the updater reads.
#   -Window  the window's program (cargo build --release in desktopRust)
#   -Lib     the folder with the server's jar (:desktopServer:installDist)
#   -Jre     a Windows Java runtime
#   -Mpv     the folder with libmpv-2.dll
#   -Out     where the results go
# To publish, put the zip and update.json side by side at the address in fork.updateAddress (gradle.properties),
# for GitHub https://github.com/<owner>/<repository>/releases/latest/download/update.json.
param(
    [Parameter(Mandatory)][string]$Window,
    [Parameter(Mandatory)][string]$Lib,
    [Parameter(Mandatory)][string]$Jre,
    [Parameter(Mandatory)][string]$Mpv,
    [Parameter(Mandatory)][string]$Out
)
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path "$PSScriptRoot\..\..\..").Path
$versions = Get-Content "$repo\gradle\libs.versions.toml" -Raw
$version = [regex]::Match($versions, '(?m)^version-name = "(.+?)"').Groups[1].Value
$build = [int][regex]::Match($versions, '(?m)^version-code = "(\d+)"').Groups[1].Value

$folder = Join-Path $Out 'DUMusic'
if (Test-Path $folder) { throw "$folder is already there" }
$app = New-Item -ItemType Directory -Force "$folder\app"
Copy-Item $Window "$app\DUMusic.exe"
Copy-Item $Lib "$app\lib" -Recurse
Copy-Item $Jre "$app\runtime" -Recurse
# The window starts its server under this name (server/runtime.rs), so the task list shows whose it is. javaw.exe itself
# stays for the launchers of our first versions.
Copy-Item "$app\runtime\bin\javaw.exe" "$app\runtime\bin\DUMusic Server.exe"
Copy-Item $Mpv "$app\mpv" -Recurse
Copy-Item "$PSScriptRoot\java.args" $app
# In app, so an update brings the current texts.
Copy-Item "$repo\LICENSE", "$repo\NOTICES.md" $app
Copy-Item "$repo\licenses" "$app\licenses" -Recurse
Copy-Item "$repo\desktopRust\packaging\licenses\*" "$app\licenses"
[IO.File]::WriteAllText("$app\build.txt", "$build")

& "$env:WINDIR\Microsoft.NET\Framework64\v4.0.30319\csc.exe" /nologo /target:winexe /optimize "/win32icon:$repo\composeApp\icon\circle_app_icon.ico" "/out:$folder\DUMusic.exe" "$PSScriptRoot\Launcher.cs"
if ($LASTEXITCODE -ne 0) { throw 'The launcher did not compile' }
# An update only brings the app folder. The app puts this one in the launcher's place once it has started well.
New-Item -ItemType Directory "$app\launcher" | Out-Null
Copy-Item "$folder\DUMusic.exe" "$app\launcher\DUMusic.exe"

# Written entry by entry: Windows PowerShell's own zip commands put backslashes in the names.
Add-Type -AssemblyName System.IO.Compression, System.IO.Compression.FileSystem
$name = "DUMusic-$version-portable.zip"
$path = Join-Path (Resolve-Path $Out).Path $name
$zip = [IO.Compression.ZipFile]::Open($path, 'Create')
try {
    $start = (Resolve-Path $folder).Path.Length + 1
    foreach ($file in Get-ChildItem $folder -Recurse -File) {
        [void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $file.FullName, $file.FullName.Substring($start).Replace('\', '/'))
    }
} finally { $zip.Dispose() }

$json = [ordered]@{
    build   = $build
    version = $version
    file    = $name
    size    = (Get-Item $path).Length
    sha256  = (Get-FileHash $path -Algorithm SHA256).Hash.ToLowerInvariant()
} | ConvertTo-Json
[IO.File]::WriteAllText((Join-Path (Resolve-Path $Out).Path 'update.json'), $json)
Write-Output "$path ($version, build $build)"

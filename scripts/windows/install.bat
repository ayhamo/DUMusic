@echo off
REM SimpMusic Fork offline installer for Windows.
REM fork: our own names, and the package name is read from the .msix, so an installed SimpMusic stays.
REM Double-click this file. UAC will prompt for admin (needed for cert + sideload).
REM
REM Bundle requirement (same folder as this .bat):
REM   - simpmusic-fork.crt
REM   - simpmusic-fork-x64.msix     (any .msix matching simpmusic-fork-*.msix)
REM
REM Only x64 MSIX is shipped — Windows 11 ARM64 hosts run it under Prism
REM emulation. ARM64 native build is blocked upstream by a missing
REM androidx.sqlite-bundled windows-arm64 native binary.

setlocal EnableExtensions
cd /d "%~dp0"

REM --- 1. Self-elevate to admin -----------------------------------------------
net session >nul 2>&1
if %errorlevel% neq 0 (
    echo Requesting admin elevation...
    powershell -NoProfile -Command "Start-Process -FilePath '%~f0' -Verb RunAs"
    exit /b
)

echo.
echo === SimpMusic Fork offline installer ===
echo.

REM --- 2. Install cert to Trusted People (idempotent via certutil) -----------
if not exist "%~dp0simpmusic-fork.crt" (
    echo [ERROR] simpmusic-fork.crt not found next to install.bat
    pause
    exit /b 1
)

echo [1/3] Importing simpmusic-fork.crt to LocalMachine\TrustedPeople ...
certutil -addstore -f "TrustedPeople" "%~dp0simpmusic-fork.crt"
if %errorlevel% neq 0 (
    echo [ERROR] Certificate import failed.
    pause
    exit /b 1
)

REM --- 3. Find the bundled MSIX ----------------------------------------------
set "MSIX="
for %%f in ("%~dp0simpmusic-fork-*.msix") do set "MSIX=%%f"

if not defined MSIX (
    echo [ERROR] No simpmusic-fork-*.msix found in this folder.
    pause
    exit /b 1
)

REM fork: the package and app names, as the .msix itself has them
set "PACKAGE="
set "APPID="
for /f "usebackq tokens=1,2" %%a in (`powershell -NoProfile -Command "Add-Type -AssemblyName System.IO.Compression.FileSystem; $z = [IO.Compression.ZipFile]::OpenRead($env:MSIX); $r = New-Object IO.StreamReader($z.GetEntry('AppxManifest.xml').Open()); $m = [xml]$r.ReadToEnd(); $z.Dispose(); $m.Package.Identity.Name + ' ' + @($m.Package.Applications.Application)[0].Id"`) do (
    set "PACKAGE=%%a"
    set "APPID=%%b"
)
if not defined APPID (
    echo [ERROR] Cannot read "%MSIX%".
    pause
    exit /b 1
)

echo.
echo [2/3] Installing/updating MSIX: "%MSIX%"
REM -ForceUpdateFromAnyVersion overwrites an existing install in place (keeps app
REM data) even when the version is identical, so no manual uninstall is needed.
REM If that still fails (e.g. signing publisher changed), fall back to removing
REM the old package and doing a clean install.
powershell -NoProfile -ExecutionPolicy Bypass -Command ^
    "try { Add-AppxPackage -Path $env:MSIX -ForceApplicationShutdown -ForceUpdateFromAnyVersion -ErrorAction Stop; exit 0 } catch { Write-Host 'In-place update failed; removing existing SimpMusic Fork and reinstalling...'; Get-AppxPackage -Name $env:PACKAGE | Remove-AppxPackage -ErrorAction SilentlyContinue; try { Add-AppxPackage -Path $env:MSIX -ForceApplicationShutdown -ErrorAction Stop; exit 0 } catch { Write-Host $_; exit 1 } }"

if %errorlevel% neq 0 (
    echo.
    echo [ERROR] Add-AppxPackage failed. Common fixes:
    echo   - Enable 'Install apps from any source, including loose files'
    echo     ^(Settings -^> Privacy ^& security -^> For developers^)
    echo   - Restart Windows and run install.bat again
    pause
    exit /b 1
)

REM --- 4. Launch app ---------------------------------------------------------
echo.
echo [3/3] Launching SimpMusic Fork ...
powershell -NoProfile -Command "Start-Process ('shell:appsFolder\' + (Get-AppxPackage -Name $env:PACKAGE).PackageFamilyName + '!' + $env:APPID)"

echo.
echo SimpMusic Fork installed successfully.
echo To uninstall: Settings -^> Apps -^> Installed apps -^> SimpMusic Fork -^> Uninstall
echo.
pause
endlocal

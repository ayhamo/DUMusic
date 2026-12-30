# Links the Java runtime of the portable PC app: only the modules the server needs, which SimpMusic's
# desktopRust/packaging/runtime.sh lists.
#   -Jdk     an unpacked Windows JDK 21 with its jmods folder
#   -Lib     the folder with the server's jar (:desktopServer:installDist)
#   -Out     the folder it makes; give it to make-portable.ps1 as -Jre
param(
    [Parameter(Mandatory)][string]$Jdk,
    [Parameter(Mandatory)][string]$Lib,
    [Parameter(Mandatory)][string]$Out
)
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path "$PSScriptRoot\..\..\..").Path
if (Test-Path $Out) { throw "$Out is already there" }

$script = Get-Content "$repo\desktopRust\packaging\runtime.sh" -Raw
$modules = ([regex]::Matches($script, '(?m)^modules=(?:\$modules,)?([\w.,]+)\s*$') | ForEach-Object { $_.Groups[1].Value }) -join ','
foreach ($module in 'java.desktop', 'jdk.crypto.ec') {
    if ($modules.Split(',') -notcontains $module) { throw "The modules in runtime.sh could not be read: $modules" }
}

# Not compressed: the app's zip packs it better, and Java maps it without unpacking.
& "$Jdk\bin\jlink.exe" --module-path "$Jdk\jmods" --add-modules $modules --strip-debug --no-header-files --no-man-pages --output $Out
if ($LASTEXITCODE -ne 0) { throw 'jlink made no runtime' }
if (Test-Path "$Jdk\NOTICE") { Copy-Item "$Jdk\NOTICE" $Out } # Temurin has one; the licences are in legal

# The archive of preloaded classes a full Java comes with, which server.rs looks for. With G1 named, as another collector
# leaves the objects of the classes out.
& "$Out\bin\java.exe" '-XX:+UseG1GC' '-Xshare:dump'
if ($LASTEXITCODE -ne 0 -or -not (Test-Path "$Out\bin\server\classes.jsa")) { throw 'Java wrote no class archive' }
# Java makes it read-only, and then neither an update nor a delete gets rid of it.
Set-ItemProperty "$Out\bin\server\classes.jsa" IsReadOnly $false

# A library that starts to need another module would only fail in somebody's hands.
$named = & "$Jdk\bin\jdeps.exe" --multi-release 21 --ignore-missing-deps --print-module-deps "$Lib\desktopServer.jar"
if ($LASTEXITCODE -ne 0 -or -not $named) { throw 'jdeps could not read the server' }
$there = [regex]::Match((Get-Content "$Out\release" -Raw), '(?m)^MODULES="(.*?)"').Groups[1].Value.Split(' ')
$missing = @($named)[-1].Split(',') | Where-Object { $there -notcontains $_ }
if ($missing) { throw "The server needs the Java modules $($missing -join ', ') now: add them to runtime.sh" }
Write-Output "$Out ($($there.Count) modules)"

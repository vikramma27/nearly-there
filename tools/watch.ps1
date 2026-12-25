# Installs the watch app on a Galaxy Watch (Watch 4 or later) over Wi-Fi. Nothing is built or changed on this PC.
# usage: powershell -ExecutionPolicy Bypass -File tools\watch.ps1
# The steps on the watch are written in docs/WATCH.md.
param([string]$Apk = "", [string]$Pair = "", [string]$Code = "", [string]$Address = "")
$ErrorActionPreference = "Stop"
$home_ = Join-Path $env:LOCALAPPDATA "NearlyThere"
New-Item -ItemType Directory -Force $home_ | Out-Null

# 1. Google's own small tool that talks to watches and phones
$have = Get-Command adb -ErrorAction SilentlyContinue
$adb = if ($have) { $have.Source } else { Join-Path $home_ "platform-tools\adb.exe" }
if (-not (Test-Path $adb)) {
    $zip = Join-Path $home_ "platform-tools.zip"
    Write-Host "Fetching Google's platform tools (about 8 MB) ..."
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    Invoke-WebRequest "https://dl.google.com/android/repository/platform-tools-latest-windows.zip" -OutFile $zip -UseBasicParsing
    Expand-Archive $zip $home_ -Force
}
$s = Get-AuthenticodeSignature $adb
if ($s.Status -ne "Valid" -or $s.SignerCertificate.Subject -notmatch "Google LLC") { throw "adb.exe is not signed by Google. Stopped." }

# 2. The watch app from the project's page, checked against the published checksum
if (-not $Apk) {
    $page = "https://vikramma27.github.io/nearly-there-app/assets/release.json"
    $info = Invoke-RestMethod $page -UseBasicParsing
    if (-not $info.watch) { throw "The published version has no watch app yet." }
    $Apk = Join-Path $home_ "nearly-there-watch.apk"
    Write-Host "Fetching the watch app $($info.version) ..."
    Invoke-WebRequest "https://github.com/vikramma27/nearly-there-app/releases/download/v$($info.version)/nearly-there-watch.apk" -OutFile $Apk -UseBasicParsing
    if ((Get-FileHash $Apk -Algorithm SHA256).Hash -ne $info.watch) { Remove-Item $Apk; throw "The file is damaged or was changed. Stopped." }
}

# 3. Pair once, then connect
if (-not $Pair) { $Pair = Read-Host "Watch: Wireless debugging > Pair new device. Type the address with port that it shows (for example 192.168.1.20:37123)" }
if (-not $Code) { $Code = Read-Host "Type the six-digit pairing code" }
$out = & $adb pair $Pair.Trim() $Code.Trim()
Write-Host $out
if ("$out" -notmatch "Successfully paired") { throw "Pairing did not work. Is the watch on the same Wi-Fi, and is the code still on its screen?" }
if (-not $Address) { $Address = Read-Host "Go back one screen on the watch. Type the address with port under 'IP address & Port' (the port is another one)" }
$out = & $adb connect $Address.Trim()
Write-Host $out
if ("$out" -notmatch "connected to") { throw "No connection to the watch." }

# 4. Install
if ("$(& $adb -s $Address.Trim() shell getprop ro.build.characteristics)" -notmatch "watch") { throw "This is not a watch. Nothing installed." }
$out = & $adb -s $Address.Trim() install -r $Apk
Write-Host $out
if ("$out" -notmatch "Success") { throw "Not installed." }
& $adb -s $Address.Trim() shell am start -n app.nearlythere/.watch.WatchActivity | Out-Null
& $adb disconnect $Address.Trim() | Out-Null
Write-Host ""
Write-Host "Done. Nearly There is open on the watch. Now switch Wireless debugging and ADB debugging off again."

# Minamo Ledger - build, install on the phone, and grab a screenshot (Windows side).
#
#   .\deploy.ps1                     # build, install, launch, pull a screenshot
#   .\deploy.ps1 -SkipBuild          # install the existing APK and screenshot
#   .\deploy.ps1 -NoShot             # build + install only
#   .\deploy.ps1 -Tap "603,2520"     # also tap a coordinate before the screenshot
#
# Why this goes through SSH instead of `adb connect`: the phone's adb server
# (localhost:9999) is only reachable from inside Termux, so the Windows side
# ships the APK up and drives adb over the SSH session. No pairing needed.

[CmdletBinding()]
param(
    [switch]$SkipBuild,
    [switch]$NoShot,
    [string]$Tap = "",
    [string]$RemoteDir = "/data/data/com.termux/files/home",
    [string]$Package = "com.kiokunominamo.ledger",
    [string]$Activity = "com.kiokunominamo.ledger/.MainActivity",
    [string]$SshHost = "u0_a484@192.168.1.1",
    [int]$SshPort = 8022,
    [string]$SshKey = "$env:USERPROFILE\.ssh\id_ed25519_agent"
)

$ErrorActionPreference = "Stop"
$Proj = $PSScriptRoot
$ApkName = "MinamoLedger-deploy.apk"
$LocalShot = Join-Path $Proj "shots\deploy.png"

# Native commands write progress to stderr; PowerShell 5.1 turns that into a
# NativeCommandError even when redirected, which also poisons the exit code.
# So every external call goes through Start-Process with file redirection.
function Invoke-Native([string]$exe, [string[]]$arguments) {
    $o = [IO.Path]::GetTempFileName()
    $e = [IO.Path]::GetTempFileName()
    try {
        $p = Start-Process -FilePath $exe -ArgumentList $arguments -NoNewWindow -Wait -PassThru `
            -RedirectStandardOutput $o -RedirectStandardError $e
        $stdout = @(if (Test-Path $o) { Get-Content $o -ErrorAction SilentlyContinue })
        $stderr = @(if (Test-Path $e) { Get-Content $e -ErrorAction SilentlyContinue })
        $code = if ($null -eq $p.ExitCode) { 0 } else { $p.ExitCode }
        return [pscustomobject]@{ Code = $code; Out = $stdout; Err = $stderr }
    } finally {
        Remove-Item $o, $e -Force -ErrorAction SilentlyContinue
    }
}

function Quote-Arg([string]$s) {
    if ($s -match '[\s"]') { return '"' + ($s -replace '"', '\"') + '"' }
    return $s
}

function Invoke-Ssh([string]$command, [switch]$Quiet) {
    $r = Invoke-Native "ssh" @(
        "-i", $SshKey, "-p", "$SshPort",
        "-o", "IdentitiesOnly=yes", "-o", "BatchMode=yes", "-o", "StrictHostKeyChecking=accept-new",
        $SshHost, (Quote-Arg $command)
    )
    if ($r.Code -ne 0) {
        $r.Out + $r.Err | ForEach-Object { Write-Host $_ }
        throw "remote command failed (exit $($r.Code)): $command"
    }
    if (-not $Quiet) { $r.Out | ForEach-Object { Write-Host $_ } }
    return $r.Out
}

function Invoke-Scp([string]$from, [string]$to) {
    $r = Invoke-Native "scp" @(
        "-i", $SshKey, "-P", "$SshPort",
        "-o", "IdentitiesOnly=yes", "-o", "BatchMode=yes", "-o", "StrictHostKeyChecking=accept-new",
        (Quote-Arg $from), (Quote-Arg $to)
    )
    if ($r.Code -ne 0) {
        $r.Out + $r.Err | ForEach-Object { Write-Host $_ }
        throw "scp failed: $from -> $to"
    }
    return $r.Out
}

# ------------------------------------------------------------------ build
if (-not $SkipBuild) {
    Write-Host "==> build" -ForegroundColor Cyan
    & "$Proj\build.ps1" | Out-Host
    $apk = Get-ChildItem "$Proj\MinamoLedger-*.apk" | Sort-Object LastWriteTime -Descending | Select-Object -First 1
} else {
    $apk = Get-ChildItem "$Proj\MinamoLedger-*.apk" | Sort-Object LastWriteTime -Descending | Select-Object -First 1
}
if (-not $apk) { throw "no APK found - run .\build.ps1 first" }
Write-Host "==> apk: $($apk.Name) ($([math]::Round($apk.Length/1KB)) KB)" -ForegroundColor Cyan

# ------------------------------------------------------------------ ship + install
Write-Host "==> upload to $SshHost" -ForegroundColor Cyan
$staged = "$RemoteDir/$ApkName"
Invoke-Scp $apk.FullName "${SshHost}:$staged"

Write-Host "==> install" -ForegroundColor Cyan
Invoke-Ssh "adb install -r $staged < /dev/null" | Out-Null

Write-Host "==> launch" -ForegroundColor Cyan
Invoke-Ssh "adb logcat -c < /dev/null; adb shell am force-stop $Package < /dev/null; adb shell am start -n $Activity < /dev/null" -Quiet | Out-Null
Start-Sleep -Seconds 3

if ($Tap) {
    # `input tap` wants two arguments, so accept "603,2520" as well as "603 2520".
    $xy = @($Tap -split '[,;\s]+' | Where-Object { $_ -ne '' })
    if ($xy.Count -lt 2) { throw "-Tap needs two coordinates, e.g. -Tap ""603,2520""" }
    Write-Host "==> tap $($xy[0]) $($xy[1])" -ForegroundColor Cyan
    Invoke-Ssh "adb shell input tap $($xy[0]) $($xy[1]) < /dev/null" -Quiet | Out-Null
    Start-Sleep -Seconds 2
}

# ------------------------------------------------------------------ screenshot
if (-not $NoShot) {
    Write-Host "==> screenshot" -ForegroundColor Cyan
    New-Item -ItemType Directory -Force -Path (Split-Path $LocalShot) | Out-Null
    $remoteShot = "$RemoteDir/deploy.png"
    Invoke-Ssh "adb shell screencap -p /data/local/tmp/deploy.png < /dev/null; adb pull /data/local/tmp/deploy.png $remoteShot < /dev/null" -Quiet | Out-Null
    Invoke-Scp "${SshHost}:$remoteShot" $LocalShot
    Write-Host "    $LocalShot"
}

# ------------------------------------------------------------------ health
Write-Host "==> health" -ForegroundColor Cyan
$pid_ = (Invoke-Ssh "adb shell pidof $Package < /dev/null" 2>$null)
$crashes = (Invoke-Ssh "adb logcat -d -s AndroidRuntime:E < /dev/null" 2>$null)
if ([string]::IsNullOrWhiteSpace($pid_)) {
    Write-Host "PROCESS IS NOT RUNNING" -ForegroundColor Red
} else {
    Write-Host "pid $($pid_.Trim()) alive"
}
if ($crashes) {
    Write-Host "---- AndroidRuntime ----" -ForegroundColor Red
    $crashes | Select-Object -First 12 | ForEach-Object { Write-Host $_ }
} else {
    Write-Host "no AndroidRuntime errors"
}

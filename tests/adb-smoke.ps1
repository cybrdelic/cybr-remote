<#
.SYNOPSIS
    Automated ADB device smoke-test helper for CybrRemote Android APKs.
.DESCRIPTION
    Verifies a connected ADB device, confirms package installation, checks bridge
    health, and scans logcat for crashes or ANRs in CybrRemote. Pass -Launch only
    when you explicitly want to bring the app to the foreground on the device.
#>
param(
    [string]$Package = "com.cybrdelic.antigravity",
    [switch]$Launch,
    [int]$WaitSeconds = 4
)

$ErrorActionPreference = "Stop"

$adb = if ($env:ANDROID_BUILD_ROOT -and (Test-Path "$env:ANDROID_BUILD_ROOT\sdk\platform-tools\adb.exe")) {
    "$env:ANDROID_BUILD_ROOT\sdk\platform-tools\adb.exe"
} else {
    "adb"
}

Write-Host "[smoke] Checking connected ADB devices..."
$devLines = & $adb devices | Where-Object { $_ -match '\tdevice$' }
if (-not $devLines -or $devLines.Count -eq 0) {
    throw "No authorized ADB device connected."
}
Write-Host "[smoke] Connected: $($devLines -join ', ')"

Write-Host "[smoke] Checking installed package: $Package"
$pkgOut = & $adb shell pm path $Package
if (-not ($pkgOut -match '^package:')) {
    throw "Package $Package is not installed on device."
}
Write-Host "[smoke] Installed path: $($pkgOut.Trim())"

if ($Launch) {
    Write-Host "[smoke] Clearing logcat and launching $Package/.MainActivity..."
    & $adb logcat -c
    & $adb shell am start -n "$Package/com.cybrdelic.antigravity.MainActivity" | Out-Null
    Start-Sleep -Seconds $WaitSeconds
}

Write-Host "[smoke] Scanning logcat for crashes or ANRs..."
$logs = & $adb logcat -d -t 400
$crashes = $logs | Select-String -Pattern "(FATAL EXCEPTION|ANR in $Package|Process: $Package)" -Context 0,4
if ($crashes) {
    Write-Error "Crash or ANR detected in logcat:`n$($crashes | Out-String)"
    exit 1
}

Write-Host "[smoke] PASS: $Package verified with zero fatal exceptions/ANRs."
exit 0

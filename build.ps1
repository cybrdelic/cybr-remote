# Builds the CybrRemote v6.0 multi-module Kotlin + Jetpack Compose Android APK via Gradle.
# Injects optional bridge-config.json defaults via CYBR_CONFIG_DIR into BuildConfig at build time
# without ever writing secrets into tracked repository files.
param(
    [switch]$Install,
    [switch]$Launch,
    [switch]$DebugBuild,
    [string]$Device = ""
)

$ErrorActionPreference = "Stop"

$repo = $PSScriptRoot
$root = if ($env:ANDROID_BUILD_ROOT) { $env:ANDROID_BUILD_ROOT } else { "D:\android-build" }
$sdk = @($env:ANDROID_SDK_ROOT, $env:ANDROID_HOME, "$root\sdk", "C:\android-build\sdk") |
    Where-Object { $_ -and (Test-Path $_) } | Select-Object -First 1
if (-not $sdk) { throw "Android SDK not found. Set ANDROID_SDK_ROOT or ANDROID_HOME." }

$jdk = $null
if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME "bin\javac.exe"))) {
    $jdk = $env:JAVA_HOME
} else {
    $cand = Get-ChildItem "$root\jdk\*\bin\javac.exe", "C:\android-build\jdk\*\bin\javac.exe" -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($cand) { $jdk = $cand.Directory.Parent.FullName }
}
if (-not $jdk) { throw "JDK 17+ not found. Set JAVA_HOME." }

$env:JAVA_HOME = $jdk
$env:ANDROID_HOME = $sdk
$env:ANDROID_BUILD_ROOT = $root

$prevCfgDir = $env:CYBR_CONFIG_DIR
if (-not $prevCfgDir -and (Test-Path (Join-Path $repo "bridge\bridge-config.json"))) {
    $env:CYBR_CONFIG_DIR = Join-Path $repo "bridge"
}

$task = if ($DebugBuild) { ":app:assembleDebug" } else { ":app:assembleRelease" }
$apkRel = if ($DebugBuild) { "app\build\outputs\apk\debug\app-debug.apk" } else { "app\build\outputs\apk\release\app-release.apk" }

Push-Location (Join-Path $repo "android")
try {
    & .\gradlew.bat $task --no-daemon --max-workers=1 --console=plain
    if ($LASTEXITCODE -ne 0) { throw "Gradle $task failed with exit code $LASTEXITCODE" }
} finally {
    $env:CYBR_CONFIG_DIR = $prevCfgDir
    Pop-Location
}

$srcApk = Join-Path $repo "android\$apkRel"
$outDir = Join-Path $repo "build\android"
New-Item -ItemType Directory -Force $outDir | Out-Null
$dstApk = Join-Path $outDir "antigravity-remote.apk"
Copy-Item $srcApk $dstApk -Force

Write-Host ""
Write-Host ("DONE -> {0} ({1:N0} bytes)" -f $dstApk, (Get-Item $dstApk).Length)

if ($Install) {
    $adb = Join-Path $sdk "platform-tools\adb.exe"
    $adbArgs = @()
    if ($Device) { $adbArgs += @("-s", $Device) }
    Write-Host "Installing onto connected device..."
    & $adb @adbArgs install -r $dstApk
    if ($LASTEXITCODE -ne 0) { throw "adb install failed with exit code $LASTEXITCODE" }
    if ($Launch) {
        & $adb @adbArgs shell am start -n "com.cybrdelic.antigravity/com.cybrdelic.antigravity.MainActivity"
    }
}

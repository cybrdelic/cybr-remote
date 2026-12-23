# Unified test runner for CybrRemote v6.0:
# 1) Strict TypeScript typecheck, build, and all Node bridge test suites
# 2) Multi-module Kotlin/Android Gradle JVM unit test suites (with CYBR_CONFIG_DIR cleared)
param(
    [switch]$SkipNode,
    [switch]$SkipAndroid
)

$ErrorActionPreference = "Stop"

$repo = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$bridge = Join-Path $repo "bridge"
$android = Join-Path $repo "android"

function Assert-Exit($label) {
    if ($LASTEXITCODE -ne 0) {
        throw "$label failed with exit code $LASTEXITCODE"
    }
}

if (-not $SkipNode) {
    Write-Host "=== 1/2 Node Bridge TypeScript Typecheck, Build & Tests ==="
    Push-Location $bridge
    try {
        & npm run typecheck
        Assert-Exit "Bridge TypeScript typecheck"
        & npm run build
        Assert-Exit "Bridge TypeScript build"
        $subTests = Get-ChildItem (Join-Path $bridge "test") -Filter "*.test.mjs" | ForEach-Object { Join-Path "test" $_.Name }
        & node --test @subTests
        Assert-Exit "Node bridge tests"
    } finally {
        Pop-Location
    }
}

if (-not $SkipAndroid) {
    Write-Host "=== 2/2 Android Multi-Module Kotlin Unit Tests ==="
    $root = if ($env:ANDROID_BUILD_ROOT) { $env:ANDROID_BUILD_ROOT } else { "D:\android-build" }
    $sdk = @($env:ANDROID_SDK_ROOT, $env:ANDROID_HOME, "$root\sdk", "C:\android-build\sdk") |
        Where-Object { $_ -and (Test-Path $_) } | Select-Object -First 1
    if ($sdk) { $env:ANDROID_HOME = $sdk }

    if (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME "bin\javac.exe"))) {
        $cand = Get-ChildItem "$root\jdk\*\bin\javac.exe", "C:\android-build\jdk\*\bin\javac.exe" -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($cand) { $env:JAVA_HOME = $cand.Directory.Parent.FullName }
    }

    $prevCfg = $env:CYBR_CONFIG_DIR
    $env:CYBR_CONFIG_DIR = ""
    Push-Location $android
    try {
        & .\gradlew.bat :core:model:test :core:network:test :core:data:testDebugUnitTest :core:design:testDebugUnitTest :feature:home:testDebugUnitTest :feature:chat:testDebugUnitTest --no-daemon --max-workers=1 --console=plain
        Assert-Exit "Android multi-module Gradle unit tests"
    } finally {
        $env:CYBR_CONFIG_DIR = $prevCfg
        Pop-Location
    }
}

Write-Host "ALL TESTS PASSED."

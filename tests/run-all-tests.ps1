# Unified test runner for CybrRemote: runs all Node bridge tests and all 5 pure-JVM Android tests.
param(
    [string]$JsonJavaDir = "",
    [switch]$SkipNode,
    [switch]$SkipJava
)

$ErrorActionPreference = "Stop"

$repo = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$bridge = Join-Path $repo "bridge"

function Assert-Exit($label) {
    if ($LASTEXITCODE -ne 0) {
        throw "$label failed with exit code $LASTEXITCODE"
    }
}

if (-not $SkipNode) {
    Write-Host "=== 1/2 Node Bridge Typecheck, Build & Tests ==="
    Push-Location $bridge
    try {
        if (Test-Path (Join-Path $bridge "tsconfig.json")) {
            & npm run typecheck
            Assert-Exit "Bridge TypeScript typecheck"
            & npm run build
            Assert-Exit "Bridge TypeScript build"
        }
        $subTests = Get-ChildItem (Join-Path $bridge "test") -Filter "*.test.mjs" | ForEach-Object { Join-Path "test" $_.Name }
        & node --test @subTests
        Assert-Exit "Node bridge tests"
    } finally {
        Pop-Location
    }
}

if (-not $SkipJava) {
    Write-Host "=== 2/2 Java Unit Tests ==="
    $buildRoot = if ($env:ANDROID_BUILD_ROOT) { $env:ANDROID_BUILD_ROOT } else { "C:\android-build" }
    $jdk = $null
    if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME "bin\javac.exe"))) {
        $jdk = $env:JAVA_HOME
    } else {
        $cand = Get-ChildItem "$buildRoot\jdk\*\bin\javac.exe" -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($cand) { $jdk = $cand.Directory.Parent.FullName }
    }
    $javac = if ($jdk) { Join-Path $jdk "bin\javac.exe" } else { "javac" }
    $java  = if ($jdk) { Join-Path $jdk "bin\java.exe" }  else { "java" }

    # Locate org.json implementation (either JSON-java source dir or json.jar)
    $orgJsonSrc = $null
    $orgJsonJar = $null
    $dirCandidates = @($JsonJavaDir, $env:JSON_JAVA_DIR, (Join-Path $repo "build\orgjson"), (Join-Path $buildRoot "orgjson")) |
        Where-Object { $_ -and (Test-Path (Join-Path $_ "org\json\JSONObject.java")) }
    if ($dirCandidates) {
        $orgJsonSrc = @($dirCandidates)[0]
    } else {
        $cachedJar = Join-Path $repo "build\deps\json.jar"
        if (-not (Test-Path $cachedJar)) {
            New-Item -ItemType Directory -Force (Split-Path $cachedJar -Parent) | Out-Null
            Write-Host "Downloading org.json jar into build\deps\json.jar..."
            Invoke-WebRequest -UseBasicParsing -Uri "https://repo1.maven.org/maven2/org/json/json/20240303/json-20240303.jar" -OutFile $cachedJar
        }
        $orgJsonJar = $cachedJar
    }

    $outDir = Join-Path $repo "build\test-classes"
    Remove-Item $outDir -Recurse -Force -ErrorAction SilentlyContinue
    New-Item -ItemType Directory -Force $outDir | Out-Null

    $appSrc = Join-Path $repo "src\com\cybrdelic\antigravity"
    $srcs = @(
        (Join-Path $appSrc "BridgeEndpointPolicy.java"),
        (Join-Path $appSrc "ApiClient.java"),
        (Join-Path $appSrc "Models.java"),
        (Join-Path $appSrc "ProviderLimits.java"),
        (Join-Path $appSrc "UsagePercent.java")
    )
    $srcs += Get-ChildItem (Join-Path $repo "tests\android-stubs") -Recurse -Filter *.java | ForEach-Object FullName
    $srcs += Get-ChildItem (Join-Path $repo "tests") -Filter *.java | ForEach-Object FullName
    if ($orgJsonSrc) {
        $srcs += Get-ChildItem (Join-Path $orgJsonSrc "org\json") -Filter *.java | ForEach-Object FullName
        & $javac -source 17 -target 17 -d $outDir $srcs
    } else {
        & $javac -source 17 -target 17 -cp $orgJsonJar -d $outDir $srcs
    }
    Assert-Exit "Java unit test compilation"

    $cp = if ($orgJsonJar) { "$outDir;$orgJsonJar" } else { $outDir }
    $testClasses = @(
        "com.cybrdelic.antigravity.ApiClientUploadAndSseTest",
        "com.cybrdelic.antigravity.BridgeEndpointPolicyTest",
        "com.cybrdelic.antigravity.BridgeRecoveryLoopbackTest",
        "com.cybrdelic.antigravity.ConversationProgressDisplayTest",
        "com.cybrdelic.antigravity.UsagePercentTest",
        "com.cybrdelic.antigravity.PartialFeedTest"
    )
    foreach ($cls in $testClasses) {
        Write-Host "--- $cls ---"
        & $java -cp $cp $cls
        Assert-Exit $cls
    }
}

Write-Host "ALL TESTS PASSED."


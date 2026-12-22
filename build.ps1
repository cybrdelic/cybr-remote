# Hand-builds the Antigravity Native Android APK with Android SDK command-line tools.
# Injects bridge\bridge-config.json defaults into res\values\bridge_defaults.xml automatically.
param([switch]$Install, [switch]$Preview)

$ErrorActionPreference = "Stop"

$app  = $PSScriptRoot
$root = if ($env:ANDROID_BUILD_ROOT) { $env:ANDROID_BUILD_ROOT } else { "C:\android-build" }
$sdk  = @($env:ANDROID_SDK_ROOT, $env:ANDROID_HOME, "$root\sdk") |
    Where-Object { $_ -and (Test-Path $_) } | Select-Object -First 1
if (-not $sdk) { throw "Android SDK not found. Set ANDROID_SDK_ROOT or ANDROID_HOME." }

$jdk = $null
if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME "bin\javac.exe"))) {
    $jdk = $env:JAVA_HOME
} else {
    $cand = Get-ChildItem "$root\jdk\*\bin\javac.exe" -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($cand) { $jdk = $cand.Directory.Parent.FullName }
}
if (-not $jdk) {
    $javacCmd = Get-Command javac -ErrorAction SilentlyContinue
    if ($javacCmd) { $jdk = (Split-Path (Split-Path $javacCmd.Source -Parent) -Parent) }
}
if (-not $jdk) { throw "JDK 17+ not found. Set JAVA_HOME or add javac to PATH." }

$bt    = "$sdk\build-tools\35.0.0"
$plat  = "$sdk\platforms\android-35\android.jar"
$env:JAVA_HOME = $jdk

$aapt2     = "$bt\aapt2.exe"
$d8        = "$bt\d8.bat"
$zipalign  = "$bt\zipalign.exe"
$apksigner = "$bt\apksigner.bat"
$keytool   = "$jdk\bin\keytool.exe"
$javac     = "$jdk\bin\javac.exe"
$adb       = "$sdk\platform-tools\adb.exe"

# Inject bridge defaults from bridge\bridge-config.json (gitignored locally)
$cfgPath = if ($env:CYBR_CONFIG_DIR) { Join-Path $env:CYBR_CONFIG_DIR 'bridge-config.json' } else { "$app\bridge\bridge-config.json" }
$lanUrl = "http://192.168.1.100:4420"
$tsUrl  = "http://100.64.0.1:4420"
$token  = ""
if (Test-Path $cfgPath) {
    $cfg = Get-Content $cfgPath -Raw | ConvertFrom-Json
    $port = if ($cfg.port) { $cfg.port } else { 4420 }
    if ($cfg.lanHost) { $lanUrl = "http://$($cfg.lanHost):$port" }
    if ($cfg.tailscaleUrl) {
        $tsUrl = ([string]$cfg.tailscaleUrl).TrimEnd('/')
    } elseif ($cfg.tailscaleHost) {
        $rawTs = ([string]$cfg.tailscaleHost).TrimEnd('/')
        if ($rawTs -match '^https?://') { $tsUrl = $rawTs }
        elseif ($rawTs -match '\.ts\.net$') { $tsUrl = "https://$rawTs" }
        else { $tsUrl = "http://${rawTs}:${port}" }
    }
    if ($cfg.token) { $token = [string]$cfg.token }
}
$defaultsXml = @"
<resources>
    <string name="default_lan_url">$lanUrl</string>
    <string name="default_tailscale_url">$tsUrl</string>
    <string name="default_bridge_token">$token</string>
</resources>
"@
Set-Content -Path "$app\res\values\bridge_defaults.xml" -Value $defaultsXml -Encoding UTF8

$build = if ($Preview) { "$app\build\preview" } else { "$app\build\android" }
function Assert-LastExit($step) {
    if ($LASTEXITCODE -ne 0) {
        throw "$step failed with exit code $LASTEXITCODE"
    }
}
Remove-Item $build -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force "$build\compiled","$build\gen","$build\classes","$build\dex" | Out-Null

Write-Host "1/7 compile resources"
& $aapt2 compile --dir "$app\res" -o "$build\compiled\res.zip"
Assert-LastExit "aapt2 compile"

Write-Host "2/7 link resources + manifest (generates R.java)"
$manifest = "$app\AndroidManifest.xml"
$package = 'com.cybrdelic.antigravity'
$linkOptions = @()
if ($Preview) {
    $package += '.preview'
    (Get-Content $manifest -Raw).Replace('@string/app_name','CYBR Remote') | Set-Content "$build\Preview.xml"
    $manifest = "$build\Preview.xml"
    $linkOptions = @('--rename-manifest-package', $package)
}
& $aapt2 link -o "$build\base.apk" `
    -I $plat `
    --manifest $manifest @linkOptions `
    -R "$build\compiled\res.zip" `
    -A "$app\assets" `
    --java "$build\gen" `
    --auto-add-overlay `
    --min-sdk-version 29 --target-sdk-version 35
Assert-LastExit "aapt2 link"

Write-Host "3/7 javac"
$srcs = Get-ChildItem "$app\src","$build\gen" -Recurse -Filter *.java | ForEach-Object FullName
& $javac -source 17 -target 17 -cp $plat -d "$build\classes" $srcs
Assert-LastExit "javac"

Write-Host "4/7 dex (d8)"
$jar = "$jdk\bin\jar.exe"
& $jar cf "$build\classes.jar" -C "$build\classes" .
Assert-LastExit "jar"
& $d8 --min-api 29 --lib $plat --output "$build\dex" "$build\classes.jar"
Assert-LastExit "d8"

Write-Host "5/7 add classes.dex into apk"
Copy-Item "$build\base.apk" "$build\unsigned.apk" -Force
Push-Location "$build\dex"
& "$bt\aapt.exe" add "$build\unsigned.apk" classes.dex
Assert-LastExit "aapt add classes.dex"
Pop-Location

Write-Host "6/7 zipalign"
& $zipalign -f -p 4 "$build\unsigned.apk" "$build\aligned.apk"
Assert-LastExit "zipalign"

Write-Host "7/7 sign (debug keystore)"
$ksDir = if (Test-Path $root) { $root } else { $build }
$ks = Join-Path $ksDir "debug.keystore"
if (-not (Test-Path $ks)) {
    & $keytool -genkeypair -keystore $ks -alias androiddebugkey `
        -storepass android -keypass android -keyalg RSA -keysize 2048 `
        -validity 10000 -dname "CN=CybrRemote Debug, O=CybrRemote, C=US" | Out-Null
    Assert-LastExit "keytool"
}
& $apksigner sign --ks $ks --ks-pass pass:android --key-pass pass:android `
    --out "$build\antigravity-remote.apk" "$build\aligned.apk"
Assert-LastExit "apksigner"

Write-Host ""
Write-Host ("DONE -> {0}" -f "$build\antigravity-remote.apk")
(Get-Item "$build\antigravity-remote.apk").Length

if ($Install) {
    Write-Host "Installing onto connected device..."
    & $adb install -r "$build\antigravity-remote.apk"
    Assert-LastExit "adb install"
    & $adb shell am start -n "$package/com.cybrdelic.antigravity.MainActivity"
    Assert-LastExit "adb start"
}

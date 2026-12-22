$ErrorActionPreference = 'Stop'
$pkg = 'com.cybrdelic.antigravity.preview'
$out = Join-Path $PSScriptRoot '../build/preview'
function Assert-PreviewFocus {
    $focus = adb shell dumpsys window displays | Select-String 'mCurrentFocus'
    if (($focus -join ' ') -notmatch ([regex]::Escape($pkg) + '/')) {
        $focus | Select-Object -First 2 | Out-Host
        adb shell dumpsys power | Select-String 'mWakefulness=' | Select-Object -First 1 | Out-Host
        adb shell dumpsys activity activities | Select-String 'topResumedActivity' | Select-Object -First 1 | Out-Host
        adb logcat -b crash -d -t 100 | Select-String 'antigravity.preview' -Context 0,3 | Select-Object -Last 1 | Out-Host
        throw "Preview is not foreground. No input sent."
    }
}
function Save-PreviewFrame([string]$Name) {
    Assert-PreviewFocus
    adb exec-out screencap -p > "$out/$Name-full.png"
    python -c "from PIL import Image; import sys; im=Image.open(sys.argv[1]); im.thumbnail((650,1150)); im.save(sys.argv[2])" "$out/$Name-full.png" "$out/$Name.png"
    Write-Output "$Name.png"
}
function Select-ProviderTab([string]$Provider) {
    foreach ($attempt in 1..4) {
        Assert-PreviewFocus
        $raw = (adb exec-out uiautomator dump /dev/tty) -join ''
        if ($raw -notmatch '(?s)<hierarchy.*?</hierarchy>') { continue }
        $tree = [xml]$Matches[0]
        $nodes = $tree.SelectNodes("//node[@package='$pkg']")
        $node = $nodes | Where-Object { $_.text -match "^$Provider [0-9]+$" } | Select-Object -First 1
        if ($node) { break }
        if ($Provider -eq 'Codex' -and $attempt -eq 1 -and ($nodes | Where-Object {
            $_.text -match '^(Reply in this chat|Start a new chat) \(@ files, / actions\)(…|\.\.\.)?$' -or
            (!$_.text -and $_.class -like '*EditText' -and $_.hint -match '^(Reply in this chat|Start a new chat)')
        })) {
            Assert-PreviewFocus
            adb shell input keyevent KEYCODE_BACK
        }
        if ($attempt -eq 4) {
            $nodes | Where-Object { $_.class -match 'Edit|Input' -or $_.text -match 'Reply in|Start a new' } |
                Select-Object class,bounds,@{n='length';e={$_.text.Length}} | Out-Host
            Save-PreviewFrame unexpected
        }
        Start-Sleep 1
    }
    if (!$node -or $node.bounds -notmatch '\[(\d+),(\d+)\]\[(\d+),(\d+)\]') { throw "Missing $Provider count" }
    $x = ([int]$Matches[1]+[int]$Matches[3]) -shr 1
    $y = ([int]$Matches[2]+[int]$Matches[4]) -shr 1
    Write-Output $node.text
    if ($Provider -eq 'Codex') { Save-PreviewFrame home }
    Assert-PreviewFocus
    adb shell input tap $x $y
    Start-Sleep 2
    Save-PreviewFrame $Provider
}
adb shell am start -W -n "$pkg/com.cybrdelic.antigravity.MainActivity"
Start-Sleep 2
foreach ($name in 'Codex','Claude','All') { Select-ProviderTab $name }
adb shell pidof $pkg

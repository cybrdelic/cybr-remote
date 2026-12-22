param([Parameter(Mandatory)][string]$ConfigDir)
$ErrorActionPreference = 'Stop'
$cfg = Get-Content (Join-Path $ConfigDir 'bridge-config.json') -Raw | ConvertFrom-Json
function Read-BridgeEndpoint([string]$Route) {
    Invoke-RestMethod "http://127.0.0.1:$($cfg.port)/api/$Route" -Headers @{Authorization="Bearer $($cfg.token)"} -TimeoutSec 55
}
$health = Read-BridgeEndpoint health
if (!$health.authenticated -or !$health.codexEnabled -or !$health.claudeEnabled) { throw "Bridge not fully configured" }
$health | Select-Object pid,lsReachable,codexEnabled,claudeEnabled,agyReady | Format-List
foreach ($attempt in 1..8) {
    $feed = Read-BridgeEndpoint conversations
    $sources = $feed.conversations.provider
    if ($sources -contains 'codex' -and $sources -contains 'claude' -and $sources -contains 'gemini') { break }
    Start-Sleep 3
}
$limits = (Read-BridgeEndpoint usage/providers).providers
$models = (Read-BridgeEndpoint models/providers).providers
$usage = Read-BridgeEndpoint usage
$failures = @()
foreach ($source in 'codex','claude','gemini') {
    $id = if ($source -eq 'claude') { 'claude-code' } else { $source }
    $rows = @($feed.conversations | Where-Object provider -eq $source)
    $count = 0
    foreach ($row in ($rows | Select-Object -First 3)) {
        $key = [uri]::EscapeDataString($row.id)
        try {
            $page = Read-BridgeEndpoint "conversations/$key/transcript?afterStep=-1&limit=10"
            $count = $page.items.Count
            if ($count) { break }
        } catch { Write-Warning "$source transcript request failed" }
    }
    $catalog = ($models | Where-Object id -eq $id).models.Count
    $quota = ($limits | Where-Object id -eq $id).windows.Count
    $history = ($usage.byProvider | Where-Object id -eq $source).conversationCount
    "$source  chats=$($rows.Count)  transcriptItems=$count  models=$catalog  windows=$quota  usageSessions=$history"
    if (!$count -or !$catalog -or !$history) { $failures += $source }
}
if ($failures.Count) { throw "Missing live data for $failures" }

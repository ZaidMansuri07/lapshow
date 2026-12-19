# Exits 1 when a lapshow agent is already running, 0 when none is.
# Kept separate because cmd's quoting mangles this inline.
$running = @(Get-CimInstance Win32_Process -Filter "Name='node.exe'" |
    Where-Object { $_.CommandLine -like '*agent.mjs*' })
exit $(if ($running.Count -gt 0) { 1 } else { 0 })

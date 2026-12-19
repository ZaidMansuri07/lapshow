# Registers "lapshow-agent" so the agent survives reboots.
#
# Two triggers: at logon, and every ten minutes as a self-heal — the agent once
# stopped without a reboot, and a logon trigger alone would not have caught that.
# run-agent.cmd refuses to start a second agent, so the repeat is harmless.
#
# Undo with:  Unregister-ScheduledTask -TaskName lapshow-agent -Confirm:$false

$ErrorActionPreference = 'Stop'
$vbs = Join-Path $PSScriptRoot 'start-agent.vbs'
if (-not (Test-Path $vbs)) { throw "start-agent.vbs not found next to this script" }

$action = New-ScheduledTaskAction -Execute 'wscript.exe' -Argument ('"' + $vbs + '"')

$atLogon = New-ScheduledTaskTrigger -AtLogOn -User $env:USERNAME
$heal = New-ScheduledTaskTrigger -Once -At (Get-Date).AddMinutes(2) `
    -RepetitionInterval (New-TimeSpan -Minutes 10) `
    -RepetitionDuration (New-TimeSpan -Days 3650)

$settings = New-ScheduledTaskSettingsSet `
    -AllowStartIfOnBatteries `
    -DontStopIfGoingOnBatteries `
    -StartWhenAvailable `
    -MultipleInstances IgnoreNew `
    -ExecutionTimeLimit ([TimeSpan]::Zero)

Register-ScheduledTask -TaskName 'lapshow-agent' `
    -Action $action -Trigger $atLogon, $heal -Settings $settings `
    -Description 'Keeps the lapshow agent reporting this laptop to the phone app.' `
    -Force | Out-Null

$t = Get-ScheduledTask -TaskName 'lapshow-agent'
"state    : $($t.State)"
"triggers : $($t.Triggers.Count)"
"battery  : starts on battery = $(-not $t.Settings.DisallowStartIfOnBatteries), keeps running on battery = $(-not $t.Settings.StopIfGoingOnBatteries)"
"timeout  : $($t.Settings.ExecutionTimeLimit)"

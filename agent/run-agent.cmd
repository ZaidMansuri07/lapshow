@echo off
REM Starts the lapshow agent, appending to its log so a restart keeps the
REM record of why the last one stopped.
REM
REM The scheduled task also fires every 10 minutes to heal a crash, so this
REM bails out quietly when an agent is already running.
cd /d "%~dp0"

powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0agent-running.ps1"
if errorlevel 1 exit /b 0

echo. >> agent.log
echo ---- started %DATE% %TIME% ---- >> agent.log
node agent.mjs >> agent.log 2>&1

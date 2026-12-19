' Launches run-agent.cmd with no console window, so the logon task and the
' ten-minute heal never flash a black box over whatever you are doing.
Set fso = CreateObject("Scripting.FileSystemObject")
Set sh  = CreateObject("WScript.Shell")
folder  = fso.GetParentFolderName(WScript.ScriptFullName)
sh.Run """" & folder & "\run-agent.cmd""", 0, False

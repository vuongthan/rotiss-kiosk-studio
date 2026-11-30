$root = $PSScriptRoot
$pythonw = "C:\Users\Admin\AppData\Local\Python\pythoncore-3.15-64\pythonw.exe"
$serverPy = Join-Path $root "server\server.py"
$startupDir = [Environment]::GetFolderPath("Startup")
$lnkPath = Join-Path $startupDir "RotissKioskStudio.lnk"

# Startup folder shortcut (fallback)
$wsh = New-Object -ComObject WScript.Shell
$sc = $wsh.CreateShortcut($lnkPath)
$sc.TargetPath = $pythonw
$sc.Arguments = "`"$serverPy`""
$sc.WorkingDirectory = $root
$sc.WindowStyle = 7
$sc.Description = "Rotiss Kiosk Studio Silent Background Server"
$sc.Save()

# Scheduled Task running independently in interactive user session (no time limit)
$taskName = "RotissKioskStudio"
$action = New-ScheduledTaskAction -Execute $pythonw -Argument "`"$serverPy`"" -WorkingDirectory $root
$trigger = New-ScheduledTaskTrigger -AtLogOn -User $env:USERNAME
$principal = New-ScheduledTaskPrincipal -UserId "$env:USERDOMAIN\$env:USERNAME" -LogonType Interactive -RunLevel Limited
$settings = New-ScheduledTaskSettingsSet -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries -ExecutionTimeLimit ([TimeSpan]::Zero) -MultipleInstances IgnoreNew
Register-ScheduledTask -TaskName $taskName -Action $action -Trigger $trigger -Principal $principal -Settings $settings -Force | Out-Null

$urlPath = Join-Path $root "Open_Rotiss_Studio.url"
Set-Content -Path $urlPath -Value "[InternetShortcut]`r`nURL=http://localhost:8765`r`n" -Encoding ASCII

Write-Output "ScheduledTask registered: $taskName"
Write-Output "Startup shortcut created: $lnkPath"

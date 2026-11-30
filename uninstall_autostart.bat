@echo off
set "LNK=%APPDATA%\Microsoft\Windows\Start Menu\Programs\Startup\RotissKioskStudio.lnk"
if exist "%LNK%" del /f /q "%LNK%"
schtasks /end /tn "RotissKioskStudio" >nul 2>&1
schtasks /delete /tn "RotissKioskStudio" /f >nul 2>&1
powershell.exe -NoProfile -Command "Get-CimInstance Win32_Process | Where-Object { $_.CommandLine -like '*rotiss-kiosk-studio*server.py*' } | ForEach-Object { Stop-Process -Id $_.ProcessId -Force }"
echo Da go khoi dong cung Windows va dung server ngam.
pause

@echo off
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0install_autostart.ps1"
schtasks /run /tn "RotissKioskStudio" >nul 2>&1
echo Da cai dat tu khoi chay cung Windows va bat server ngam thanh cong!
pause

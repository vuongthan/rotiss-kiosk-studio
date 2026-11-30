@echo off
powershell -NoProfile -Command "$c = Get-NetTCPConnection -LocalPort 8765 -State Listen -ErrorAction SilentlyContinue; if ($c) { Stop-Process -Id $c.OwningProcess -Force }" >nul 2>&1
timeout /t 1 /nobreak >nul
start "" "C:\Users\Admin\AppData\Local\Python\pythoncore-3.15-64\pythonw.exe" "D:\AI FOLDER\rotiss-kiosk-studio\server\server.py"

@echo off
cd /d "%~dp0"
powershell -NoProfile -Command "$c = Get-NetTCPConnection -LocalPort 8765 -State Listen -ErrorAction SilentlyContinue; if ($c) { Stop-Process -Id $c.OwningProcess -Force }" >nul 2>&1
timeout /t 1 /nobreak >nul
start "" http://localhost:8765
"C:\Users\Admin\AppData\Local\Python\pythoncore-3.15-64\python.exe" server\server.py
pause

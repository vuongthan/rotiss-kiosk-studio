@echo off
cd /d "%~dp0"
start "" http://localhost:8765
"C:\Users\Admin\AppData\Local\Python\pythoncore-3.15-64\python.exe" server\server.py
pause

@echo off
chcp 65001 > nul
cd /d "%~dp0"
echo Smart Recycle server - http://localhost:18080/health
python -m uvicorn main:app --host 0.0.0.0 --port 18080
pause

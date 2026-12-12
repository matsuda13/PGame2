@echo off
setlocal
cd /d "%~dp0.."
call gradlew.bat :app:battleSimulator --console=plain
if errorlevel 1 (
    echo Simulator stopped or failed. See the message above.
    pause
)

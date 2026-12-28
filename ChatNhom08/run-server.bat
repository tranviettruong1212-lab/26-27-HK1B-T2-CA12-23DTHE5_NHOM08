@echo off
cd /d "%~dp0"
javac -encoding UTF-8 -d out-server src\g08\*.java || (pause & exit /b 1)
start "" javaw -cp out-server g08.ServerGUI

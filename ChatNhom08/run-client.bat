@echo off
cd /d "%~dp0"
javac -encoding UTF-8 -d out-client src\g08\*.java || (pause & exit /b 1)
start "" javaw -cp out-client g08.Client

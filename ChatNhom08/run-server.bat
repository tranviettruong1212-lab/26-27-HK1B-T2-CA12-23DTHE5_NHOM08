@echo off
setlocal
cd /d "%~dp0"
javac -encoding UTF-8 -d out-server src\g08\*.java || (pause & exit /b 1)
set "SERVER_CP=out-server"
if defined CHAT_JDBC_JAR set "SERVER_CP=%SERVER_CP%;%CHAT_JDBC_JAR%"
if defined CHAT_JDBC_NATIVE set "PATH=%CHAT_JDBC_NATIVE%;%PATH%"
start "" javaw -cp "%SERVER_CP%" g08.ServerGUI

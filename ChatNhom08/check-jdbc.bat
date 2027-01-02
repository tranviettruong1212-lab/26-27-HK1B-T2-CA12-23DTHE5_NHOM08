@echo off
setlocal
cd /d "%~dp0"
if not exist "%CHAT_JDBC_JAR%" (
  echo Set CHAT_JDBC_JAR to the Microsoft JDBC jar.
  exit /b 2
)
set "OUT=%TEMP%\g08-jdbc-%RANDOM%-%RANDOM%"
mkdir "%OUT%" || exit /b 1
javac -encoding UTF-8 -d "%OUT%" src\g08\DatabaseConnection.java test\g08\JdbcCheck.java || exit /b 1
if defined CHAT_JDBC_NATIVE set "PATH=%CHAT_JDBC_NATIVE%;%PATH%"
java -cp "%OUT%;%CHAT_JDBC_JAR%" g08.JdbcCheck %*
exit /b %ERRORLEVEL%

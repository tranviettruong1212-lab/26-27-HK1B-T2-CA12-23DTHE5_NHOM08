@echo off
setlocal
if not defined DB04_SRC set "DB04_SRC=%~dp0..\ChatNhom08\src"
if not exist "%DB04_SRC%\g08\DatabaseConnection.java" exit /b 2
if not exist "%DB04_SRC%\g08\dao\DaoSession.java" exit /b 2
for /f %%i in ('powershell.exe -NoProfile -Command "[guid]::NewGuid().ToString()"') do set "OUT=%TEMP%\db04-%%i"
mkdir "%OUT%" || exit /b 2
javac -encoding UTF-8 -d "%OUT%" "%DB04_SRC%\g08\DatabaseConnection.java" "%DB04_SRC%\g08\dao\*.java" "%~dp0LegacyMigration.java" || exit /b 2
java -cp "%OUT%;%CHAT_JDBC_JAR%" g08.dao.LegacyMigration "%~1" "%~2"
exit /b %errorlevel%

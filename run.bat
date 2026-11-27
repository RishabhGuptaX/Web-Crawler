@echo off
cd /d "%~dp0"
call mvn clean package
if errorlevel 1 exit /b %errorlevel%
java -jar target\advanced-web-crawler-1.2.0.jar %*

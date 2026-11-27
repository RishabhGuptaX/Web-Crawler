@echo off
setlocal
cd /d "%~dp0"
if "%CRAWLER_WATCH_INTERVAL_SECONDS%"=="" set CRAWLER_WATCH_INTERVAL_SECONDS=21600
if "%CRAWLER_WATCH_PROFILE%"=="" set CRAWLER_WATCH_PROFILE=monitor
set "BAD_INTERVAL="
for /f "delims=0123456789" %%A in ("%CRAWLER_WATCH_INTERVAL_SECONDS%") do set "BAD_INTERVAL=1"
if defined BAD_INTERVAL (
  echo CRAWLER_WATCH_INTERVAL_SECONDS must be a positive integer.
  exit /b 2
)
if %CRAWLER_WATCH_INTERVAL_SECONDS% LSS 60 (
  echo Monitoring interval must be at least 60 seconds.
  exit /b 2
)
call mvn -q package
if errorlevel 1 exit /b %errorlevel%
:loop
echo Starting monitoring profile: %CRAWLER_WATCH_PROFILE%
java -jar target\advanced-web-crawler-1.2.0.jar %* --profile %CRAWLER_WATCH_PROFILE%
echo Next crawl in %CRAWLER_WATCH_INTERVAL_SECONDS% seconds. Press Ctrl+C to stop.
timeout /t %CRAWLER_WATCH_INTERVAL_SECONDS% /nobreak >nul
goto loop

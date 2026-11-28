@echo off
rem Starts the XPLORE Admin dashboard on http://localhost:5173 and opens the browser.
rem Double-click this file. Needs Node.js. Add the word "emulator" after it to try the demo mode.
setlocal
where node >nul 2>nul
if errorlevel 1 (
  echo Node.js is not installed. Get it from https://nodejs.org and try again.
  pause
  exit /b 1
)
set URL=http://localhost:5173/
if /I "%1"=="emulator" set URL=http://localhost:5173/?emulator=1
start "XPLORE Admin server" /min node "%~dp0serve.mjs" 5173
timeout /t 1 >nul
start "" "%URL%"
echo XPLORE Admin is running at %URL%
echo Close the minimised "XPLORE Admin server" window to stop it.
pause

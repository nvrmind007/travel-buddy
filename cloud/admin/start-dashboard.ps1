# Starts the XPLORE Admin dashboard on http://localhost:5173 and opens the browser.
# Needs Node.js (https://nodejs.org). Add -Emulator to open the demo-emulator mode.
param([switch]$Emulator, [int]$Port = 5173)
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
if (-not (Get-Command node -ErrorAction SilentlyContinue)) { Write-Host "Node.js is not installed. Get it from https://nodejs.org and try again."; exit 1 }
$url = "http://localhost:$Port/"
if ($Emulator) { $url += "?emulator=1" }
$server = Start-Process -FilePath node -ArgumentList "`"$here\serve.mjs`"", $Port -PassThru -WindowStyle Minimized
Start-Sleep -Seconds 1
Start-Process $url
Write-Host "XPLORE Admin is running at $url"
Write-Host "Press Enter here to stop it."
[void][Console]::ReadLine()
Stop-Process -Id $server.Id -ErrorAction SilentlyContinue

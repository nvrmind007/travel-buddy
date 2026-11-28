<#
  Local test setup with the Firebase Emulator Suite. Uses demo project id "demo-xplore". No accounts, no cost.
  Usage (PowerShell, from anywhere):  .\cloud\scripts\setup-local.ps1
  Needs: Node 20+ and Java 17+ (Firestore emulator). Set $env:XPLORE_JAVA_HOME if Java is not on PATH.
#>
$ErrorActionPreference = 'Stop'
$cloud = Split-Path -Parent $PSScriptRoot
Set-Location $cloud

if ($env:XPLORE_JAVA_HOME) { $env:JAVA_HOME = $env:XPLORE_JAVA_HOME; $env:PATH = "$($env:XPLORE_JAVA_HOME)\bin;$env:PATH" }
elseif (Test-Path "$env:USERPROFILE\.tm_tools\jdk17.0.21_1\bin") { $env:JAVA_HOME = "$env:USERPROFILE\.tm_tools\jdk17.0.21_1"; $env:PATH = "$env:JAVA_HOME\bin;$env:PATH" }
if (-not (Get-Command java -ErrorAction SilentlyContinue)) { throw 'Java not found. Install JDK 17+ or set XPLORE_JAVA_HOME.' }

if (-not (Test-Path "$cloud\node_modules")) { Write-Host 'Installing packages...'; npm install; if ($LASTEXITCODE -ne 0) { throw 'npm install failed' } }

Write-Host 'Starting emulators (Auth 9099, Firestore 8080, Hosting 5000) in a new window...'
$cmd = "cd '$cloud'; `$env:JAVA_HOME='$env:JAVA_HOME'; `$env:PATH='$env:PATH'; npx firebase emulators:start --config firebase/firebase.json --project demo-xplore"
Start-Process powershell -ArgumentList '-NoExit', '-Command', $cmd

Write-Host 'Waiting for Firestore emulator...'
$ok = $false
for ($i = 0; $i -lt 90; $i++) {
  try { Invoke-WebRequest -UseBasicParsing http://127.0.0.1:8080 -TimeoutSec 2 | Out-Null; $ok = $true; break } catch { Start-Sleep -Seconds 2 }
}
if (-not $ok) { throw 'Emulator did not start in time.' }

Write-Host 'Seeding demo owner and demo data...'
$env:FIRESTORE_EMULATOR_HOST = '127.0.0.1:8080'; $env:FIREBASE_AUTH_EMULATOR_HOST = '127.0.0.1:9099'
node scripts/seed.mjs --emulator --email owner@xplore.test --name 'Demo Owner' --demo-data
if ($LASTEXITCODE -ne 0) { throw 'Seeding failed' }

Write-Host ''
Write-Host 'Ready. Demo owner: owner@xplore.test / demo-password-123 (emulator only).'
Write-Host 'Push Worker (optional): cd cloud\worker; copy .dev.vars.example .dev.vars; npx wrangler dev'
Write-Host 'Tests: npm run test:rules ; npm run test:worker ; npm run e2e'

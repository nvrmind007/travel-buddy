<#
  REAL hand-over deploy. Uses the COMPANY's own free accounts. Refuses to run with demo ids.
  Prerequisites (see cloud\HANDOVER.md): Firebase project on the free Spark plan, Cloudflare free account,
  cloud\config.json filled in (copy from config.example.json).
  Usage:  .\cloud\scripts\deploy.ps1            (rules + indexes + hosting + worker)
          .\cloud\scripts\deploy.ps1 -SkipWorker
  The script never reads or prints any secret. Worker secrets are typed by you into wrangler's own prompt.
#>
param([switch]$SkipWorker, [switch]$SkipHosting)
$ErrorActionPreference = 'Stop'
$cloud = Split-Path -Parent $PSScriptRoot
Set-Location $cloud

$cfgPath = Join-Path $cloud 'config.json'
if (-not (Test-Path $cfgPath)) { throw 'cloud\config.json not found. Copy config.example.json to config.json and fill it in.' }
$cfg = Get-Content $cfgPath -Raw | ConvertFrom-Json

foreach ($k in 'projectId','authDomain','apiKey','appId','messagingSenderId','workerUrl','adminOrigin') {
  $val = [string]$cfg.$k
  if ([string]::IsNullOrWhiteSpace($val) -or $val -like 'REPLACE*') { throw "config.json: '$k' is not filled in." }
}
if ($cfg.projectId -like 'demo-*' -or $cfg.projectId -eq 'demo-xplore') { throw "Refusing to deploy: projectId '$($cfg.projectId)' is a demo id. Use the company's real Firebase project id." }
if ($cfg.workerUrl -match 'localhost|127\.0\.0\.1') { throw 'Refusing to deploy: workerUrl points to localhost. Set it to the workers.dev URL (or custom domain).' }
if ($cfg.adminOrigin -match 'localhost|127\.0\.0\.1') { throw 'Refusing to deploy: adminOrigin points to localhost. Set it to https://<project>.web.app (or custom domain).' }
if ($cfg.adminOrigin -notmatch '^https://') { throw 'adminOrigin must start with https://' }

if (-not (Test-Path "$cloud\node_modules")) { npm install; if ($LASTEXITCODE -ne 0) { throw 'npm install failed' } }

Write-Host "Project: $($cfg.projectId)   Admin site: $($cfg.adminOrigin)   Worker: $($cfg.workerUrl)"
Write-Host 'Step 1: sign in to Firebase (a browser opens; use the COMPANY Google account).'
npx firebase login
if ($LASTEXITCODE -ne 0) { throw 'firebase login failed' }

Write-Host 'Step 2: deploying Firestore rules and indexes...'
npx firebase deploy --only firestore:rules,firestore:indexes --config firebase/firebase.json --project $cfg.projectId
if ($LASTEXITCODE -ne 0) { throw 'rules deploy failed' }

if (-not $SkipHosting) {
  Write-Host 'Step 3: deploying the admin dashboard (Hosting)...'
  # The dashboard reads its Firebase settings from config.json: write the public part next to the site.
  $site = Join-Path $cloud 'admin'
  $pub = @{ projectId = $cfg.projectId; authDomain = $cfg.authDomain; apiKey = $cfg.apiKey; appId = $cfg.appId; messagingSenderId = $cfg.messagingSenderId; workerUrl = $cfg.workerUrl; releaseRepo = $cfg.releaseRepo; appPackage = $cfg.appPackage } | ConvertTo-Json
  if (Test-Path $site) { Set-Content -Path (Join-Path $site 'config.public.json') -Value $pub -Encoding utf8 }
  npx firebase deploy --only hosting --config firebase/firebase.json --project $cfg.projectId
  if ($LASTEXITCODE -ne 0) { throw 'hosting deploy failed' }
}

if (-not $SkipWorker) {
  Write-Host 'Step 4: deploying the push Worker (Cloudflare free plan)...'
  Push-Location "$cloud\worker"
  try {
    npx wrangler login
    if ($LASTEXITCODE -ne 0) { throw 'wrangler login failed' }
    npx wrangler deploy --var "PROJECT_ID:$($cfg.projectId)" --var "ADMIN_ORIGIN:$($cfg.adminOrigin)"
    if ($LASTEXITCODE -ne 0) { throw 'worker deploy failed' }
    Write-Host 'Now set the two Worker secrets. Each command asks you to paste the value (it is not shown or stored in any file):'
    Write-Host '  FCM_SERVICE_ACCOUNT = whole contents of the Firebase service-account JSON'
    Write-Host '  ADMIN_ROLES         = {"owner@company.com":"OWNER"}'
    npx wrangler secret put FCM_SERVICE_ACCOUNT
    npx wrangler secret put ADMIN_ROLES
  } finally { Pop-Location }
}

Write-Host ''
Write-Host 'Last step: create the first OWNER (run once):'
Write-Host "  .\cloud\scripts\seed-admin.ps1 -Email $($cfg.firstOwnerEmail) -Name '$($cfg.firstOwnerName)' -ServiceAccount <path to downloaded key>   then delete the key file."
Write-Host 'Done. See cloud\HANDOVER.md, section "Checklist".'

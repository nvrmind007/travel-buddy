<#
  Adds (or re-adds) an OWNER entry. Two modes:
    Emulator:  .\seed-admin.ps1 -Email owner@xplore.test -Name "Demo Owner" -Emulator
    Real:      .\seed-admin.ps1 -Email owner@company.com -Name "Company Owner" -ServiceAccount C:\secure\firebase-key.json
  For the real mode, download a service-account key once (Firebase console > Project settings > Service accounts >
  Generate new private key), run this, then DELETE the key file. Never commit it.
  Other staff are added later from the dashboard by the OWNER; this script is only for the very first owner.
#>
param(
  [Parameter(Mandatory = $true)][string]$Email,
  [string]$Name = 'Owner',
  [switch]$Emulator,
  [string]$ServiceAccount
)
$ErrorActionPreference = 'Stop'
$cloud = Split-Path -Parent $PSScriptRoot
Set-Location $cloud
if ($Emulator) { node scripts/seed.mjs --emulator --email $Email --name $Name }
elseif ($ServiceAccount) { node scripts/seed.mjs --service-account $ServiceAccount --email $Email --name $Name }
else { throw 'Use -Emulator or -ServiceAccount <file>.' }
if ($LASTEXITCODE -ne 0) { throw 'Seeding failed' }

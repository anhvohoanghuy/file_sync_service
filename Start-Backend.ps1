$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
  if (!(Test-Path -LiteralPath '.env.micro')) { throw 'Run scripts/New-MicroservicesEnv.ps1 first. See MICROSERVICES.md.' }
  docker compose --env-file .env.micro -f compose.microservices.yaml up -d --wait
  exit $LASTEXITCODE
} finally { Pop-Location }
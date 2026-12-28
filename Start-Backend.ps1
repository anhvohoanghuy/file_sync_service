$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$envFile = Join-Path $root '.env'
if (Test-Path -LiteralPath $envFile) {
    foreach ($line in Get-Content -LiteralPath $envFile) {
        if ($line -match '^\s*#' -or [string]::IsNullOrWhiteSpace($line)) { continue }
        if ($line -notmatch '^([A-Za-z_][A-Za-z0-9_]*)=(.*)$') { throw "Invalid .env line (expected NAME=value)" }
        $name = $Matches[1]
        # Never override existing explicitly exported environment variables.
        if (-not [Environment]::GetEnvironmentVariable($name,'Process')) {
            [Environment]::SetEnvironmentVariable($name,$Matches[2],'Process')
        }
    }
}
if (-not $env:JWT_SECRET) { throw 'Set JWT_SECRET in the process or .env' }
Push-Location $root
try { & .\mvnw.cmd spring-boot:run; exit $LASTEXITCODE } finally { Pop-Location }

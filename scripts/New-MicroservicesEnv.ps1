# Creates only a new local env, never prints secrets. PowerShell 7 required.
param([string]$OutputFile=".env.micro")
$ErrorActionPreference='Stop'
if(Test-Path -LiteralPath $OutputFile){throw "Refusing to overwrite existing env"}
function Secret { [Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(48)).Replace('+','-').Replace('/','_').TrimEnd('=') }
$rsa=[Security.Cryptography.RSA]::Create(2048)
try {
 $lines=@('API_PORT=18080','WEB_PORT=13000','ADMIN_USERNAME=relayops','ADMIN_SECURE_COOKIE=false','GOOGLE_OAUTH_CALLBACK_URI=http://localhost:18080/auth/google/callback','GATEWAY_PUBLIC_SCHEME=http')
 foreach($name in @('AUTH_DB_ROOT_PASSWORD','AUTH_DB_PASSWORD','IDENTITY_DB_ROOT_PASSWORD','IDENTITY_DB_PASSWORD','FILES_DB_ROOT_PASSWORD','FILES_DB_PASSWORD','SECURITY_REDIS_PASSWORD','RATE_REDIS_PASSWORD','INTERNAL_SERVICE_TOKEN','MINIO_SECRET_KEY','ADMIN_PASSWORD')){$lines+="$name=$(Secret)"}
 $lines+='MINIO_ACCESS_KEY=relaymicro'
 $lines+="GATEWAY_RATE_SECRET=$([Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(48)))"
 $lines+="JWT_PRIVATE_KEY_BASE64=$([Convert]::ToBase64String($rsa.ExportPkcs8PrivateKey()))"
 $lines+="JWT_PUBLIC_KEY_BASE64=$([Convert]::ToBase64String($rsa.ExportSubjectPublicKeyInfo()))"
 [IO.File]::WriteAllLines($ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($OutputFile),$lines,[Text.UTF8Encoding]::new($false))
 Write-Host 'Created env file. Keep it private.'
} finally {$rsa.Dispose()}

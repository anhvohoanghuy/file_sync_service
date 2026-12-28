# Shared Identity / Auth 1.0.0

Maven dependency: io.github.anhvohoanghuy:identity-auth-spring:1.0.0.
Source: https://github.com/anhvohoanghuy/identity-auth (private). The vendored Maven release contains only built JARs/POMs/checksums and source commit metadata. No copied identity/auth source. Google authorization transport and app-specific security policy remain here. No shared database; user IDs, role tables, credentials and business relations remain local.

Deployment change: JWT signing secret must be set via environment, minimum 32 UTF-8 bytes, ideally random 48+ bytes. Use distinct keys per service. Old tokens intentionally stop validating because issuer and audience are now required. Re-login; no user migration or password reset is necessary. Never commit production keys or OAuth credentials. Configure rate-limits for auth ingress.

File Sync uses JWT_SECRET and GOOGLE_OAUTH_CLIENT_ID.
## Local environment
Copy .env.example to .env (never commit it). Supply the existing local DB/MinIO credentials; use unique strong values on new services, do not overwrite credentials of an existing database without a coordinated rotation. Docker Compose reads .env to start the local MinIO/MySQL/Redis dependencies. Then run the BE in Windows with ./Start-Backend.ps1; on Linux use set -a; source ./.env; set +a; ./mvnw spring-boot:run, using a trusted shell-compatible .env file and quoting values as necessary. Standalone Spring does not automatically export .env to the process. For production inject environment securely from your orchestrator. Keep database, MinIO and Redis private.

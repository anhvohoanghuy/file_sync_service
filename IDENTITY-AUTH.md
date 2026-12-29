> **Microservices branch:** see [MICROSERVICES.md](MICROSERVICES.md) for current architecture and deployment. The rest of this document records the original implementation before Auth and Identity were extracted.

# Shared Identity / Auth 1.1.0

Maven dependency: io.github.anhvohoanghuy:identity-auth-spring:1.1.0.
Source: https://github.com/anhvohoanghuy/identity-auth (private). The vendored Maven release contains only built JARs/POMs/checksums and source commit metadata. No copied identity/auth source. Google authorization transport and app-specific security policy remain here. No shared database; user IDs, role tables, credentials and business relations remain local.

Deployment change: JWT signing secret must be set via environment, minimum 32 UTF-8 bytes, ideally random 48+ bytes. Use distinct keys per service. Old tokens intentionally stop validating because issuer and audience are now required. Re-login; no user migration or password reset is necessary. Never commit production keys or OAuth credentials. Configure rate-limits for auth ingress.

File Sync uses JWT_SECRET and GOOGLE_OAUTH_CLIENT_ID.
## Local environment
Copy .env.example to .env (never commit it). Supply the existing local DB/MinIO credentials; use unique strong values on new services, do not overwrite credentials of an existing database without a coordinated rotation. Docker Compose reads .env to start the local MinIO/MySQL/Redis dependencies. Then run the BE in Windows with ./Start-Backend.ps1; on Linux use set -a; source ./.env; set +a; ./mvnw spring-boot:run, using a trusted shell-compatible .env file and quoting values as necessary. Standalone Spring does not automatically export .env to the process. For production inject environment securely from your orchestrator. Keep database, MinIO and Redis private.

## Authentication abuse guard (1.1.0)

Set the separate random AUTH_RATE_LIMIT_SECRET (minimum 32 bytes) and a unique AUTH_RATE_LIMIT_NAMESPACE per app/environment. The .env example selects Redis; for a single isolated development process only, AUTH_RATE_LIMIT_BACKEND=local works without a shared secret. Redis state uses independent IP (180), device (90), and pair (60) budgets per 60 seconds; elevated fingerprint checks at 300 auth/identity requests, hard global ceiling of 2000. All thresholds are environment-configurable. HTTP 429 includes Retry-After; Redis outage returns 503 for guarded routes, never bypasses protection. File transfers aren't counted. Browser and desktop send stable random/explicit X-Device-Id, a weak signal and never an authentication credential. OAuth polling is 3 seconds.

Reverse proxy/Cloudflare: leave AUTH_RATE_LIMIT_TRUSTED_PROXIES empty for direct traffic. Behind controlled ingress, set only the exact proxy IPs/CIDRs, configure it to sanitize X-Forwarded-For, and keep the backend private. The application ignores untrusted forwarded IP headers. Shared library documentation: https://github.com/anhvohoanghuy/identity-auth/blob/main/RATE-LIMIT.md

This protects the server's auth/identity API, not a full DDoS mitigation system. Keep Cloudflare/ingress request and connection limits, per-service secrets, and admin access controls. The File Sync upload/account transfer coordination is still single-backend-instance only.

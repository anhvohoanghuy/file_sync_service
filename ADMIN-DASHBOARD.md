> **Microservices branch:** see [MICROSERVICES.md](MICROSERVICES.md) for current architecture and deployment. The rest of this document records the original implementation before Auth and Identity were extracted.

# Relay operations dashboard

The backend serves React at /admin, e.g. http://localhost:8080/admin, using a separate, server-only operations account. It does not rely on assigning a public user role or on the ordinary JWT. No admin registration endpoint exists.

## Configure

In the backend .env / process environment:

    ADMIN_USERNAME=admin
    ADMIN_PASSWORD=<random password, 16-72 UTF-8 bytes>
    ADMIN_SECURE_COOKIE=true

For local HTTP only use ADMIN_SECURE_COOKIE=false. Leave both ADMIN_USERNAME and ADMIN_PASSWORD blank to disable this dashboard. Partial/weak configuration stops backend startup. Startup hashes the password with BCrypt; no account/password is stored in shared Identity database. Regenerate the password and restart to rotate (sessions are in-memory and expire at restart or after 30 minutes of inactivity). A bounded login attempt limit applies within the single backend instance. Do not commit .env. Do not embed admin credentials in React.

Protect the production admin route with HTTPS and preferably Cloudflare Access or private VPN; the operations account is high-privilege. For multiple replicas use sticky sessions or a shared session store and distributed admin rate limit. A secure cookie must be enabled on HTTPS production. Existing regular user JWTs do not grant admin access. CSRF protection remains enabled for admin mutations; cookies are HttpOnly and SameSite=Strict.

## Features

- Summary: user count, locked users, available files, logical bytes, pending/failed uploads, active refresh sessions. No physical MinIO bucket scan.
- Paginated/searchable users; roles and login providers shown read-only. User metadata only, no password hash, raw token or file content.
- Account lock/unlock: access and login/refresh blocked by policy-aware IdentityAccess and Google exchange; locking revokes refresh tokens. Unlock does not restore revoked sessions. Existing access JWT may work again if user is unlocked before token expiry; rotate/revoke if incident response requires permanent invalidation.
- Per-user quota: upload initiation reserves declared size under an owner-row DB lock, counting committed and pending uploads; rejects new uploads above quota. Empty quota is unlimited; zero is allowed. Does not delete files or reclaim physical MinIO storage. Already-started uploads retain prior reservation; lowering quota does not cancel them.
- Revoke refresh sessions; already-issued access JWT remains valid until expiry unless account is locked.
- Latest 100 upload metadata and admin audit records. No user login history or live device status claimed.
- Backend, DB, Redis and MinIO liveness probes on demand. MinIO liveness is not a bucket capacity probe.

The DDD admin_context has separate domain policy, application read-model port/service, persistence adapter and presentation. Shared Identity/Auth remains unchanged. DB adds file_sync_admin_policies and file_sync_admin_audit via current Hibernate update setting; backup before production schema migration. No changes to original user UUID or MinIO object keys. For large deployments add dedicated indexes and migrate admin reports to pre-aggregated projections; current aggregate queries run on metadata.

## Build

React source: client/admin-ui; built JS/CSS hosted by backend resources/static/admin/assets (committed build). To rebuild UI, from client run npm ci and npm run build:admin, then from backend run Maven verify/package. Normal web client build is separate. This route does not require the public web server to be running. The backend must have MySQL/Redis/MinIO configured normally.

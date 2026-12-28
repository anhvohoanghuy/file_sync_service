# Google identity (File Sync)

Google login is opt-in. Existing username/password login, refresh-token rotation and file owner UUIDs are unchanged.

## Configure
Create a Google Auth Platform **Web application OAuth client** dedicated to File Sync. Add exact Authorized JavaScript origins for the web UI **and the backend origin hosting the desktop login page**. Examples (only if deployed): https://sync.example.com and https://api.sync.example.com; for local development, the actual localhost ports. Configure the OAuth consent audience/test users. Google Identity Services returns an OIDC ID token, not a Google access token. No Google client secret is required by this implementation.

In the backend environment (including the Portainer stack if deploying the backend), set:
    GOOGLE_OAUTH_CLIENT_ID=<public client ID>.apps.googleusercontent.com

Leave it empty to disable Google login. Keep CORS explicitly restricted to the web frontend origin; use HTTPS outside loopback development. Do not commit OAuth tokens, Google secrets, or server JWT secrets.

## Browser
The web UI shows Google sign-in only when the configured backend reports Google enabled. Prepare a Google session, then use the Google-rendered button. The callback POSTs the signed credential + server nonce to /auth/google/login; the API verifies signature (Google JWKS, RS256), issuer, audience, expiration, subject, verified email and one-use nonce before issuing normal internal session tokens.

Accounts that already have a username/password and the same email must log in normally then select Tài khoản Google → enter current password → link Google. Backend rejects automatic email merges and requires the authenticated user's matching Google email. Existing owner UUID and files remain intact. Google-only accounts are created with USER role and a Google credential; email is marked verified in local identity only when Google is authoritative (Gmail/Workspace).

## Desktop
The React desktop option opens the system browser on the existing backend /auth/google/desktop/browser page. The native worker creates a random PKCE verifier and sends only SHA-256 challenge to the backend. Browser submits a verified OIDC credential/nonce. The native process exchanges the result once using the verifier; tokens are never in URLs and only passed in memory to the existing internal auth worker. Desktop does not embed a client secret or Google script in its local UI. Linked users maintain their existing backend data; the desktop Google profile is isolated by server + user UUID + device (new local manifest) and does not overwrite existing local-username profiles. If migrating an existing desktop profile, review the existing local manifest/duplicate paths before starting Google sync on the same roots.

## Database / deployment
Current project uses Hibernate ddl-auto=update. Credential uniqueness per user_id + auth_provider is necessary for safely linking one Google identity. Before production migration, check for existing duplicates, preserve a DB backup, then add unique constraint uk_credentials_user_provider (user_id, auth_provider) if not already present. New LOCAL usernames starting 'google:' are reserved; the existing global provider_user_id uniqueness is retained. No production schema was modified.

Challenges and pending desktop flows are bounded in-memory and expire after 5 minutes; for multiple replicas use a shared store with atomic consume and TTL and production ingress rate limits. Live Google login still requires real configured Client ID, allowed origin and Google consent. Run Maven tests and web npm test before deployment.
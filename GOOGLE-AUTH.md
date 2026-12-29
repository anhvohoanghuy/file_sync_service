> **Microservices branch:** see [MICROSERVICES.md](MICROSERVICES.md) for current architecture and deployment. The rest of this document records the original implementation before Auth and Identity were extracted.

# Google identity (File Sync)

Server-side OAuth 2.0 authorization code flow. Existing local accounts, file ownership UUIDs, internal access/refresh tokens and shared Identity/Auth module are unchanged. Old frontend credential endpoints are no longer supported.

## Google Cloud / environment

Create a **Web application** OAuth client in Google Auth Platform. Configure External audience/test users (as appropriate). Register the exact backend callback URL in Authorized redirect URIs:
- Local: http://localhost:8080/auth/google/callback
- Production example: https://api.sync.example.com/auth/google/callback (replace with actual HTTPS backend hostname).

Authorized JavaScript origins are not needed for this flow; Google scripts are no longer loaded in the web/desktop UI. The callback is not the frontend login URL. Set the backend environment:

    GOOGLE_OAUTH_CLIENT_ID=<Google Web client ID>
    GOOGLE_OAUTH_CLIENT_SECRET=<Google Web client secret>
    GOOGLE_OAUTH_CALLBACK_URI=https://api.sync.example.com/auth/google/callback

The client secret remains on backend only. Never commit .env or include secret in desktop/web build. Google is disabled unless all three are configured and callback is valid. Keep CORS restricted to the real frontend origin. Restart the backend after configuration. For a local backend, use the actual port; for server, callback must be publicly reachable through HTTPS and tunnel/Nginx.

## Flow

1. Web/native generates a random app verifier, sends SHA-256 challenge to backend start. For account linking, start requires existing authenticated user and is bound to the account UUID.
2. Browser opens BE confirmation page and chooses Continue to Google. Backend generates one-use state, nonce, provider PKCE verifier, and HttpOnly SameSite=Lax browser cookie. No user-supplied redirect URL.
3. Google returns authorization code to backend /auth/google/callback. Backend requires matching browser cookie and one-use state, consumes state, exchanges code directly with Google over HTTPS using client secret and provider PKCE, verifies RS256, issuer, aud/azp, expiry, nonce, email verified, subject.
4. Callback redirects immediately to a clean static status page with no tokens. Web/native polls exchange with original app verifier. Only the valid one-use proof receives internal AuthResponse; Google tokens/code and backend secret never reach the web or desktop login code.
5. Linking requires authenticated same owner and current local password; no auto merge solely by email. Google-only creates a USER account. Existing linked identity/UUID remains unchanged.

Desktop keeps its existing proof-bound /auth/google/desktop/start, /browser, /exchange API and native login implementation, so the same client works. Existing app backend URL must route to the updated server; use exactly the same public backend origin for browser sign-in and callback, including localhost vs 127.0.0.1.

## Production notes

Bounded in-memory flows expire after five minutes; one backend replica until distributed store is implemented. Add rate limits on start and exchange at ingress; do not log OAuth callback query string or cookies; keep HTTPS, exact allowed origins, secure secrets. User can cancel in web UI; native login remains bounded. Credential DB constraints and migration requirements documented in README-DDD.md. Test real Google login after filling credentials and exact OAuth redirect; automated tests use mocked Google provider, not a real account.

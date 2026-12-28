package org.example.file_sync_service.auth.application.port;

import java.net.URI;
import io.github.anhvohoanghuy.identityauth.identity_context.application.api.VerifiedExternalIdentity;

public interface GoogleOAuthClient {
    boolean enabled();
    URI authorize(String state,String nonce,String providerVerifier);
    VerifiedExternalIdentity exchange(String authorizationCode,String nonce,String providerVerifier);
}

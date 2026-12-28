package org.example.file_sync_service.auth.application.port;
import io.github.anhvohoanghuy.identityauth.identity_context.application.api.VerifiedExternalIdentity;
public interface GoogleTokenVerifier {
 boolean enabled();
 String clientId();
 VerifiedExternalIdentity verify(String credential,String expectedNonce);
}
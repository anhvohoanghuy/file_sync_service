package org.example.file_sync_service.auth.infrastructure.security;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import static org.junit.jupiter.api.Assertions.*;
import io.github.anhvohoanghuy.identityauth.common.exception.AppException;
class GoogleOidcTokenVerifierTest {
 private static final Instant NOW=Instant.parse("2026-12-28T01:00:00Z");
 private Jwt jwt(String iss,String aud,boolean verified,Instant expiry,String nonce){
  return Jwt.withTokenValue("test").header("alg","RS256").claim("iss",iss).claim("aud",List.of(aud)).claim("sub","123").claim("email","reader@gmail.com").claim("email_verified",verified).claim("nonce",nonce).issuedAt(NOW.minusSeconds(15)).expiresAt(expiry).build();
 }
 @Test void exactCallbackOnly(){
  assertTrue(GoogleOidcClient.validCallback("https://sync.example.com/auth/google/callback"));
  assertTrue(GoogleOidcClient.validCallback("http://localhost:8080/auth/google/callback"));
  assertFalse(GoogleOidcClient.validCallback("http://sync.example.com/auth/google/callback"));
  assertFalse(GoogleOidcClient.validCallback("https://sync.example.com/auth/google/callback?evil=1"));
 }
 @Test void acceptsValidClaims(){assertEquals("123",GoogleOidcClient.validateClaims(jwt("https://accounts.google.com","client",true,NOW.plusSeconds(60),"nonce"),"client","nonce",NOW).subject());}
 @Test void rejectsInvalidClaims(){
  assertThrows(AppException.class,()->GoogleOidcClient.validateClaims(jwt("https://evil.invalid","client",true,NOW.plusSeconds(60),"nonce"),"client","nonce",NOW));
  assertThrows(AppException.class,()->GoogleOidcClient.validateClaims(jwt("https://accounts.google.com","other",true,NOW.plusSeconds(60),"nonce"),"client","nonce",NOW));
  assertThrows(AppException.class,()->GoogleOidcClient.validateClaims(jwt("https://accounts.google.com","client",false,NOW.plusSeconds(60),"nonce"),"client","nonce",NOW));
  assertThrows(AppException.class,()->GoogleOidcClient.validateClaims(jwt("https://accounts.google.com","client",true,NOW.minusSeconds(1),"nonce"),"client","nonce",NOW));
  assertThrows(AppException.class,()->GoogleOidcClient.validateClaims(jwt("https://accounts.google.com","client",true,NOW.plusSeconds(60),"wrong"),"client","nonce",NOW));
 }
}
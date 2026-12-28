package org.example.file_sync_service.auth.infrastructure.security;
import java.time.Instant;
import java.util.Locale;
import org.example.file_sync_service.auth.application.port.GoogleTokenVerifier;
import io.github.anhvohoanghuy.identityauth.identity_context.application.api.VerifiedExternalIdentity;
import org.example.file_sync_service.common.exception.*;
import io.github.anhvohoanghuy.identityauth.common.exception.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Component;
@Component
public class GoogleOidcTokenVerifier implements GoogleTokenVerifier {
 private final String clientId;
 private final NimbusJwtDecoder decoder;
 public GoogleOidcTokenVerifier(@Value("${auth.google.client-id:}") String clientId){
  this.clientId=clientId.trim();
  this.decoder=NimbusJwtDecoder.withJwkSetUri("https://www.googleapis.com/oauth2/v3/certs").jwsAlgorithm(SignatureAlgorithm.RS256).build();
 }
 public boolean enabled(){return !clientId.isBlank();}
 public String clientId(){return clientId;}
 public VerifiedExternalIdentity verify(String credential,String expectedNonce){
  if(!enabled())throw new AppException("GOOGLE_LOGIN_DISABLED","Google login is not configured",ErrorType.SERVICE_UNAVAILABLE);
  if(credential==null||credential.isBlank()||credential.length()>16384)throw invalid();
  try{return validateClaims(decoder.decode(credential),clientId,expectedNonce,Instant.now());}
  catch(JwtException|IllegalArgumentException ex){throw invalid();}
 }
 static VerifiedExternalIdentity validateClaims(Jwt jwt,String audience,String nonce,Instant now){
  if(jwt.getIssuedAt()==null||jwt.getIssuedAt().isAfter(now.plusSeconds(60)))throw invalid();
  try{
   var g=io.github.anhvohoanghuy.identityauth.oidc.GoogleClaims.validate(jwt.getClaimAsString("iss"),jwt.getAudience(),jwt.getClaimAsString("azp"),jwt.getSubject(),
      jwt.getClaimAsString("email"),jwt.getClaimAsBoolean("email_verified"),jwt.getClaimAsString("hd"),jwt.getClaimAsString("name"),
      jwt.getClaimAsString("nonce"),jwt.getExpiresAt(),now,audience,nonce);
   return new VerifiedExternalIdentity(g.subject(),g.email(),g.name(),g.authoritativeEmail());
  }catch(IllegalArgumentException ex){throw invalid();}
 }
 private static AppException invalid(){return new AppException("GOOGLE_TOKEN_INVALID","Invalid Google credential",ErrorType.UNAUTHORIZED);}
}
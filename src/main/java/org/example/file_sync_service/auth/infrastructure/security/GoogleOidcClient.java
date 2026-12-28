package org.example.file_sync_service.auth.infrastructure.security;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import org.example.file_sync_service.auth.application.port.GoogleOAuthClient;
import org.example.file_sync_service.common.exception.*;
import io.github.anhvohoanghuy.identityauth.common.exception.*;
import io.github.anhvohoanghuy.identityauth.identity_context.application.api.VerifiedExternalIdentity;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class GoogleOidcClient implements GoogleOAuthClient {
    private final String clientId,clientSecret,callback;
    private final boolean enabled;
    private final ObjectMapper json;
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8))
        .followRedirects(HttpClient.Redirect.NEVER).build();
    private final NimbusJwtDecoder decoder=NimbusJwtDecoder.withJwkSetUri("https://www.googleapis.com/oauth2/v3/certs")
        .jwsAlgorithm(SignatureAlgorithm.RS256).build();

    public GoogleOidcClient(@Value("${auth.google.client-id:}") String clientId,
        @Value("${auth.google.client-secret:}") String clientSecret,
        @Value("${auth.google.callback-uri:}") String callback,
        ObjectMapper json){
        this.clientId=clientId;this.clientSecret=clientSecret;this.callback=callback;this.json=json;
        this.enabled=!clientId.isBlank()&&!clientSecret.isBlank()&&validCallback(callback);
    }
    static boolean validCallback(String raw){
        try {
            URI u=URI.create(raw);
            return u.getHost()!=null&&u.getUserInfo()==null&&u.getFragment()==null&&u.getQuery()==null
                &&"/auth/google/callback".equals(u.getPath())&&("https".equals(u.getScheme())
                ||("http".equals(u.getScheme())&&Set.of("localhost","127.0.0.1").contains(u.getHost())));
        } catch(IllegalArgumentException ex){return false;}
    }
    @Override public boolean enabled(){return enabled;}
    @Override public URI authorize(String state,String nonce,String providerVerifier){
        requireEnabled();
        return URI.create("https://accounts.google.com/o/oauth2/v2/auth?"+form(Map.of(
            "client_id",clientId,"redirect_uri",callback,"response_type","code","scope","openid email profile",
            "state",state,"nonce",nonce,"code_challenge",s256(providerVerifier),"code_challenge_method","S256","prompt","select_account")));
    }
    @Override public VerifiedExternalIdentity exchange(String code,String nonce,String providerVerifier){
        requireEnabled();
        if(code==null||code.isBlank()||code.length()>4096) throw invalid();
        try{
            var response=http.send(HttpRequest.newBuilder(URI.create("https://oauth2.googleapis.com/token"))
                .timeout(Duration.ofSeconds(15)).header("Content-Type","application/x-www-form-urlencoded")
                .header("Accept","application/json").POST(HttpRequest.BodyPublishers.ofString(form(Map.of(
                    "client_id",clientId,"client_secret",clientSecret,"redirect_uri",callback,
                    "grant_type","authorization_code","code",code,"code_verifier",providerVerifier)))).build(),HttpResponse.BodyHandlers.ofString());
            if(response.statusCode()!=200||response.body().length()>65536)throw invalid();
            String raw=json.readTree(response.body()).path("id_token").asText();
            if(raw.isBlank()||raw.length()>16384)throw invalid();
            Jwt jwt=decoder.decode(raw);
            return validateClaims(jwt,clientId,nonce,Instant.now());
        }catch(InterruptedException ex){Thread.currentThread().interrupt();throw invalid();}
        catch(AppException ex){throw ex;}
        catch(Exception ex){throw invalid();} // Do not attach token bodies, codes or secrets to exceptions.
    }
    static VerifiedExternalIdentity validateClaims(Jwt jwt,String clientId,String nonce,Instant now){
  if(jwt.getIssuedAt()==null||jwt.getIssuedAt().isAfter(now.plusSeconds(60)))throw invalid();
  try{
   var g=io.github.anhvohoanghuy.identityauth.oidc.GoogleClaims.validate(jwt.getClaimAsString("iss"),jwt.getAudience(),jwt.getClaimAsString("azp"),jwt.getSubject(),
      jwt.getClaimAsString("email"),jwt.getClaimAsBoolean("email_verified"),jwt.getClaimAsString("hd"),jwt.getClaimAsString("name"),
      jwt.getClaimAsString("nonce"),jwt.getExpiresAt(),now,clientId,nonce);
   return new VerifiedExternalIdentity(g.subject(),g.email(),g.name(),g.authoritativeEmail());
  }catch(IllegalArgumentException ex){throw invalid();}
 }
    public static String s256(String raw){
        try{return Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.US_ASCII)));}
        catch(java.security.NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}
    }
    private static String form(Map<String,String> args){
        return args.entrySet().stream().map(e->URLEncoder.encode(e.getKey(),StandardCharsets.UTF_8)+"="+URLEncoder.encode(e.getValue(),StandardCharsets.UTF_8)).collect(java.util.stream.Collectors.joining("&"));
    }
    private void requireEnabled(){if(!enabled)throw new AppException("GOOGLE_LOGIN_DISABLED","Google login is not configured",ErrorType.SERVICE_UNAVAILABLE);}
    private static AppException invalid(){return new AppException("GOOGLE_TOKEN_INVALID","Google authentication failed; sign in again",ErrorType.UNAUTHORIZED);}
}

package org.example.file_sync_service.auth.presentation;
import java.util.Map;
import java.nio.charset.StandardCharsets;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import io.github.anhvohoanghuy.identityauth.auth.application.TokenService;
import io.github.anhvohoanghuy.identityauth.auth.application.dto.*;
import org.example.file_sync_service.auth.application.port.GoogleTokenVerifier;
import org.example.file_sync_service.auth.application.service.GoogleDesktopSessions;
import io.github.anhvohoanghuy.identityauth.identity_context.application.api.GoogleIdentityAccess;
import org.example.file_sync_service.common.exception.*;
import io.github.anhvohoanghuy.identityauth.common.exception.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/auth/google/desktop") @RequiredArgsConstructor
public class GoogleDesktopController {
 private final GoogleDesktopSessions sessions;
 private final GoogleTokenVerifier verifier;
 private final GoogleIdentityAccess identity;
 private final TokenService tokens;
 public record Start(String challenge){}
 public record Info(String id){}
 public record Complete(String id,String credential){@Override public String toString(){return "Complete[redacted]";}}
 public record Exchange(String id,String verifier){@Override public String toString(){return "Exchange[redacted]";}}
 private void enabled(){if(!verifier.enabled())throw new AppException("GOOGLE_LOGIN_DISABLED","Google login is not configured",ErrorType.SERVICE_UNAVAILABLE);}
 @PostMapping(value="/start",consumes="application/json") public Map<String,String> start(@RequestBody Start req){enabled();return Map.of("id",sessions.start(req.challenge()));}
 @PostMapping(value="/info",consumes="application/json") public Map<String,String> info(@RequestBody Info req){enabled();return Map.of("nonce",sessions.nonce(req.id()),"clientId",verifier.clientId());}
 @PostMapping(value="/complete",consumes="application/json") public ResponseEntity<Void> complete(@RequestBody Complete req){
  enabled();sessions.complete(req.id(),verifier.verify(req.credential(),sessions.nonce(req.id())));return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
 }
 @PostMapping(value="/exchange",consumes="application/json") public ResponseEntity<AuthResponse> exchange(@RequestBody Exchange req,HttpServletRequest http){
  enabled();var found=sessions.exchange(req.id(),req.verifier());if(found.isEmpty())return ResponseEntity.accepted().cacheControl(CacheControl.noStore()).build();
  return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(tokens.generateAccessToken(identity.loginOrRegister(found.get()).principal(),new AuthRequestMetadata(http.getRemoteAddr(),http.getHeader("User-Agent"))));
 }
 @GetMapping(value="/browser",produces="text/html;charset=UTF-8") public ResponseEntity<String> page() throws java.io.IOException{
  enabled();return ResponseEntity.ok().header("Referrer-Policy","no-referrer").header("Content-Security-Policy","default-src 'none'; script-src 'self' https://accounts.google.com/gsi/client; frame-src https://accounts.google.com/gsi/; connect-src 'self' https://accounts.google.com/gsi/; style-src 'unsafe-inline' https://accounts.google.com/gsi/style; base-uri 'none'; frame-ancestors 'none'; form-action 'none'").header("Cross-Origin-Opener-Policy","same-origin-allow-popups").cacheControl(CacheControl.noStore()).body(resource("google-desktop.html"));
 }
 @GetMapping(value="/page.js",produces="text/javascript;charset=UTF-8") public ResponseEntity<String> js() throws java.io.IOException{return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(resource("google-desktop.js"));}
 private String resource(String name)throws java.io.IOException{try(var in=getClass().getResourceAsStream("/google-auth/"+name)){if(in==null)throw new java.io.FileNotFoundException(name);return new String(in.readAllBytes(),StandardCharsets.UTF_8);}}
}
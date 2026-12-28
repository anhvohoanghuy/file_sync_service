package org.example.file_sync_service.auth.presentation;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import io.github.anhvohoanghuy.identityauth.auth.application.AuthService;
import io.github.anhvohoanghuy.identityauth.auth.application.dto.*;
import org.example.file_sync_service.auth.application.port.GoogleTokenVerifier;
import org.example.file_sync_service.auth.application.service.GoogleLoginChallenges;
import io.github.anhvohoanghuy.identityauth.auth.domain.model.AuthType;
import io.github.anhvohoanghuy.identityauth.auth.infrastructure.security.CustomUserDetails;
import io.github.anhvohoanghuy.identityauth.identity_context.application.api.GoogleIdentityAccess;
import org.example.file_sync_service.common.exception.*;
import io.github.anhvohoanghuy.identityauth.common.exception.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/auth/google") @RequiredArgsConstructor
public class GoogleAuthController{
 private final AuthService auth;
 private final GoogleTokenVerifier verifier;
 private final GoogleLoginChallenges challenges;
 private final GoogleIdentityAccess accounts;
 public record Login(String credential,String nonce){@Override public String toString(){return "GoogleLogin[redacted]";}}
 public record Link(String credential,String nonce,String password){@Override public String toString(){return "GoogleLink[redacted]";}}
 @GetMapping("/config") public Map<String,Object> config(){return Map.of("enabled",verifier.enabled(),"clientId",verifier.enabled()?verifier.clientId():"");}
 @PostMapping("/challenge") public Map<String,String> challenge(){
  if(!verifier.enabled())throw new AppException("GOOGLE_LOGIN_DISABLED","Google login is not configured",ErrorType.SERVICE_UNAVAILABLE);
  return Map.of("nonce",challenges.issue());
 }
 @PostMapping(value="/login",consumes="application/json") public AuthResponse login(@RequestBody Login req,HttpServletRequest http){
  var ar=new AuthRequest(AuthType.GOOGLE,null,null,req.credential(),new AuthRequestMetadata(http.getRemoteAddr(),http.getHeader("User-Agent")));ar.setNonce(req.nonce());return auth.login(ar);
 }
 @PostMapping(value="/link",consumes="application/json") public ResponseEntity<Void> link(@AuthenticationPrincipal CustomUserDetails principal,@RequestBody Link req){
  if(principal==null)throw new AppException("UNAUTHENTICATED","Authentication required",ErrorType.UNAUTHORIZED);
  var google=verifier.verify(req.credential(),req.nonce());challenges.consume(req.nonce());accounts.link(principal.getId(),req.password(),google);return ResponseEntity.noContent().build();
 }
}
package org.example.file_sync_service.auth.presentation;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.time.Duration;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import io.github.anhvohoanghuy.identityauth.auth.application.TokenService;
import io.github.anhvohoanghuy.identityauth.auth.application.dto.*;
import io.github.anhvohoanghuy.identityauth.auth.infrastructure.security.CustomUserDetails;
import io.github.anhvohoanghuy.identityauth.identity_context.application.api.GoogleIdentityAccess;
import io.github.anhvohoanghuy.identityauth.common.exception.*;
import org.example.file_sync_service.auth.application.service.GoogleDesktopSessions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/auth/google") @RequiredArgsConstructor
public class GoogleAuthController {
 private final GoogleDesktopSessions flows;
 private final GoogleIdentityAccess identity;
 private final TokenService tokens;
 private final io.github.anhvohoanghuy.identityauth.identity_context.application.api.IdentityAccess activeIdentity;
 @Value("${auth.google.callback-uri:}") private String callback;
 private static final String COOKIE="FS_GOOGLE_BROWSER", CONFIRM_COOKIE="FS_GOOGLE_CONFIRM";
 public record Start(String challenge){}
 public record Exchange(String id,String verifier){@Override public String toString(){return "Exchange[redacted]";}}
 public record LinkExchange(String id,String verifier,String password){@Override public String toString(){return "LinkExchange[redacted]";}}
 @GetMapping("/config") public ResponseEntity<Map<String,Object>> config(){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("enabled",flows.enabled()));}
 @PostMapping(value={"/start","/desktop/start"},consumes="application/json") public ResponseEntity<Map<String,String>> start(@RequestBody Start req){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("id",flows.start(req.challenge(),null)));}
 @PostMapping(value="/link/start",consumes="application/json") public ResponseEntity<Map<String,String>> linkStart(@AuthenticationPrincipal CustomUserDetails principal,@RequestBody Start req){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("id",flows.start(req.challenge(),owner(principal))));}
 @GetMapping(value={"/browser","/desktop/browser"},produces="text/html;charset=UTF-8") public ResponseEntity<String> page(@RequestParam String flow){
  String proof=flows.prepareBrowser(flow);
  if(!flow.matches("[A-Za-z0-9_-]{43}"))throw new AppException("GOOGLE_FLOW_INVALID","Invalid flow",ErrorType.UNAUTHORIZED);
  return html("<h1>File Sync – Google sign-in</h1><p>Continue only if you initiated this sign-in in File Sync. Otherwise close this page.</p><form method='post' action='/auth/google/authorize'><input type='hidden' name='flow' value='"+flow+"'><button type='submit'>Continue to Google</button></form>",cookie(CONFIRM_COOKIE,proof,Duration.ofMinutes(5)));
 }
 @PostMapping(value="/authorize",consumes="application/x-www-form-urlencoded") public ResponseEntity<Void> authorize(@RequestParam String flow,@CookieValue(name=CONFIRM_COOKIE,required=false) String confirmation){
  var a=flows.authorize(flow,confirmation);
  return ResponseEntity.status(HttpStatus.SEE_OTHER).location(a.url()).header(HttpHeaders.SET_COOKIE,cookie(COOKIE,a.browserProof(),Duration.ofMinutes(5)),cookie(CONFIRM_COOKIE,"",Duration.ZERO)).header("Referrer-Policy","no-referrer").cacheControl(CacheControl.noStore()).build();
 }
 @GetMapping("/callback") public ResponseEntity<Void> callback(@RequestParam(required=false) String state,@RequestParam(required=false) String code,@RequestParam(required=false) String error,@CookieValue(name=COOKIE,required=false) String browserProof){
  boolean ok=flows.callback(state,code,error,browserProof);
  return ResponseEntity.status(HttpStatus.SEE_OTHER).location(URI.create("/auth/google/result?status="+(ok?"ok":"failed"))).header(HttpHeaders.SET_COOKIE,cookie(COOKIE,"",Duration.ZERO)).header("Referrer-Policy","no-referrer").cacheControl(CacheControl.noStore()).build();
 }
 @GetMapping(value="/result",produces="text/html;charset=UTF-8") public ResponseEntity<String> result(@RequestParam String status){
  return html("ok".equals(status)?"<h1>Google verified</h1><p>Return to File Sync to finish sign-in. You may close this page.</p>":"<h1>Google sign-in unsuccessful</h1><p>Return to File Sync and try again.</p>",null);
 }
 @PostMapping(value={"/exchange","/desktop/exchange"},consumes="application/json") public ResponseEntity<AuthResponse> exchange(@RequestBody Exchange req,HttpServletRequest http){
  var found=flows.exchange(req.id(),req.verifier(),null);
  if(found.isEmpty())return ResponseEntity.accepted().cacheControl(CacheControl.noStore()).build();
  var account=identity.loginOrRegister(found.get()).principal();
  var active=activeIdentity.findById(account.id()).orElseThrow(()->new AppException("ACCOUNT_LOCKED","Account locked",ErrorType.FORBIDDEN));
  return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(tokens.generateAccessToken(active,new AuthRequestMetadata(http.getRemoteAddr(),http.getHeader("User-Agent"))));
 }
 @PostMapping(value="/link/exchange",consumes="application/json") public ResponseEntity<Void> link(@AuthenticationPrincipal CustomUserDetails principal,@RequestBody LinkExchange req){
  var id=owner(principal);var found=flows.exchange(req.id(),req.verifier(),id);
  if(found.isEmpty())return ResponseEntity.accepted().cacheControl(CacheControl.noStore()).build();
  identity.link(id,req.password(),found.get());return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
 }
 private java.util.UUID owner(CustomUserDetails p){if(p==null)throw new AppException("UNAUTHENTICATED","Authentication required",ErrorType.UNAUTHORIZED);return p.getId();}
 private String cookie(String name,String value,Duration age){return ResponseCookie.from(name,value).httpOnly(true).secure(callback.startsWith("https://")).sameSite("Lax").path("/auth/google").maxAge(age).build().toString();}
 private ResponseEntity<String> html(String body,String cookie){
  var response=ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("Referrer-Policy","no-referrer").header("Content-Security-Policy","default-src 'none'; base-uri 'none'; frame-ancestors 'none'; form-action 'self'").header("X-Content-Type-Options","nosniff");
  if(cookie!=null)response.header(HttpHeaders.SET_COOKIE,cookie);
  return response.body("<!doctype html><html lang='en'><meta charset='utf-8'><title>File Sync</title><body>"+body+"</body></html>");
 }
}

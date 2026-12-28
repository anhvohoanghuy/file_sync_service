package org.example.file_sync_service.auth.application.service;
import org.junit.jupiter.api.Test;
import java.net.URI;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import io.github.anhvohoanghuy.identityauth.common.exception.AppException;
import io.github.anhvohoanghuy.identityauth.identity_context.application.api.VerifiedExternalIdentity;
import org.example.file_sync_service.auth.application.port.GoogleOAuthClient;
class GoogleDesktopSessionsTest {
 private final VerifiedExternalIdentity identity=new VerifiedExternalIdentity("provider","test@gmail.com","Test",true);
 private final GoogleOAuthClient google=new GoogleOAuthClient(){
  public boolean enabled(){return true;}
  public URI authorize(String state,String nonce,String verifier){assertNotNull(nonce);assertNotNull(verifier);return URI.create("https://accounts.google.com/auth?state="+state);}
  public VerifiedExternalIdentity exchange(String code,String nonce,String verifier){assertEquals("code",code);assertNotNull(nonce);assertNotNull(verifier);return identity;}
 };
 @Test void requiresBrowserProofAndVerifierAndConsumesApprovalOnce(){
  var flow=new GoogleDesktopSessions(google);String verifier="a".repeat(43);UUID owner=UUID.randomUUID();String id=flow.start(GoogleDesktopSessions.sha256(verifier),owner);
  assertTrue(flow.exchange(id,verifier,owner).isEmpty());String confirmation=flow.prepareBrowser(id);assertThrows(AppException.class,()->flow.authorize(id,"wrong"));var a=flow.authorize(id,confirmation);String state=a.url().getQuery().split("=")[1];
  assertThrows(AppException.class,()->flow.authorize(id,confirmation));
  assertThrows(AppException.class,()->flow.callback(state,"code",null,"invalid"));
  assertTrue(flow.callback(state,"code",null,a.browserProof()));assertThrows(AppException.class,()->flow.callback(state,"code",null,a.browserProof()));
  assertThrows(AppException.class,()->flow.exchange(id,verifier,null));
  assertThrows(AppException.class,()->flow.exchange(id,"b".repeat(43),owner));
  assertEquals(identity,flow.exchange(id,verifier,owner).orElseThrow());assertThrows(AppException.class,()->flow.exchange(id,verifier,owner));
 }
 @Test void cancellationConsumesStateAndNeverIssuesIdentity(){
  var flow=new GoogleDesktopSessions(google);String verifier="a".repeat(43);String id=flow.start(GoogleDesktopSessions.sha256(verifier),null);String confirmation=flow.prepareBrowser(id);assertThrows(AppException.class,()->flow.authorize(id,"wrong"));var a=flow.authorize(id,confirmation);String state=a.url().getQuery().split("=")[1];
  assertFalse(flow.callback(state,null,"access_denied",a.browserProof()));assertThrows(AppException.class,()->flow.exchange(id,verifier,null));
 }
}

package org.example.file_sync_service.auth.application.service;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import io.github.anhvohoanghuy.identityauth.common.exception.AppException;
import io.github.anhvohoanghuy.identityauth.identity_context.application.api.VerifiedExternalIdentity;
class GoogleDesktopSessionsTest {
 @Test void requiresVerifierAndConsumesApprovalOnce(){
  var flow=new GoogleDesktopSessions();String verifier="a".repeat(43);String id=flow.start(GoogleDesktopSessions.sha256(verifier));
  assertNotNull(flow.nonce(id));assertTrue(flow.exchange(id,verifier).isEmpty());
  assertThrows(AppException.class,()->flow.exchange(id,"b".repeat(43)));
  var identity=new VerifiedExternalIdentity("provider","test@gmail.com","Test",true);flow.complete(id,identity);
  assertThrows(AppException.class,()->flow.complete(id,identity));
  assertThrows(AppException.class,()->flow.exchange(id,"b".repeat(43)));
  assertEquals(identity,flow.exchange(id,verifier).orElseThrow());
  assertThrows(AppException.class,()->flow.exchange(id,verifier));
 }
}
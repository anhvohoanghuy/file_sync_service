package org.example.file_sync_service.identity_context.presentation;
import io.github.anhvohoanghuy.identityauth.auth.infrastructure.security.CustomUserDetails;
import io.github.anhvohoanghuy.identityauth.identity_context.application.api.IdentityAccess;
import io.github.anhvohoanghuy.identityauth.common.exception.*;
import org.example.file_sync_service.identity_context.application.AccountLifecycleService;
import org.example.file_sync_service.identity_context.domain.AccountLifecycle;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import lombok.RequiredArgsConstructor;
@RestController @RequiredArgsConstructor
public class AccountLifecycleController {
 private final AccountLifecycleService lifecycle;private final IdentityAccess identity;
 public record DeleteRequest(String confirm,String username,String password){@Override public String toString(){return "DeleteRequest[redacted]";}}
 @DeleteMapping(value="/users/me",consumes="application/json")
 public ResponseEntity<AccountLifecycle> delete(@AuthenticationPrincipal CustomUserDetails p,@RequestBody DeleteRequest req){
  if(p==null)throw new AppException("UNAUTHENTICATED","Authentication required",ErrorType.UNAUTHORIZED);
  if(req==null||!p.getId().toString().equals(req.confirm()))throw new AppException("CONFIRM_REQUIRED","Confirm your exact account UUID",ErrorType.BAD_REQUEST);
  var verified=identity.authenticateLocal(req.username(),req.password()).filter(u->u.id().equals(p.getId()));
  if(verified.isEmpty())throw new AppException("REAUTH_REQUIRED","Confirm current local password; Google-only accounts use the admin deletion workflow",ErrorType.FORBIDDEN);
  return ResponseEntity.accepted().body(lifecycle.requestDeletion(p.getId()));
 }
}

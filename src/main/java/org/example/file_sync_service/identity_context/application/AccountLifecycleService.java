package org.example.file_sync_service.identity_context.application;
import java.time.*;
import java.util.UUID;
import io.github.anhvohoanghuy.identityauth.auth.application.TokenService;
import io.github.anhvohoanghuy.identityauth.common.exception.*;
import org.example.file_sync_service.identity_context.domain.AccountLifecycle;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import lombok.RequiredArgsConstructor;
@Service @RequiredArgsConstructor
public class AccountLifecycleService {
 private final AccountLifecyclePort store;private final AccountTransfers transfers;private final TokenService tokens;private final AccountDataCleanup cleanup;private final PlatformTransactionManager manager;
 private TransactionTemplate tx(){return new TransactionTemplate(manager);}
 public AccountLifecycle state(UUID id){return store.get(id);}
 public AccountLifecycle setLocked(UUID id,boolean locked){
  try(var freeze=transfers.freeze(id)){
   var current=store.get(id);
   if(!locked&&current.status()==AccountLifecycle.Status.LOCKED&&current.drainPending()){stop(id,freeze);current=store.get(id);}
   if(locked&&(current.status()==AccountLifecycle.Status.DELETE_PENDING||current.status()==AccountLifecycle.Status.PURGING))return current;
   return transition(id,locked?AccountLifecycle::lock:AccountLifecycle::unlock,locked,freeze);
  }
 }
 public AccountLifecycle requestDeletion(UUID id){return requestDeletionAt(id,Instant.now());}
 // Account retention always 30 days. Time/clock is not an HTTP parameter.
 AccountLifecycle requestDeletionAt(UUID id,Instant now){
  try(var freeze=transfers.freeze(id)){return transition(id,s->s.requestDeletion(now),true,freeze);}
 }
 public AccountLifecycle cancelDeletion(UUID id){
  try(var freeze=transfers.freeze(id)){return transition(id,s->s.cancelDeletion(Instant.now()),false,freeze);}
 }
 private AccountLifecycle transition(UUID id,java.util.function.UnaryOperator<AccountLifecycle> operation,boolean stop,AccountTransfers.Freeze freeze){
  tx().executeWithoutResult(ignored->{store.lockUser(id);try{var next=operation.apply(store.get(id));store.save(next);if(stop)tokens.revokeAllRefreshTokens(id);}catch(IllegalStateException e){throw conflict(e.getMessage());}});
  if(stop&&store.get(id).drainPending())stop(id,freeze);
  return store.get(id);
 }
 private boolean stop(UUID id,AccountTransfers.Freeze freeze){
  // State was already committed: access is blocked even if an I/O driver is slow to close.
  if(!freeze.cancelAndDrain(Duration.ofSeconds(30)))return false;
  try{cleanup.abortIncomplete(id);}catch(RuntimeException failure){return false;}
  tx().executeWithoutResult(ignored->{store.lockUser(id);var s=store.get(id);if(!s.active())store.save(s.stopped());});return true;
 }
 public void retryDrain(UUID id){
  try(var freeze=transfers.freeze(id)){var current=store.get(id);if(current.drainPending()&&!current.active())stop(id,freeze);}
 }
 public boolean purgeIfDue(UUID id,Instant now){
  try(var freeze=transfers.freeze(id)){
   var state=store.get(id);if(!state.due(now))return false;
   if(state.drainPending()&&!stop(id,freeze))return false;
   if(!freeze.cancelAndDrain(Duration.ofSeconds(30)))return false;
   // Claim under owner lock. Cancellation after claim is not allowed. Retry PURGING after failures/crash.
   boolean claimed=Boolean.TRUE.equals(tx().execute(ignored->{store.lockUser(id);var s=store.get(id);if(!s.due(now)||s.drainPending())return false;store.save(s.startPurge(now));return true;}));
   if(!claimed)return false;
   cleanup.purgeStorage(id); // strict: throws if ANY object/version remains or deletion fails
   tx().executeWithoutResult(ignored->{store.lockUser(id);var s=store.get(id);if(s.status()!=AccountLifecycle.Status.PURGING)throw conflict("Purge not claimed");store.purgeMetadata(id);store.save(s.deleted());});
   return true;
  }
 }
 private static AppException conflict(String text){return new AppException("ACCOUNT_LIFECYCLE_CONFLICT",text,ErrorType.CONFLICT);}
}

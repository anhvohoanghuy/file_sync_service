package org.example.file_sync_service.file_context.application.service;
import java.time.*;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.example.file_sync_service.account.application.AccountDirectory;
import org.example.file_sync_service.common.exception.*;
import org.example.file_sync_service.file_context.application.port.AccountDataCleanup;
import org.example.file_sync_service.file_context.application.port.FileOwnerMetadata;
@Service @RequiredArgsConstructor
public class AccountCleanupService {
 private final AccountDirectory accounts;
 private final AccountTransfers transfers;
 private final AccountDataCleanup cleanup;
 private final FileOwnerMetadata metadata;
 public void drain(UUID id){
  try(var freeze=transfers.freeze(id)){
   if(accounts.state(id).active())throw conflict();
   if(!freeze.cancelAndDrain(Duration.ofSeconds(30)))throw unavailable();
   cleanup.abortIncomplete(id);
  }
 }
 public void purge(UUID id){
  try(var freeze=transfers.freeze(id)){
   var s=accounts.state(id);
   if(!"PURGING".equals(s.status())||s.purgeAfter()==null||Instant.now().isBefore(s.purgeAfter())||s.drainPending())throw conflict();
   if(!freeze.cancelAndDrain(Duration.ofSeconds(30)))throw unavailable();
   cleanup.purgeStorage(id);
   metadata.deleteOwnerMetadata(id);
  }
 }
 private AppException conflict(){return new AppException("ACCOUNT_LIFECYCLE_CONFLICT","Identity has not authorized cleanup",ErrorType.CONFLICT);}
 private AppException unavailable(){return new AppException("TRANSFERS_DRAIN_PENDING","Transfers are still stopping",ErrorType.SERVICE_UNAVAILABLE);}
}
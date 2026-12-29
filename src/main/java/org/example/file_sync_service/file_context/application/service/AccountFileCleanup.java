package org.example.file_sync_service.file_context.application.service;
import java.util.*;
import org.example.file_sync_service.file_context.application.port.AccountDataCleanup;
import org.example.file_sync_service.file_context.application.port.*;
import org.example.file_sync_service.file_context.domain.repository.ISyncedFileDomainRepository;
import org.example.file_sync_service.file_context.domain.model.enums.FileStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import lombok.RequiredArgsConstructor;
@Service @RequiredArgsConstructor
public class AccountFileCleanup implements AccountDataCleanup {
 private final ISyncedFileDomainRepository files;private final IFileStorageService storage;private final UploadTimeoutPort timeout;private final PartReservationPort reservations;private final UploadOperationGate gate;private final PlatformTransactionManager manager;
 private TransactionTemplate tx(){return new TransactionTemplate(manager);}
 @Override public void abortIncomplete(UUID owner){
  var ids=tx().execute(ignored->java.util.stream.Stream.of(FileStatus.PENDING,FileStatus.INITIATED,FileStatus.UPLOADING,FileStatus.VERIFYING)
   .flatMap(status->files.findAllByUserIdAndStatus(owner,status).stream()).map(f->f.getId()).distinct().toList());
  for(UUID id:ids)gate.exclusive(id,()->{tx().executeWithoutResult(ignored->files.findByIdForUpdate(id).filter(f->f.isOwnedBy(owner)&&f.isInProgress()).ifPresent(f->{
   f.markAborted();files.save(f);timeout.removeUploadTimeout(id);storage.deleteUploadParts(f.getObjectKey());reservations.clear(id);
   // An unverified compose may have produced its unique final key before being cancelled. Preserve until account purge; never delete committed data on lock.
  }));return null;});
 }
 @Override public void purgeStorage(UUID owner){storage.purgeUserObjects(owner);}
}

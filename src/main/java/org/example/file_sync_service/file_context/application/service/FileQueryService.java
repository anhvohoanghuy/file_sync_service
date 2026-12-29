package org.example.file_sync_service.file_context.application.service;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.example.file_sync_service.common.exception.AppException;
import org.example.file_sync_service.common.exception.ErrorType;
import org.example.file_sync_service.file_context.application.dto.FileDownload;
import org.example.file_sync_service.file_context.application.dto.FileMetadataResponse;
import org.example.file_sync_service.file_context.application.port.IFileStorageService;
import org.example.file_sync_service.file_context.domain.model.aggregate.SyncedFile;
import org.example.file_sync_service.file_context.domain.repository.ISyncedFileDomainRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service @RequiredArgsConstructor
public class FileQueryService {
 private final ISyncedFileDomainRepository repository;
 private final IFileStorageService storage;
 private final org.example.file_sync_service.account.application.AccountAccess accounts;
 private final org.example.file_sync_service.file_context.application.service.AccountTransfers transfers;
 @Transactional(readOnly=true) public List<FileMetadataResponse> list(UUID userId){requireOwner(userId);return repository.findAllByUserId(userId).stream().filter(f->f.isOwnedBy(userId)).sorted(Comparator.comparing(SyncedFile::getUpdatedAt).reversed()).map(FileQueryService::metadata).toList();}
 @Transactional(readOnly=true) public FileMetadataResponse get(UUID userId,UUID id){return metadata(owned(userId,id,false));}
 @Transactional(readOnly=true) public FileDownload download(UUID userId,UUID id){
  var lease=transfers.enter(userId);
  try{SyncedFile f=owned(userId,id,false);if(!f.isDownloadable())throw new AppException("FILE_NOT_AVAILABLE","File is not available for download",ErrorType.CONFLICT);
   String name=f.getRelativePath().substring(f.getRelativePath().lastIndexOf('/')+1);return new FileDownload(name,f.getSize(),lease.wrap(storage.open(f.getObjectKey()),true));
  }catch(RuntimeException failure){lease.close();throw failure;}
 }
 private SyncedFile owned(UUID owner,UUID id,boolean write){requireOwner(owner);if(id==null)throw new AppException("FILE_NOT_FOUND","File not found",ErrorType.NOT_FOUND);return (write?repository.findByIdForUpdate(id):repository.findById(id)).filter(f->f.isOwnedBy(owner)).orElseThrow(()->new AppException("FILE_NOT_FOUND","File not found",ErrorType.NOT_FOUND));}
 @Transactional public void delete(UUID userId,UUID id){SyncedFile f=owned(userId,id,true);if(f.isInProgress())throw new AppException("UPLOAD_IN_PROGRESS","Abort the active upload before deleting it",ErrorType.CONFLICT);f.markDeleted();repository.save(f);}
 private void requireOwner(UUID owner){if(owner==null)throw new AppException("UNAUTHENTICATED","Authentication is required",ErrorType.UNAUTHORIZED);accounts.requireActive(owner);}
 private static FileMetadataResponse metadata(SyncedFile f){return new FileMetadataResponse(f.getId(),f.getDeviceId(),f.getRelativePath(),f.getSize(),f.getChecksum(),f.getVersion(),f.getStatus(),f.getCreatedAt(),f.getUpdatedAt());}
}

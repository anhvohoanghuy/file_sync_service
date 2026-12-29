package org.example.file_sync_service.file_context.application.service;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.example.file_sync_service.common.exception.AppException;
import org.example.file_sync_service.common.exception.ErrorType;
import org.example.file_sync_service.file_context.application.dto.*;
import org.example.file_sync_service.file_context.application.port.IFileStorageService;
import org.example.file_sync_service.file_context.application.port.UploadTimeoutPort;
import org.example.file_sync_service.file_context.domain.model.aggregate.SyncedFile;
import org.example.file_sync_service.file_context.domain.model.enums.FileStatus;
import org.example.file_sync_service.file_context.domain.model.valueobject.RelativeFilePath;
import org.example.file_sync_service.file_context.domain.repository.ISyncedFileDomainRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service @RequiredArgsConstructor
public class FileService {
 private static final int MAX_PARTS=10_000;
 private final ISyncedFileDomainRepository fileRepository;
 private final IFileStorageService fileStorageService;
 private final UploadTimeoutPort timeout;
 private final org.example.file_sync_service.file_context.application.port.UploadAdmissionPolicy admission;
 private final UploadOperationGate uploadGate;
  private final OwnerQuotaLocks quotaLocks;
 private final org.example.file_sync_service.file_context.application.port.PartReservationPort reservations;
 private final org.springframework.transaction.PlatformTransactionManager transactions;
 private final org.example.file_sync_service.file_context.application.service.AccountTransfers transfers;
 public UploadInitiationResponse initiateMultipartUpload(UUID userId,String deviceId,UploadRequest request){
  try(var lease=transfers.enter(userId)){return quotaLocks.with(userId,()->tx().execute(ignored->{lease.check();return initiateInside(userId,deviceId,request);}));}
 }
 private UploadInitiationResponse initiateInside(UUID userId,String deviceId,UploadRequest request){
  required(userId,"USER_ID_REQUIRED");
  if(deviceId==null||deviceId.isBlank()||deviceId.length()>128||deviceId.contains("/")||deviceId.contains("\\")||deviceId.chars().anyMatch(Character::isISOControl))throw bad("INVALID_DEVICE_ID","A valid device ID is required");
  if(request==null||request.size==null||request.size<0)throw bad("INVALID_FILE_SIZE","File size must be zero or positive");
  admission.check(userId,request.size);
  RelativeFilePath location;try{location=RelativeFilePath.of(request.path,request.fileName);}catch(IllegalArgumentException ex){throw bad("INVALID_FILE_PATH",ex.getMessage());}
  String checksum=normalizedChecksum(request.checksum);RelativeFilePath chosen=location;int n=1;
  // Never overwrite a committed object when a new upload occupies the same path.
  while(fileRepository.findByLocation(userId,deviceId,chosen.value()).isPresent()){
    if(n>10000)throw conflict("LOCATION_CONFLICT","Too many conflicting paths");chosen=location.withSuffix(n++);
  }
  String warning=chosen.equals(location)?null:"A file with this location already exists; a new path was assigned: "+chosen.value();
  String key=userId+"/"+deviceId+"/"+UUID.randomUUID()+"/"+request.fileName;
  SyncedFile file=SyncedFile.register(userId,deviceId,chosen.value(),key,request.size,checksum);file.markInitiated();SyncedFile saved=fileRepository.save(file);timeout.addOrRefreshUploadTimeout(saved.getId());
  return new UploadInitiationResponse(saved.getId(),saved.getObjectKey(),fileStorageService.bucketName(),saved.getStatus(),saved.getRelativePath(),warning);
 }
 public UploadPartResponse uploadPart(UUID userId,UUID id,int partNumber,InputStream data,long size){
  if(partNumber<1||partNumber>MAX_PARTS)throw bad("INVALID_PART_NUMBER","Part number must be between 1 and 10000");
  if(data==null||size<=0||size>64L*1024*1024)throw bad("INVALID_PART_DATA","Part data must be between 1 byte and 64 MiB");
  try(var lease=transfers.enter(userId)){
  return uploadGate.part(id,partNumber,()->{
   lease.check();
   SyncedFile file=tx().execute(ignored->{
    SyncedFile found=ownedForUpdate(userId,id);
    if(!found.isAcceptingParts())throw conflict("UPLOAD_NOT_ACCEPTING_PARTS","Upload session cannot accept parts in status "+found.getStatus());
    if(size>found.getSize())throw bad("INVALID_PART_SIZE","Part cannot exceed declared file size");
    reservations.reserve(id,partNumber,size,found.getSize());
    if(found.getStatus()==FileStatus.INITIATED){found.markUploading();fileRepository.save(found);}
    return found;
   });
   timeout.addOrRefreshUploadTimeout(id);
   String etag=fileStorageService.uploadPart(file.getObjectKey(),partNumber,lease.wrap(data,false),size);
   lease.check();
   timeout.addOrRefreshUploadTimeout(id);
   return new UploadPartResponse(id,partNumber,etag,FileStatus.UPLOADING);
  });
  }
 }
 private org.springframework.transaction.support.TransactionTemplate tx(){return new org.springframework.transaction.support.TransactionTemplate(transactions);}
 public UploadCompletionResponse completeMultipartUpload(UUID userId,UUID id,CompleteUploadRequest request){
  try(var lease=transfers.enter(userId)){
  return uploadGate.exclusive(id,()->{
   lease.check();
   var expectedFailure=new java.util.concurrent.atomic.AtomicReference<UploadIntegrityException>();
   UploadCompletionResponse result=tx().execute(ignored->{try{return completeInside(userId,id,request,lease);}catch(UploadIntegrityException failure){expectedFailure.set(failure);return null;}});
   if(expectedFailure.get()!=null)throw expectedFailure.get();
   return result;
  });
  }
 }
 private UploadCompletionResponse completeInside(UUID userId,UUID id,CompleteUploadRequest request,org.example.file_sync_service.file_context.application.service.AccountTransfers.Lease lease){

  if(request==null||request.partNumbers()==null)throw bad("PARTS_REQUIRED","Part numbers are required");
  SyncedFile file=ownedForUpdate(userId,id);
  // Idempotent completion: retry following a lost HTTP response returns the verified file.
  if(file.isDownloadable())return completion(file);
  boolean empty=file.getSize()==0;List<Integer> parts=request.partNumbers();
  if(empty){if(!parts.isEmpty()||file.getStatus()!=FileStatus.INITIATED)throw conflict("UPLOAD_NOT_COMPLETABLE","Empty files need an initiated session and no parts");}
  else if(file.getStatus()!=FileStatus.UPLOADING||parts.isEmpty())throw conflict("UPLOAD_NOT_COMPLETABLE","Upload is not ready to complete");
  if(parts.size()>MAX_PARTS)throw bad("INVALID_PART_NUMBER","Too many parts");
  for(int i=0;i<parts.size();i++)if(parts.get(i)==null||parts.get(i)!=i+1)throw bad("INVALID_PART_SEQUENCE","Part numbers must be consecutive (1..n)");
  String expected=normalizedChecksum(request.expectedChecksum());String declared=file.getChecksum();
  if(expected!=null&&declared!=null&&!expected.equalsIgnoreCase(declared))throw bad("CHECKSUM_DECLARATION_MISMATCH","Completion checksum differs from the initiated upload");
  file.markVerifying();String key=file.getObjectKey();long actualSize;
  if(empty){fileStorageService.createEmpty(key);actualSize=0;}else actualSize=fileStorageService.composeParts(key,parts);
  lease.check();String actualChecksum=fileStorageService.computeChecksum(key);lease.check();String required=declared!=null?declared:expected;
  if(actualSize!=file.getSize()||(required!=null&&!required.equalsIgnoreCase(actualChecksum))){
   file.markChecksumMismatch();fileRepository.save(file);timeout.removeUploadTimeout(id);fileStorageService.deleteUploadParts(key);reservations.clear(id);fileStorageService.deleteInvalidObject(key);
   throw new UploadIntegrityException(actualSize!=file.getSize()?"SIZE_MISMATCH":"CHECKSUM_MISMATCH","Received content does not match the declared size or checksum");
  }
  file.completeUpload(actualSize,actualChecksum);SyncedFile saved=fileRepository.save(file);timeout.removeUploadTimeout(id);fileStorageService.deleteUploadParts(key);reservations.clear(id);return completion(saved);
 }
 public void abortMultipartUpload(UUID userId,UUID id){
  try(var lease=transfers.enter(userId)){
  uploadGate.exclusive(id,()->{tx().executeWithoutResult(ignored->{SyncedFile file=ownedForUpdate(userId,id);if(file.getStatus()==FileStatus.ABORTED)return;
   if(!file.isInProgress())throw conflict("UPLOAD_NOT_ABORTABLE","Upload session cannot be aborted in status "+file.getStatus());abort(file);});return null;});
  }
 }
 public void abortMultipartUploadTimeOut(UUID id){
  if(id==null)return;uploadGate.exclusive(id,()->{tx().executeWithoutResult(ignored->fileRepository.findByIdForUpdate(id).filter(SyncedFile::isInProgress).filter(f->!timeout.isActive(id)).ifPresent(this::abort));return null;});
 }
 private void abort(SyncedFile file){file.markAborted();fileRepository.save(file);timeout.removeUploadTimeout(file.getId());fileStorageService.deleteUploadParts(file.getObjectKey());reservations.clear(file.getId());}
 private SyncedFile ownedForUpdate(UUID userId,UUID id){required(userId,"USER_ID_REQUIRED");required(id,"UPLOAD_ID_REQUIRED");return fileRepository.findByIdForUpdate(id).filter(f->f.isOwnedBy(userId)).orElseThrow(()->new AppException("UPLOAD_NOT_FOUND","Upload session not found",ErrorType.NOT_FOUND));}
 private UploadCompletionResponse completion(SyncedFile f){return new UploadCompletionResponse(f.getId(),f.getObjectKey(),f.getSize(),f.getChecksum(),f.getStatus());}
 private static void required(Object x,String code){if(x==null)throw bad(code,"Required ID is missing");}
 private static String normalizedChecksum(String value){if(value==null||value.isBlank())return null;String v=value.strip().toLowerCase(Locale.ROOT);if(v.matches("[0-9a-f]{64}"))v="sha256:"+v;if(!v.matches("sha256:[0-9a-f]{64}"))throw bad("INVALID_CHECKSUM","Expected SHA-256 checksum");return v;}
 private static AppException bad(String c,String m){return new AppException(c,m,ErrorType.BAD_REQUEST);}
 private static AppException conflict(String c,String m){return new AppException(c,m,ErrorType.CONFLICT);}
}

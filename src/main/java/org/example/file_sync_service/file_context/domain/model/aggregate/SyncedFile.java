package org.example.file_sync_service.file_context.domain.model.aggregate;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.Getter;
import org.example.file_sync_service.file_context.domain.model.enums.FileStatus;
import org.example.file_sync_service.file_context.domain.model.valueobject.RelativeFilePath;
@Getter
public class SyncedFile {
 private final UUID id;
 private final UUID userId;
 private final String deviceId;
 private final String relativePath;
 private String objectKey;
 private long size;
 private String checksum;
 private int version;
 private FileStatus status;
 private final Instant createdAt;
 private Instant updatedAt;
 // Rehydrate from persisted metadata; no ORM/framework dependency or setters.
 public SyncedFile(UUID id,UUID userId,String deviceId,String relativePath,String objectKey,long size,String checksum,int version,FileStatus status,Instant createdAt,Instant updatedAt){
  this.id=Objects.requireNonNull(id);this.userId=Objects.requireNonNull(userId);this.deviceId=Objects.requireNonNull(deviceId);this.relativePath=Objects.requireNonNull(relativePath);this.objectKey=Objects.requireNonNull(objectKey);this.size=size;this.checksum=checksum;this.version=version;this.status=Objects.requireNonNull(status);this.createdAt=Objects.requireNonNull(createdAt);this.updatedAt=Objects.requireNonNull(updatedAt);
 }
 public static SyncedFile register(UUID userId,String deviceId,String path,String key,long size,String checksum){
  if(size<0||deviceId==null||deviceId.isBlank()||deviceId.length()>128||deviceId.contains("/")||deviceId.contains("\\")||deviceId.chars().anyMatch(Character::isISOControl))throw new IllegalArgumentException("Invalid device or file size");
  new RelativeFilePath(path);if(key==null||key.isBlank())throw new IllegalArgumentException("Object key required");Instant now=Instant.now();return new SyncedFile(UUID.randomUUID(),userId,deviceId,path,key,size,checksum,1,FileStatus.PENDING,now,now);
 }
 public boolean isOwnedBy(UUID owner){return userId.equals(owner);}
 public boolean isAcceptingParts(){return status==FileStatus.INITIATED||status==FileStatus.UPLOADING;}
 public boolean isInProgress(){return isAcceptingParts()||status==FileStatus.VERIFYING;}
 public boolean isDownloadable(){return status==FileStatus.COMPLETED||status==FileStatus.AVAILABLE;}
 private void require(boolean ok,String action){if(!ok)throw new IllegalStateException("Cannot "+action+" from "+status);}
 private void transition(FileStatus next){status=next;updatedAt=Instant.now();}
 public void markInitiated(){require(status==FileStatus.PENDING,"initiate");transition(FileStatus.INITIATED);}
 public void markUploading(){require(isAcceptingParts(),"upload");transition(FileStatus.UPLOADING);}
 public void markVerifying(){require(status==FileStatus.UPLOADING||(status==FileStatus.INITIATED&&size==0),"verify");transition(FileStatus.VERIFYING);}
 public void completeUpload(long actualSize,String actualChecksum){require(status==FileStatus.VERIFYING,"complete");if(actualSize!=size||actualChecksum==null||actualChecksum.isBlank())throw new IllegalArgumentException("Invalid verified file metadata");this.checksum=actualChecksum;transition(FileStatus.COMPLETED);}
 public void markChecksumMismatch(){require(status==FileStatus.VERIFYING,"mark integrity failure");transition(FileStatus.CHECKSUM_MISMATCH);}
 public void markAborted(){require(isInProgress(),"abort");transition(FileStatus.ABORTED);}
 public void markAvailable(){require(status==FileStatus.COMPLETED,"make available");transition(FileStatus.AVAILABLE);}
 public void markDeleted(){if(status==FileStatus.DELETED)return;require(!isInProgress(),"delete active upload");transition(FileStatus.DELETED);}
 public void markConflicted(){require(isDownloadable(),"mark conflicted");transition(FileStatus.CONFLICTED);}
 public void registerNewVersion(String key,long size,String checksum){require(isDownloadable()||status==FileStatus.CONFLICTED,"version");if(size<0||key==null||key.isBlank())throw new IllegalArgumentException("Invalid version metadata");this.version++;this.objectKey=key;this.size=size;this.checksum=checksum;transition(FileStatus.PENDING);}
}

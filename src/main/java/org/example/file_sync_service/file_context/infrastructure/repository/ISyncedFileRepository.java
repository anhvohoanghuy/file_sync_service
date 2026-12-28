package org.example.file_sync_service.file_context.infrastructure.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.example.file_sync_service.file_context.domain.model.enums.FileStatus;
import org.example.file_sync_service.file_context.infrastructure.entity.SyncedFileEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

/** Spring Data JPA repository cho {@link SyncedFileEntity}. */
public interface ISyncedFileRepository extends JpaRepository<SyncedFileEntity, UUID> {

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select f from SyncedFileEntity f where f.id=:id")
  Optional<SyncedFileEntity> findByIdForUpdate(@Param("id") UUID id);
  List<SyncedFileEntity> findAllByUserId(UUID userId);

  Optional<SyncedFileEntity> findByObjectKey(String objectKey);

  Optional<SyncedFileEntity> findByUserIdAndDeviceIdAndRelativePath(
      UUID userId, String deviceId, String relativePath);

  List<SyncedFileEntity> findAllByUserIdAndDeviceId(UUID userId, String deviceId);

  List<SyncedFileEntity> findAllByUserIdAndStatus(UUID userId, FileStatus status);
}

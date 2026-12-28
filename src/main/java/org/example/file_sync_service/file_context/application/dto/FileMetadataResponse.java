package org.example.file_sync_service.file_context.application.dto;
import java.time.Instant;
import java.util.UUID;
import org.example.file_sync_service.file_context.domain.model.enums.FileStatus;
public record FileMetadataResponse(UUID id,String deviceId,String relativePath,long size,String checksum,int version,FileStatus status,Instant createdAt,Instant updatedAt) {}

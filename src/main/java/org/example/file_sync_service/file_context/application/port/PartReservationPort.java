package org.example.file_sync_service.file_context.application.port;
import java.util.UUID;
public interface PartReservationPort {
 void reserve(UUID uploadId,int part,long bytes,long declaredBytes);
 void clear(UUID uploadId);
}

package org.example.file_sync_service.file_context.application.port;
import java.util.UUID;
public interface AccountDataCleanup {
 void abortIncomplete(UUID userId);
 void purgeStorage(UUID userId);
}

package org.example.file_sync_service.identity_context.application;
import java.util.UUID;
public interface AccountDataCleanup {
 void abortIncomplete(UUID userId);
 void purgeStorage(UUID userId);
}

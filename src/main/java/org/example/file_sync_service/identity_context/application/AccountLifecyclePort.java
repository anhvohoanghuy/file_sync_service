package org.example.file_sync_service.identity_context.application;
import java.time.Instant;
import java.util.*;
import org.example.file_sync_service.identity_context.domain.AccountLifecycle;
public interface AccountLifecyclePort {
 AccountLifecycle get(UUID id);
 void lockUser(UUID id);
 void save(AccountLifecycle lifecycle);
 List<UUID> pendingDrain();
 List<UUID> due(Instant now);
 void purgeMetadata(UUID id);
}

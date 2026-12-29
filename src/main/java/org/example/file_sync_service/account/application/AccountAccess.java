package org.example.file_sync_service.account.application;
import java.util.UUID;
public interface AccountAccess {void requireActive(UUID id);void requireSession(UUID id,long version,UUID sid,UUID jti);}
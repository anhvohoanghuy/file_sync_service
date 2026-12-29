package org.example.file_sync_service.account.application;
import java.util.*;
public interface SessionAdministration {void revoke(UUID id);long activeSessions();Map<UUID,List<String>> providers(List<UUID> ids);}
package org.example.file_sync_service.file_context.application.port;
import java.util.UUID;
public interface UploadAdmissionPolicy {void check(UUID user,long newBytes);}

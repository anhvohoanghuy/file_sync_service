package org.example.file_sync_service.admin_context.domain;
import java.util.UUID;
public record AdminUserPolicy(UUID userId,boolean locked,Long quotaBytes) {
 public AdminUserPolicy {
  if(userId==null||quotaBytes!=null&&(quotaBytes<0||quotaBytes>9_000_000_000_000_000L))throw new IllegalArgumentException("Invalid quota");
 }
}

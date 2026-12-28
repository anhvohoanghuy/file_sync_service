package org.example.file_sync_service.admin_context.application;
import java.util.*;
import java.time.Instant;
import org.example.file_sync_service.admin_context.domain.AdminUserPolicy;
public interface AdminReadModel {
 record Summary(long users,long lockedUsers,long files,long logicalBytes,long pendingUploads,long failedUploads,long activeSessions){}
 record UserRow(UUID id,String name,String email,boolean verified,List<String> roles,List<String> providers,long files,long bytes,long reservedBytes,boolean locked,Long quotaBytes,String lifecycleStatus,Instant purgeAfter,boolean drainPending){}
 record UserPage(List<UserRow> rows,long total,int page,int size){}
 record Upload(UUID id,UUID userId,String status,long bytes,Instant updatedAt){}
 record Audit(String actor,String action,UUID userId,String detail,Instant at){}
 Summary summary(); UserPage users(String search,int page,int size); List<Upload> uploads(); List<Audit> audit();
 AdminUserPolicy policy(UUID id); void lockUser(UUID id); void savePolicy(AdminUserPolicy p);
 long reservedBytes(UUID id); void appendAudit(String actor,String action,UUID id,String detail);
}

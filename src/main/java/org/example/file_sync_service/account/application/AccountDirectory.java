package org.example.file_sync_service.account.application;
import java.time.Instant;
import java.util.*;
public interface AccountDirectory {
 record State(UUID userId,String status,Instant requestedAt,Instant purgeAfter,boolean drainPending){public boolean active(){return "ACTIVE".equals(status);}}
 record Profile(UUID id,String name,String email,boolean verified,List<String> roles,String lifecycleStatus,Instant purgeAfter,boolean drainPending,boolean locked){}
 record Page(List<Profile> rows,long total,int page,int size){}
 record Summary(long users,long lockedUsers){}
 State state(UUID id); State lock(UUID id,boolean value); State delete(UUID id); State cancel(UUID id);
 Summary summary(); Page users(String search,int page,int size);
}
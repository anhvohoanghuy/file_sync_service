package org.example.file_sync_service.identity_context.domain;
import java.time.*;
import java.util.UUID;
/** Account deletion is explicit; ordinary locking NEVER schedules erasure. */
public record AccountLifecycle(UUID userId,Status status,Instant requestedAt,Instant purgeAfter,boolean drainPending) {
 public enum Status {ACTIVE,LOCKED,DELETE_PENDING,PURGING,DELETED}
 public static final Duration RETENTION=Duration.ofDays(30);
 public boolean active(){return status==Status.ACTIVE;}
 public static AccountLifecycle initial(UUID id,boolean legacyLocked){return new AccountLifecycle(id,legacyLocked?Status.LOCKED:Status.ACTIVE,null,null,legacyLocked);}
 public AccountLifecycle lock(){if(status==Status.ACTIVE)return new AccountLifecycle(userId,Status.LOCKED,null,null,true);if(status==Status.LOCKED)return this;throw new IllegalStateException("Deletion lifecycle cannot be changed by lock");}
 public AccountLifecycle unlock(){if(status==Status.ACTIVE)return this;if(status!=Status.LOCKED||drainPending)throw new IllegalStateException("Account must finish stopping; cancel deletion explicitly before unlocking");return new AccountLifecycle(userId,Status.ACTIVE,null,null,false);}
 public AccountLifecycle requestDeletion(Instant now){if(status==Status.DELETE_PENDING)return this;if(status!=Status.ACTIVE&&status!=Status.LOCKED)throw new IllegalStateException("Account deletion has already started");return new AccountLifecycle(userId,Status.DELETE_PENDING,now,now.plus(RETENTION),true);}
 public AccountLifecycle stopped(){return new AccountLifecycle(userId,status,requestedAt,purgeAfter,false);}
 public AccountLifecycle cancelDeletion(Instant now){if(status!=Status.DELETE_PENDING||!now.isBefore(purgeAfter)||drainPending)throw new IllegalStateException("Deletion cannot be cancelled");return new AccountLifecycle(userId,Status.LOCKED,null,null,false);}
 public boolean due(Instant now){return (status==Status.DELETE_PENDING||status==Status.PURGING)&&purgeAfter!=null&&!now.isBefore(purgeAfter);}
 public AccountLifecycle startPurge(Instant now){if(!due(now)||drainPending)throw new IllegalStateException("Purge not due or transfers not stopped");return new AccountLifecycle(userId,Status.PURGING,requestedAt,purgeAfter,false);}
 public AccountLifecycle deleted(){if(status!=Status.PURGING)throw new IllegalStateException("Purge must be claimed");return new AccountLifecycle(userId,Status.DELETED,requestedAt,purgeAfter,false);}
}

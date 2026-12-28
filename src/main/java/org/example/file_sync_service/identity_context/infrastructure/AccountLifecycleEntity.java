package org.example.file_sync_service.identity_context.infrastructure;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.example.file_sync_service.identity_context.domain.AccountLifecycle;
@Entity @Table(name="file_sync_account_lifecycle",indexes={@Index(name="idx_account_purge_due",columnList="status,purge_after"),@Index(name="idx_account_drain",columnList="drain_pending")})
public class AccountLifecycleEntity {
 @Id public UUID userId;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=32) public AccountLifecycle.Status status;
 public Instant requestedAt;
 @Column(name="purge_after") public Instant purgeAfter;
 @Column(name="drain_pending",nullable=false) public boolean drainPending;
 protected AccountLifecycleEntity(){}
 public AccountLifecycleEntity(AccountLifecycle value){userId=value.userId();update(value);}
 public void update(AccountLifecycle value){status=value.status();requestedAt=value.requestedAt();purgeAfter=value.purgeAfter();drainPending=value.drainPending();}
 public AccountLifecycle domain(){return new AccountLifecycle(userId,status,requestedAt,purgeAfter,drainPending);}
}

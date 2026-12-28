package org.example.file_sync_service.admin_context.infrastructure.entity;
import jakarta.persistence.*;
import java.util.UUID;
import java.time.Instant;
@Entity @Table(name="file_sync_admin_audit",indexes=@Index(name="idx_admin_audit_at",columnList="at"))
public class AdminAuditEntity {
 @Id public UUID id;
 @Column(nullable=false,length=120) public String actor;
 @Column(nullable=false,length=64) public String action;
 public UUID userId;
 @Column(length=512) public String detail;
 @Column(nullable=false) public Instant at;
 protected AdminAuditEntity(){}
 public AdminAuditEntity(String actor,String action,UUID userId,String detail){this.id=UUID.randomUUID();this.actor=actor;this.action=action;this.userId=userId;this.detail=detail;this.at=Instant.now();}
}

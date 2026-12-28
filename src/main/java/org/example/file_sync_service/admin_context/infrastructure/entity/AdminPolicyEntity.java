package org.example.file_sync_service.admin_context.infrastructure.entity;
import jakarta.persistence.*;
import java.util.UUID;
@Entity @Table(name="file_sync_admin_policies")
public class AdminPolicyEntity {
 @Id public UUID userId;
 @Column(nullable=false) public boolean locked;
 public Long quotaBytes;
 protected AdminPolicyEntity(){}
 public AdminPolicyEntity(UUID id,boolean locked,Long quota){this.userId=id;this.locked=locked;this.quotaBytes=quota;}
}

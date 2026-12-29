package org.example.file_sync_service.file_context.infrastructure.repository;
import java.util.UUID;
import jakarta.persistence.*;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.example.file_sync_service.file_context.application.port.FileOwnerMetadata;
import org.example.file_sync_service.admin_context.infrastructure.entity.AdminPolicyEntity;
@Repository
public class JpaFileOwnerMetadata implements FileOwnerMetadata {
 @PersistenceContext private EntityManager em;
 @Override @Transactional public void deleteOwnerMetadata(UUID id){
  em.createQuery("delete from UploadPartReservation r where r.uploadId in (select f.id from SyncedFileEntity f where f.userId=:id)").setParameter("id",id).executeUpdate();
  em.createQuery("delete from SyncedFileEntity f where f.userId=:id").setParameter("id",id).executeUpdate();
  var policy=em.find(AdminPolicyEntity.class,id);if(policy!=null)em.remove(policy);
 }
}
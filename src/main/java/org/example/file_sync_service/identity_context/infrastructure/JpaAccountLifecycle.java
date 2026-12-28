package org.example.file_sync_service.identity_context.infrastructure;
import java.time.Instant;
import java.util.*;
import jakarta.persistence.*;
import io.github.anhvohoanghuy.identityauth.identity_context.infrastructure.entity.UserEntity;
import io.github.anhvohoanghuy.identityauth.common.exception.*;
import org.example.file_sync_service.admin_context.infrastructure.entity.AdminPolicyEntity;
import org.example.file_sync_service.identity_context.application.AccountLifecyclePort;
import org.example.file_sync_service.identity_context.domain.AccountLifecycle;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
@Repository
public class JpaAccountLifecycle implements AccountLifecyclePort{
 @PersistenceContext private EntityManager em;
 @Override @Transactional(readOnly=true) public AccountLifecycle get(UUID id){
  var state=em.find(AccountLifecycleEntity.class,id);
  if(state!=null)return state.domain();
  var legacy=em.find(AdminPolicyEntity.class,id);
  return AccountLifecycle.initial(id,legacy!=null&&legacy.locked);
 }
 @Override public void lockUser(UUID id){if(em.find(UserEntity.class,id,LockModeType.PESSIMISTIC_WRITE)==null)throw new AppException("USER_NOT_FOUND","User does not exist",ErrorType.NOT_FOUND);}
 @Override public void save(AccountLifecycle state){
  var e=em.find(AccountLifecycleEntity.class,state.userId());
  if(e==null)em.persist(new AccountLifecycleEntity(state));else e.update(state);
  // Compatibility projection for existing admin policy and quota checks.
  if(state.status()!=AccountLifecycle.Status.DELETED){var p=em.find(AdminPolicyEntity.class,state.userId());if(p==null)em.persist(new AdminPolicyEntity(state.userId(),!state.active(),null));else p.locked=!state.active();}
 }
 @Override @Transactional(readOnly=true) public List<UUID> pendingDrain(){return em.createQuery("select x.userId from AccountLifecycleEntity x where x.drainPending=true",UUID.class).setMaxResults(20).getResultList();}
 @Override @Transactional(readOnly=true) public List<UUID> due(Instant now){return em.createQuery("select x.userId from AccountLifecycleEntity x where x.status in :states and x.purgeAfter<=:now order by x.purgeAfter",UUID.class).setParameter("states",List.of(AccountLifecycle.Status.DELETE_PENDING,AccountLifecycle.Status.PURGING)).setParameter("now",now).setMaxResults(20).getResultList();}
 @Override public void purgeMetadata(UUID id){
  // Remove upload reservations before their owner metadata. Role definitions and other users are untouched.
  em.createQuery("delete from UploadPartReservation r where r.uploadId in (select f.id from SyncedFileEntity f where f.userId=:id)").setParameter("id",id).executeUpdate();
  em.createQuery("delete from SyncedFileEntity f where f.userId=:id").setParameter("id",id).executeUpdate();
  em.createQuery("delete from RefreshTokenEntity r where r.userId=:id").setParameter("id",id).executeUpdate();
  em.createQuery("delete from CredentialEntity c where c.userId=:id").setParameter("id",id).executeUpdate();
  var policy=em.find(AdminPolicyEntity.class,id);if(policy!=null)em.remove(policy);
  var user=em.find(UserEntity.class,id);if(user!=null)em.remove(user);
  em.persist(new org.example.file_sync_service.admin_context.infrastructure.entity.AdminAuditEntity("system","ACCOUNT_PURGED",id,"Storage verified and account metadata removed"));
 }
}

package org.example.file_sync_service.admin_context.infrastructure;
import java.time.Instant;
import java.util.*;
import jakarta.persistence.*;
import org.example.file_sync_service.account.application.*;
import lombok.RequiredArgsConstructor;
import org.example.file_sync_service.common.exception.*;
import org.example.file_sync_service.admin_context.application.AdminReadModel;
import org.example.file_sync_service.admin_context.domain.AdminUserPolicy;
import org.example.file_sync_service.admin_context.infrastructure.entity.*;
import org.example.file_sync_service.file_context.domain.model.enums.FileStatus;
import org.springframework.stereotype.Repository;
@Repository @RequiredArgsConstructor
public class AdminJpaReadModel implements AdminReadModel {
 @PersistenceContext private EntityManager em;
 private final AccountDirectory accounts; private final SessionAdministration sessions;
 private static final Set<FileStatus> LIVE=EnumSet.of(FileStatus.COMPLETED,FileStatus.AVAILABLE,FileStatus.CONFLICTED);
 private static final Set<FileStatus> PENDING=EnumSet.of(FileStatus.PENDING,FileStatus.INITIATED,FileStatus.UPLOADING,FileStatus.VERIFYING);
 private static final Set<FileStatus> FAILED=EnumSet.of(FileStatus.FAILED,FileStatus.ABORTED,FileStatus.CHECKSUM_MISMATCH);
 private static final Set<FileStatus> RESERVED=EnumSet.of(FileStatus.PENDING,FileStatus.INITIATED,FileStatus.UPLOADING,FileStatus.VERIFYING,FileStatus.COMPLETED,FileStatus.AVAILABLE,FileStatus.CONFLICTED);
 private long count(String q){return em.createQuery(q,Long.class).getSingleResult();}
 private long countStatus(Set<FileStatus> states){return em.createQuery("select count(f) from SyncedFileEntity f where f.status in :states",Long.class).setParameter("states",states).getSingleResult();}
 private long bytes(Set<FileStatus> states,UUID user){String q="select coalesce(sum(f.size),0) from SyncedFileEntity f where f.status in :states"+(user==null?"":" and f.userId=:uid");var x=em.createQuery(q,Long.class).setParameter("states",states);if(user!=null)x.setParameter("uid",user);return x.getSingleResult();}
 @Override public Summary summary(){var a=accounts.summary();return new Summary(a.users(),a.lockedUsers(),countStatus(LIVE),bytes(LIVE,null),countStatus(PENDING),countStatus(FAILED),sessions.activeSessions());}
 @Override public UserPage users(String search,int page,int size){
  var remote=accounts.users(search,page,size);
  var users=remote.rows();
  if(users.isEmpty())return new UserPage(List.of(),remote.total(),page,size);
  var ids=users.stream().map(AccountDirectory.Profile::id).toList();
  var providers=sessions.providers(ids);
  Map<UUID,long[]> usage=new HashMap<>();
  for(Object[] r:em.createQuery("select f.userId,f.status,count(f),sum(f.size) from SyncedFileEntity f where f.userId in :ids and f.status in :states group by f.userId,f.status",Object[].class).setParameter("ids",ids).setParameter("states",RESERVED).getResultList()){
   var stats=usage.computeIfAbsent((UUID)r[0],k->new long[3]);long count=((Number)r[2]).longValue(),sizeBytes=((Number)r[3]).longValue();stats[2]+=sizeBytes;
   if(LIVE.contains(r[1])){stats[0]+=count;stats[1]+=sizeBytes;}
  }
  Map<UUID,AdminPolicyEntity> policies=new HashMap<>();for(var pol:em.createQuery("select p from AdminPolicyEntity p where p.userId in :ids",AdminPolicyEntity.class).setParameter("ids",ids).getResultList())policies.put(pol.userId,pol);
  return new UserPage(users.stream().map(u->{var stats=usage.getOrDefault(u.id(),new long[3]);var pol=policies.get(u.id());return new UserRow(u.id(),u.name(),u.email(),u.verified(),u.roles(),providers.getOrDefault(u.id(),List.of()),stats[0],stats[1],stats[2],u.locked(),pol==null?null:pol.quotaBytes,u.lifecycleStatus(),u.purgeAfter(),u.drainPending());}).toList(),remote.total(),page,size);
 }
 @Override public List<Upload> uploads(){return em.createQuery("select f from SyncedFileEntity f order by f.updatedAt desc",org.example.file_sync_service.file_context.infrastructure.entity.SyncedFileEntity.class).setMaxResults(100).getResultList().stream().map(f->new Upload(f.getId(),f.getUserId(),f.getStatus().name(),f.getSize(),f.getUpdatedAt())).toList();}
 @Override public List<Audit> audit(){return em.createQuery("select a from AdminAuditEntity a order by a.at desc",AdminAuditEntity.class).setMaxResults(100).getResultList().stream().map(a->new Audit(a.actor,a.action,a.userId,a.detail,a.at)).toList();}
 @Override public AdminUserPolicy policy(UUID id){var p=em.find(AdminPolicyEntity.class,id);return new AdminUserPolicy(id,p!=null&&p.locked,p==null?null:p.quotaBytes);}
 @Override public void savePolicy(AdminUserPolicy p){var e=em.find(AdminPolicyEntity.class,p.userId());if(e==null)em.persist(new AdminPolicyEntity(p.userId(),p.locked(),p.quotaBytes()));else{e.locked=p.locked();e.quotaBytes=p.quotaBytes();}}
 @Override public long reservedBytes(UUID user){return bytes(RESERVED,user);}
 @Override public void appendAudit(String actor,String action,UUID id,String detail){em.persist(new AdminAuditEntity(actor,action,id,detail));}
}

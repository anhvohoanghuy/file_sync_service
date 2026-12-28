package org.example.file_sync_service.admin_context.infrastructure;
import java.time.Instant;
import java.util.*;
import jakarta.persistence.*;
import io.github.anhvohoanghuy.identityauth.identity_context.infrastructure.entity.UserEntity;
import io.github.anhvohoanghuy.identityauth.common.exception.*;
import org.example.file_sync_service.admin_context.application.AdminReadModel;
import org.example.file_sync_service.admin_context.domain.AdminUserPolicy;
import org.example.file_sync_service.admin_context.infrastructure.entity.*;
import org.example.file_sync_service.file_context.domain.model.enums.FileStatus;
import org.springframework.stereotype.Repository;
@Repository
public class AdminJpaReadModel implements AdminReadModel {
 @PersistenceContext private EntityManager em;
 private static final Set<FileStatus> LIVE=EnumSet.of(FileStatus.COMPLETED,FileStatus.AVAILABLE,FileStatus.CONFLICTED);
 private static final Set<FileStatus> PENDING=EnumSet.of(FileStatus.PENDING,FileStatus.INITIATED,FileStatus.UPLOADING,FileStatus.VERIFYING);
 private static final Set<FileStatus> FAILED=EnumSet.of(FileStatus.FAILED,FileStatus.ABORTED,FileStatus.CHECKSUM_MISMATCH);
 private static final Set<FileStatus> RESERVED=EnumSet.of(FileStatus.PENDING,FileStatus.INITIATED,FileStatus.UPLOADING,FileStatus.VERIFYING,FileStatus.COMPLETED,FileStatus.AVAILABLE,FileStatus.CONFLICTED);
 private long count(String q){return em.createQuery(q,Long.class).getSingleResult();}
 private long countStatus(Set<FileStatus> states){return em.createQuery("select count(f) from SyncedFileEntity f where f.status in :states",Long.class).setParameter("states",states).getSingleResult();}
 private long bytes(Set<FileStatus> states,UUID user){String q="select coalesce(sum(f.size),0) from SyncedFileEntity f where f.status in :states"+(user==null?"":" and f.userId=:uid");var x=em.createQuery(q,Long.class).setParameter("states",states);if(user!=null)x.setParameter("uid",user);return x.getSingleResult();}
 @Override public Summary summary(){return new Summary(count("select count(u) from UserEntity u"),count("select count(p) from AdminPolicyEntity p where p.locked=true"),countStatus(LIVE),bytes(LIVE,null),countStatus(PENDING),countStatus(FAILED),em.createQuery("select count(r) from RefreshTokenEntity r where r.revokedAt is null and r.expiryDate>:now",Long.class).setParameter("now",Instant.now()).getSingleResult());}
 @Override public UserPage users(String search,int page,int size){
  String filter=" where lower(u.name) like :q or lower(u.email) like :q";
  String q="%"+search.toLowerCase(Locale.ROOT)+"%";
  long total=em.createQuery("select count(u) from UserEntity u"+filter,Long.class).setParameter("q",q).getSingleResult();
  var users=em.createQuery("select u from UserEntity u"+filter+" order by lower(u.email),u.id",UserEntity.class).setParameter("q",q).setFirstResult(page*size).setMaxResults(size).getResultList();
  if(users.isEmpty())return new UserPage(List.of(),total,page,size);
  var ids=users.stream().map(UserEntity::getId).toList();
  Map<UUID,List<String>> roles=new HashMap<>(), providers=new HashMap<>();
  for(Object[] r:em.createQuery("select x.user.id,x.role.name from UserRoleEntity x where x.user.id in :ids",Object[].class).setParameter("ids",ids).getResultList())roles.computeIfAbsent((UUID)r[0],k->new ArrayList<>()).add((String)r[1]);
  for(Object[] r:em.createQuery("select c.userId,c.authProvider from CredentialEntity c where c.userId in :ids",Object[].class).setParameter("ids",ids).getResultList())providers.computeIfAbsent((UUID)r[0],k->new ArrayList<>()).add((String)r[1]);
  Map<UUID,long[]> usage=new HashMap<>();
  for(Object[] r:em.createQuery("select f.userId,f.status,count(f),sum(f.size) from SyncedFileEntity f where f.userId in :ids and f.status in :states group by f.userId,f.status",Object[].class).setParameter("ids",ids).setParameter("states",RESERVED).getResultList()){
   var stats=usage.computeIfAbsent((UUID)r[0],k->new long[3]);long count=((Number)r[2]).longValue(),sizeBytes=((Number)r[3]).longValue();stats[2]+=sizeBytes;
   if(LIVE.contains(r[1])){stats[0]+=count;stats[1]+=sizeBytes;}
  }
  Map<UUID,AdminPolicyEntity> policies=new HashMap<>();for(var pol:em.createQuery("select p from AdminPolicyEntity p where p.userId in :ids",AdminPolicyEntity.class).setParameter("ids",ids).getResultList())policies.put(pol.userId,pol);
  Map<UUID,org.example.file_sync_service.identity_context.infrastructure.AccountLifecycleEntity> life=new HashMap<>();
  for(var row:em.createQuery("select l from AccountLifecycleEntity l where l.userId in :ids",org.example.file_sync_service.identity_context.infrastructure.AccountLifecycleEntity.class).setParameter("ids",ids).getResultList())life.put(row.userId,row);
  return new UserPage(users.stream().map(u->{var stats=usage.getOrDefault(u.getId(),new long[3]);var pol=policies.get(u.getId());var state=life.get(u.getId());boolean locked=pol!=null&&pol.locked;return new UserRow(u.getId(),u.getName(),u.getEmail(),u.isEmailVerified(),roles.getOrDefault(u.getId(),List.of()),providers.getOrDefault(u.getId(),List.of()),stats[0],stats[1],stats[2],locked,pol==null?null:pol.quotaBytes,state==null?(locked?"LOCKED":"ACTIVE"):state.status.name(),state==null?null:state.purgeAfter,state!=null&&state.drainPending);}).toList(),total,page,size);
 }
 @Override public List<Upload> uploads(){return em.createQuery("select f from SyncedFileEntity f order by f.updatedAt desc",org.example.file_sync_service.file_context.infrastructure.entity.SyncedFileEntity.class).setMaxResults(100).getResultList().stream().map(f->new Upload(f.getId(),f.getUserId(),f.getStatus().name(),f.getSize(),f.getUpdatedAt())).toList();}
 @Override public List<Audit> audit(){return em.createQuery("select a from AdminAuditEntity a order by a.at desc",AdminAuditEntity.class).setMaxResults(100).getResultList().stream().map(a->new Audit(a.actor,a.action,a.userId,a.detail,a.at)).toList();}
 @Override public AdminUserPolicy policy(UUID id){var p=em.find(AdminPolicyEntity.class,id);return new AdminUserPolicy(id,p!=null&&p.locked,p==null?null:p.quotaBytes);}
 @Override public void lockUser(UUID id){if(em.find(UserEntity.class,id,LockModeType.PESSIMISTIC_WRITE)==null)throw new AppException("USER_NOT_FOUND","User does not exist",ErrorType.NOT_FOUND);}
 @Override public void savePolicy(AdminUserPolicy p){var e=em.find(AdminPolicyEntity.class,p.userId());if(e==null)em.persist(new AdminPolicyEntity(p.userId(),p.locked(),p.quotaBytes()));else{e.locked=p.locked();e.quotaBytes=p.quotaBytes();}}
 @Override public long reservedBytes(UUID user){return bytes(RESERVED,user);}
 @Override public void appendAudit(String actor,String action,UUID id,String detail){em.persist(new AdminAuditEntity(actor,action,id,detail));}
}

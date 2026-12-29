package org.example.file_sync_service.admin_context.application;
import java.util.*;
import org.example.file_sync_service.account.application.*;
import org.example.file_sync_service.common.exception.*;
import org.example.file_sync_service.admin_context.domain.AdminUserPolicy;
import org.example.file_sync_service.file_context.application.port.UploadAdmissionPolicy;
import org.example.file_sync_service.file_context.application.service.OwnerQuotaLocks;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import lombok.RequiredArgsConstructor;
@Service @RequiredArgsConstructor
public class AdminService implements UploadAdmissionPolicy {
 private final AdminReadModel store;
 private final AccountDirectory accounts;
 private final SessionAdministration sessions;
 private final OwnerQuotaLocks locks;
 private final org.springframework.transaction.PlatformTransactionManager transactionManager;
 @Transactional(readOnly=true) public AdminReadModel.Summary summary(){return store.summary();}
 @Transactional(readOnly=true) public AdminReadModel.UserPage users(String q,int page,int size){return store.users(q==null?"":q.strip().substring(0,Math.min(q.strip().length(),150)),Math.min(100000,Math.max(page,0)),Math.min(100,Math.max(1,size)));}
 @Transactional(readOnly=true) public List<AdminReadModel.Upload> uploads(){return store.uploads();}
 @Transactional(readOnly=true) public List<AdminReadModel.Audit> audit(){return store.audit();}
 @Transactional(readOnly=true) public boolean locked(UUID id){return !accounts.state(id).active();}
 public AccountDirectory.State update(UUID id,boolean locked,Long quota,String actor){
  try{new AdminUserPolicy(id,locked,quota);}catch(IllegalArgumentException e){throw new AppException("INVALID_QUOTA","Quota is invalid",ErrorType.BAD_REQUEST);}
  var state=accounts.lock(id,locked);
  locks.with(id,()->{new TransactionTemplate(transactionManager).executeWithoutResult(ignored->{store.savePolicy(new AdminUserPolicy(id,!state.active(),quota));store.appendAudit(actor,"UPDATE_POLICY",id,"locked="+locked+", quotaBytes="+(quota==null?"unlimited":quota));});return null;});
  return state;
 }
 public AccountDirectory.State requestDeletion(UUID id,String actor){var s=accounts.delete(id);new TransactionTemplate(transactionManager).executeWithoutResult(ignored->store.appendAudit(actor,"REQUEST_DELETE",id,"purgeAfter="+s.purgeAfter()));return s;}
 public AccountDirectory.State cancelDeletion(UUID id,String actor){var s=accounts.cancel(id);new TransactionTemplate(transactionManager).executeWithoutResult(ignored->store.appendAudit(actor,"CANCEL_DELETE",id,"Deletion cancelled; account remains locked"));return s;}
 public void revoke(UUID id,String actor){accounts.state(id);sessions.revoke(id);new TransactionTemplate(transactionManager).executeWithoutResult(ignored->store.appendAudit(actor,"REVOKE_REFRESH",id,"All refresh sessions revoked"));}
 @Override @Transactional public void check(UUID user,long newBytes){
  // Caller holds the per-owner quota stripe through the entire reservation transaction.
  var policy=store.policy(user);
  if(policy.quotaBytes()!=null){long current=store.reservedBytes(user);if(current>policy.quotaBytes()||newBytes>policy.quotaBytes()-current)throw new AppException("QUOTA_EXCEEDED","Storage quota exceeded",ErrorType.CONFLICT);}
 }
}
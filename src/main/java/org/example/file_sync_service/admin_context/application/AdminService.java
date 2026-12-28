package org.example.file_sync_service.admin_context.application;
import java.util.*;
import io.github.anhvohoanghuy.identityauth.auth.application.TokenService;
import io.github.anhvohoanghuy.identityauth.common.exception.*;
import org.example.file_sync_service.admin_context.domain.AdminUserPolicy;
import org.example.file_sync_service.file_context.application.port.UploadAdmissionPolicy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
@Service @RequiredArgsConstructor
public class AdminService implements UploadAdmissionPolicy {
 private final AdminReadModel store;
 private final TokenService tokens;
 private final org.example.file_sync_service.identity_context.application.AccountLifecycleService lifecycle;
 private final org.springframework.transaction.PlatformTransactionManager transactionManager;
 @Transactional(readOnly=true) public AdminReadModel.Summary summary(){return store.summary();}
 @Transactional(readOnly=true) public AdminReadModel.UserPage users(String q,int page,int size){return store.users(q==null?"":q.strip().substring(0,Math.min(q.strip().length(),150)),Math.min(100000,Math.max(page,0)),Math.min(100,Math.max(1,size)));}
 @Transactional(readOnly=true) public List<AdminReadModel.Upload> uploads(){return store.uploads();}
 @Transactional(readOnly=true) public List<AdminReadModel.Audit> audit(){return store.audit();}
 @Transactional(readOnly=true) public boolean locked(UUID id){return store.policy(id).locked();}
 public org.example.file_sync_service.identity_context.domain.AccountLifecycle update(UUID id,boolean locked,Long quota,String actor){
  try{new AdminUserPolicy(id,locked,quota);}catch(IllegalArgumentException e){throw new AppException("INVALID_QUOTA","Quota is invalid",ErrorType.BAD_REQUEST);}
  var state=lifecycle.setLocked(id,locked);
  new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(ignored->{
   store.lockUser(id);store.savePolicy(new AdminUserPolicy(id,!lifecycle.state(id).active(),quota));
   store.appendAudit(actor,"UPDATE_POLICY",id,"locked="+locked+", quotaBytes="+(quota==null?"unlimited":quota));
  });
  return state;
 }
 public org.example.file_sync_service.identity_context.domain.AccountLifecycle requestDeletion(UUID id,String actor){
  var s=lifecycle.requestDeletion(id);
  new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(ignored->store.appendAudit(actor,"REQUEST_DELETE",id,"purgeAfter="+s.purgeAfter()));
  return s;
 }
 public org.example.file_sync_service.identity_context.domain.AccountLifecycle cancelDeletion(UUID id,String actor){
  var s=lifecycle.cancelDeletion(id);
  new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(ignored->store.appendAudit(actor,"CANCEL_DELETE",id,"Deletion cancelled; account remains locked"));
  return s;
 }
 @Transactional public void revoke(UUID id,String actor){store.lockUser(id);tokens.revokeAllRefreshTokens(id);store.appendAudit(actor,"REVOKE_REFRESH",id,"All refresh sessions revoked");}
 @Override @Transactional public void check(UUID user,long newBytes){
  // Same owner row lock as admin changes; serializes reservations across concurrent uploads.
  store.lockUser(user);var policy=store.policy(user);
  if(policy.locked())throw new AppException("ACCOUNT_LOCKED","Account is locked",ErrorType.FORBIDDEN);
  if(policy.quotaBytes()!=null){long current=store.reservedBytes(user);if(current>policy.quotaBytes()||newBytes>policy.quotaBytes()-current)throw new AppException("QUOTA_EXCEEDED","Storage quota exceeded",ErrorType.CONFLICT);}
 }
}

package org.example.file_sync_service.admin_context.infrastructure;
import java.util.*;
import io.github.anhvohoanghuy.identityauth.identity_context.application.api.*;
import io.github.anhvohoanghuy.identityauth.identity_context.application.usecase.IdentityAccessService;
import org.example.file_sync_service.admin_context.application.AdminReadModel;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service @Primary
public class PolicyAwareIdentityAccess implements IdentityAccess {
 private final IdentityAccessService delegate;private final AdminReadModel policies;
 public PolicyAwareIdentityAccess(IdentityAccessService delegate,AdminReadModel policies){this.delegate=delegate;this.policies=policies;}
 @Override @Transactional(readOnly=true) public Optional<IdentityPrincipal> authenticateLocal(String username,String password){return delegate.authenticateLocal(username,password).filter(p->!policies.policy(p.id()).locked());}
 @Override @Transactional(readOnly=true) public Optional<IdentityPrincipal> findById(UUID id){return delegate.findById(id).filter(p->!policies.policy(p.id()).locked());}
}

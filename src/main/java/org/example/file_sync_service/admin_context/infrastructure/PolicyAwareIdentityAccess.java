package org.example.file_sync_service.admin_context.infrastructure;
import java.util.*;
import io.github.anhvohoanghuy.identityauth.identity_context.application.api.*;
import io.github.anhvohoanghuy.identityauth.identity_context.application.usecase.IdentityAccessService;
import org.example.file_sync_service.identity_context.application.AccountLifecyclePort;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service @Primary
public class PolicyAwareIdentityAccess implements IdentityAccess {
 private final IdentityAccessService delegate;private final AccountLifecyclePort policies;
 public PolicyAwareIdentityAccess(IdentityAccessService delegate,AccountLifecyclePort policies){this.delegate=delegate;this.policies=policies;}
 @Override @Transactional(readOnly=true) public Optional<IdentityPrincipal> authenticateLocal(String username,String password){return delegate.authenticateLocal(username,password).filter(p->policies.get(p.id()).active());}
 @Override @Transactional(readOnly=true) public Optional<IdentityPrincipal> findById(UUID id){return delegate.findById(id).filter(p->policies.get(p.id()).active());}
}

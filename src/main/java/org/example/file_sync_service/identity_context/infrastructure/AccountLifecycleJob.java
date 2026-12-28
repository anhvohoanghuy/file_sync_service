package org.example.file_sync_service.identity_context.infrastructure;
import java.time.Instant;
import org.example.file_sync_service.identity_context.application.*;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Component;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
@Component @EnableScheduling @RequiredArgsConstructor @Slf4j
public class AccountLifecycleJob {
 private final AccountLifecyclePort accounts;private final AccountLifecycleService lifecycle;
 @Scheduled(initialDelayString="${app.identity.job-initial-delay-ms:60000}",fixedDelayString="${app.identity.job-interval-ms:300000}")
 public void run(){
  for(var id:accounts.pendingDrain())try{lifecycle.retryDrain(id);}catch(RuntimeException e){log.warn("Account drain remains pending for {}",id);}
  Instant now=Instant.now();for(var id:accounts.due(now))try{lifecycle.purgeIfDue(id,now);}catch(RuntimeException e){log.warn("Account purge remains pending for {}",id);}
 }
}

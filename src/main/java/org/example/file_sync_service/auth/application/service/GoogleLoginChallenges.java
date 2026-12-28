package org.example.file_sync_service.auth.application.service;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import org.example.file_sync_service.common.exception.*;
import io.github.anhvohoanghuy.identityauth.common.exception.*;
import org.springframework.stereotype.Component;
@Component
public class GoogleLoginChallenges {
 private static final int MAX_PENDING=10000;
 private static final long TTL_SECONDS=300;
 private final Map<String,Instant> pending=new HashMap<>();
 private final SecureRandom random=new SecureRandom();
 private final Clock clock;
 public GoogleLoginChallenges(){this(Clock.systemUTC());}
 GoogleLoginChallenges(Clock clock){this.clock=clock;}
 public synchronized String issue(){
  Instant now=clock.instant();pending.values().removeIf(expiry->!expiry.isAfter(now));
  if(pending.size()>=MAX_PENDING)throw new AppException("GOOGLE_CHALLENGE_LIMIT","Try again later",ErrorType.SERVICE_UNAVAILABLE);
  byte[] bytes=new byte[32];random.nextBytes(bytes);String nonce=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  pending.put(nonce,now.plusSeconds(TTL_SECONDS));return nonce;
 }
 public synchronized void consume(String nonce){
  Instant expiry=nonce==null?null:pending.remove(nonce);
  if(expiry==null||!expiry.isAfter(clock.instant()))throw new AppException("GOOGLE_NONCE_INVALID","Sign in again",ErrorType.UNAUTHORIZED);
 }
}
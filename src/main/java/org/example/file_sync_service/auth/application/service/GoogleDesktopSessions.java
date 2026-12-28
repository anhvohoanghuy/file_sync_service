package org.example.file_sync_service.auth.application.service;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import org.example.file_sync_service.common.exception.*;
import io.github.anhvohoanghuy.identityauth.common.exception.*;
import io.github.anhvohoanghuy.identityauth.identity_context.application.api.VerifiedExternalIdentity;
import org.springframework.stereotype.Component;
/** Single-use app-controlled browser relay; desktop proves possession of its PKCE verifier. */
@Component
public class GoogleDesktopSessions{
 private final SecureRandom random=new SecureRandom();
 private final Map<String,Flow> flows=new HashMap<>();
 private record Flow(String challenge,String nonce,Instant expires,VerifiedExternalIdentity identity){}
 private String randomCode(){byte[] b=new byte[32];random.nextBytes(b);return Base64.getUrlEncoder().withoutPadding().encodeToString(b);}
 public synchronized String start(String challenge){
  if(challenge==null||!challenge.matches("[A-Za-z0-9_-]{43}"))throw new AppException("INVALID_CHALLENGE","Invalid code challenge",ErrorType.BAD_REQUEST);
  flows.values().removeIf(f->!f.expires().isAfter(Instant.now()));
  if(flows.size()>=10000)throw new AppException("GOOGLE_CHALLENGE_LIMIT","Try again later",ErrorType.SERVICE_UNAVAILABLE);
  String id=randomCode();flows.put(id,new Flow(challenge,randomCode(),Instant.now().plusSeconds(300),null));return id;
 }
 private Flow require(String id){Flow f=flows.get(id);if(f==null||!f.expires().isAfter(Instant.now())){flows.remove(id);throw new AppException("GOOGLE_FLOW_EXPIRED","Start again",ErrorType.UNAUTHORIZED);}return f;}
 public synchronized String nonce(String id){Flow f=require(id);if(f.identity()!=null)throw new AppException("GOOGLE_FLOW_USED","Already approved",ErrorType.CONFLICT);return f.nonce();}
 public synchronized void complete(String id,VerifiedExternalIdentity identity){
  Flow f=require(id);if(f.identity()!=null)throw new AppException("GOOGLE_FLOW_USED","Already approved",ErrorType.CONFLICT);flows.put(id,new Flow(f.challenge(),f.nonce(),f.expires(),identity));
 }
 public synchronized Optional<VerifiedExternalIdentity> exchange(String id,String verifier){
  Flow f=require(id);
  if(verifier==null||!verifier.matches("[A-Za-z0-9._~-]{43,128}")||!MessageDigest.isEqual(f.challenge().getBytes(StandardCharsets.US_ASCII),sha256(verifier).getBytes(StandardCharsets.US_ASCII)))throw new AppException("GOOGLE_FLOW_INVALID","Invalid code verifier",ErrorType.UNAUTHORIZED);
  if(f.identity()==null)return Optional.empty();
  flows.remove(id);return Optional.of(f.identity());
 }
 static String sha256(String verifier){try{return Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
}
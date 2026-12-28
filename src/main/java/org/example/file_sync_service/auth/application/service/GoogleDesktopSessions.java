package org.example.file_sync_service.auth.application.service;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import io.github.anhvohoanghuy.identityauth.common.exception.*;
import io.github.anhvohoanghuy.identityauth.identity_context.application.api.VerifiedExternalIdentity;
import org.example.file_sync_service.auth.application.port.GoogleOAuthClient;
import org.springframework.stereotype.Service;

/** App proof-bound one-time OAuth relay; requires one backend replica or shared atomic state store. */
@Service
public class GoogleDesktopSessions {
 private final GoogleOAuthClient google;
 private final SecureRandom random=new SecureRandom();
 private final Map<String,Flow> flows=new HashMap<>();
 private final Map<String,String> states=new HashMap<>();
 private record Flow(String challenge,UUID owner,Instant expires,String nonce,String providerVerifier,String state,String browserProof,VerifiedExternalIdentity identity,boolean failed){}
 public record Authorization(URI url,String browserProof){}
 public GoogleDesktopSessions(GoogleOAuthClient google){this.google=google;}
 public boolean enabled(){return google.enabled();}
 private void enabledOrThrow(){if(!enabled())throw new AppException("GOOGLE_LOGIN_DISABLED","Google login is not configured",ErrorType.SERVICE_UNAVAILABLE);}
 private String randomCode(){byte[] b=new byte[32];random.nextBytes(b);return Base64.getUrlEncoder().withoutPadding().encodeToString(b);}
 private void cleanup(){Instant now=Instant.now();flows.entrySet().removeIf(e->{if(e.getValue().expires().isAfter(now))return false;if(e.getValue().state()!=null)states.remove(e.getValue().state());return true;});}
 public synchronized String start(String challenge,UUID owner){
  enabledOrThrow();cleanup();if(challenge==null||!challenge.matches("[A-Za-z0-9_-]{43}"))throw new AppException("INVALID_CHALLENGE","Invalid code challenge",ErrorType.BAD_REQUEST);
  if(flows.size()>=10000)throw new AppException("GOOGLE_CHALLENGE_LIMIT","Try again later",ErrorType.SERVICE_UNAVAILABLE);
  String id=randomCode();flows.put(id,new Flow(challenge,owner,Instant.now().plusSeconds(300),null,null,null,null,null,false));return id;
 }
 private Flow require(String id){cleanup();Flow f=flows.get(id);if(f==null)throw invalid();return f;}
 public synchronized String prepareBrowser(String id){
  enabledOrThrow();Flow f=require(id);if(f.state()!=null||f.failed()||f.identity()!=null)throw invalid();
  String proof=randomCode();flows.put(id,new Flow(f.challenge(),f.owner(),f.expires(),null,null,null,proof,null,false));return proof;
 }
 public synchronized Authorization authorize(String id,String confirmation){
  enabledOrThrow();Flow f=require(id);if(f.state()!=null||f.failed()||f.identity()!=null||!equal(f.browserProof(),confirmation))throw invalid();
  String state=randomCode(), nonce=randomCode(), providerVerifier=randomCode(), browserProof=randomCode();
  URI url=google.authorize(state,nonce,providerVerifier);
  flows.put(id,new Flow(f.challenge(),f.owner(),f.expires(),nonce,providerVerifier,state,browserProof,null,false));states.put(state,id);
  return new Authorization(url,browserProof);
 }
 public boolean callback(String state,String code,String providerError,String browserProof){
  final String id; final Flow f;
  synchronized(this){cleanup();if(state==null||browserProof==null)throw invalid();id=states.get(state);f=id==null?null:flows.get(id);
    if(f==null||!equal(f.browserProof(),browserProof))throw invalid();states.remove(state);}
  VerifiedExternalIdentity identity=null;
  if(providerError==null){try{identity=google.exchange(code,f.nonce(),f.providerVerifier());}catch(AppException ex){/* Do not expose provider data */}}
  synchronized(this){cleanup();if(!flows.containsKey(id))throw invalid();
    flows.put(id,new Flow(f.challenge(),f.owner(),f.expires(),null,null,f.state(),null,identity,identity==null));}
  return identity!=null;
 }
 public synchronized Optional<VerifiedExternalIdentity> exchange(String id,String verifier,UUID owner){
  enabledOrThrow();Flow f=require(id);
  if(!Objects.equals(owner,f.owner())||verifier==null||!verifier.matches("[A-Za-z0-9._~-]{43,128}")||!equal(f.challenge(),sha256(verifier)))throw invalid();
  if(f.failed()){flows.remove(id);throw new AppException("GOOGLE_LOGIN_FAILED","Google sign-in cancelled or failed",ErrorType.UNAUTHORIZED);}
  if(f.identity()==null)return Optional.empty();
  flows.remove(id);return Optional.of(f.identity());
 }
 private static boolean equal(String a,String b){return a!=null&&b!=null&&MessageDigest.isEqual(a.getBytes(StandardCharsets.US_ASCII),b.getBytes(StandardCharsets.US_ASCII));}
 static String sha256(String verifier){try{return Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));}catch(NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}}
 private static AppException invalid(){return new AppException("GOOGLE_FLOW_INVALID","Google sign-in expired or invalid; start again",ErrorType.UNAUTHORIZED);}
}

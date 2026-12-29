package org.example.file_sync_service;
import org.example.file_sync_service.file_context.application.port.*;
import org.example.file_sync_service.account.application.*;
import org.example.file_sync_service.common.exception.*;
import org.junit.jupiter.api.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.JsonNode;
import java.net.URI;import java.net.http.*;import java.nio.charset.StandardCharsets;
import java.io.*;import java.util.*;import java.util.concurrent.ConcurrentHashMap;
import java.security.MessageDigest;import java.security.KeyPair;import java.security.KeyPairGenerator;import java.time.Instant;
import static org.assertj.core.api.Assertions.*;
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
 "spring.datasource.url=jdbc:h2:mem:microservice_files;MODE=MySQL;DB_CLOSE_DELAY=-1",
 "spring.datasource.username=sa","spring.datasource.password=","spring.datasource.driver-class-name=org.h2.Driver",
 "spring.jpa.hibernate.ddl-auto=create-drop","spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
 "minio.auto-create-bucket=false","minio.endpoint=http://127.0.0.1:1","minio.access-key=test-only","minio.secret-key=test-only-secret","minio.bucket=isolated-test",
 "app.redis.expiration-listener-enabled=false","app.admin.username=testops","app.admin.password=isolated-admin-password-not-production",
 "services.internal-token=test-internal-token-longer-than-32-bytes","jwt.issuer=file-sync","jwt.audience=file-sync-api"})
class FileSyncServiceApplicationTests {
 static final KeyPair KEYS=keys();
 static KeyPair keys(){try{var g=KeyPairGenerator.getInstance("RSA");g.initialize(2048);return g.generateKeyPair();}catch(Exception e){throw new AssertionError(e);}}
 @DynamicPropertySource static void props(DynamicPropertyRegistry r){r.add("jwt.public-key-base64",()->Base64.getEncoder().encodeToString(KEYS.getPublic().getEncoded()));}
 @LocalServerPort int port;
 @Autowired ObjectMapper mapper;
 @Autowired IFileStorageService storage;
 @Autowired FakeAccounts accounts;
 HttpClient client=HttpClient.newHttpClient();
 private String token(UUID id,long ver,String type){
  return io.jsonwebtoken.Jwts.builder().subject(id.toString()).issuer("file-sync").audience().add("file-sync-api").and().id(UUID.randomUUID().toString()).claim("sid",UUID.randomUUID().toString()).claim("tokenType",type).claim("ver",ver).issuedAt(Date.from(Instant.now())).expiration(Date.from(Instant.now().plusSeconds(60))).signWith(KEYS.getPrivate(),io.jsonwebtoken.Jwts.SIG.RS256).compact();
 }
 private JsonNode register(String name){
  UUID id=UUID.randomUUID();accounts.seed(id);return mapper.valueToTree(Map.of("accessToken",token(id,1,"ACCESS"),"id",id));
 }
 @Test void independentTokenVerificationOwnershipAndRevocation() throws Exception {
  var a=register("a");var b=register("b");UUID id=UUID.fromString(a.get("id").asString());String t=a.get("accessToken").asString(),other=b.get("accessToken").asString();
  assertThat(req("GET","/files",null,null,null).statusCode()).isEqualTo(401);
  assertThat(req("GET","/files",token(id,1,"REFRESH"),null,null).statusCode()).isEqualTo(401);
  var up=req("POST","/files/uploads",t,"{\"path\":\"docs\",\"fileName\":\"a.txt\",\"size\":3}","device-a");assertThat(up.statusCode()).as(up.body()).isEqualTo(200);
  String upload=json(up).get("fileUploadId").asString();
  assertThat(req("PUT","/files/uploads/"+upload+"/parts/1",other,"xyz",null).statusCode()).isEqualTo(404);
  assertThat(req("PUT","/files/uploads/"+upload+"/parts/1",t,"abc",null).statusCode()).isEqualTo(200);
  assertThat(req("POST","/files/uploads/"+upload+"/complete",t,"{\"partNumbers\":[1]}",null).statusCode()).isEqualTo(200);
  assertThat(req("GET","/files/"+upload+"/download",t,null,null).body()).isEqualTo("abc");
  accounts.versions.put(id,2L);
  assertThat(req("GET","/files",t,null,null).statusCode()).isEqualTo(401);
  String current=token(id,2,"ACCESS");
  assertThat(req("GET","/files",current,null,null).statusCode()).isEqualTo(200);
  accounts.states.put(id,new AccountDirectory.State(id,"LOCKED",null,null,true));
  assertThat(req("GET","/files",current,null,null).statusCode()).isEqualTo(403);
  assertThat(req("GET","/files",other,null,null).statusCode()).isEqualTo(200);
  var forbidden=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/internal/files/users/"+id+"/drain")).POST(HttpRequest.BodyPublishers.noBody()).build();
  assertThat(client.send(forbidden,HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(403);
 }
 @Test void purgeCallbackCannotBypassRetention()throws Exception{
  UUID id=UUID.randomUUID();accounts.seed(id);
  var req=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/internal/files/users/"+id)).header("X-Internal-Token","test-internal-token-longer-than-32-bytes").DELETE().build();
  assertThat(client.send(req,HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(409);
  accounts.states.put(id,new AccountDirectory.State(id,"PURGING",Instant.now().minusSeconds(300),Instant.now().plusSeconds(300),false));
  assertThat(client.send(req,HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(409);
 }
 @Autowired org.example.file_sync_service.admin_context.application.AdminService admin;
 @Autowired org.example.file_sync_service.file_context.application.service.AccountCleanupService cleanup;
 @Test void quotaReservationsRemainSerializedWithoutIdentityDatabase()throws Exception{
  var a=register("quota");UUID id=UUID.fromString(a.get("id").asString());String token=a.get("accessToken").asString();
  admin.update(id,false,5L,"test");
  var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
  try{
   var barrier=new java.util.concurrent.CyclicBarrier(2);
   var f1=pool.submit(()->{barrier.await();return req("POST","/files/uploads",token,"{\"fileName\":\"a.bin\",\"size\":3}","device").statusCode();});
   var f2=pool.submit(()->{barrier.await();return req("POST","/files/uploads",token,"{\"fileName\":\"b.bin\",\"size\":3}","device").statusCode();});
   assertThat(List.of(f1.get(15,java.util.concurrent.TimeUnit.SECONDS),f2.get(15,java.util.concurrent.TimeUnit.SECONDS))).containsExactlyInAnyOrder(200,409);
  }finally{pool.shutdownNow();}
 }
 @Test void accountDrainCancelsActiveUploadAndRetainsCompletedObject() throws Exception {
  var a=register("drain");UUID id=UUID.fromString(a.get("id").asString());String token=a.get("accessToken").asString();
  String completed=json(req("POST","/files/uploads",token,"{\"fileName\":\"keep.bin\",\"size\":3}","device")).get("fileUploadId").asString();
  assertThat(req("PUT","/files/uploads/"+completed+"/parts/1",token,"abc",null).statusCode()).isEqualTo(200);
  assertThat(req("POST","/files/uploads/"+completed+"/complete",token,"{\"partNumbers\":[1]}",null).statusCode()).isEqualTo(200);
  String pending=json(req("POST","/files/uploads",token,"{\"fileName\":\"blocked.bin\",\"size\":3}","device")).get("fileUploadId").asString();
  var fake=(FakeStorage)storage;fake.blockKey="blocked.bin";fake.entered=new java.util.concurrent.CountDownLatch(1);fake.release=new java.util.concurrent.CountDownLatch(1);
  var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
  try{
   var writing=pool.submit(()->req("PUT","/files/uploads/"+pending+"/parts/1",token,"abc",null));
   assertThat(fake.entered.await(10,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
   Instant now=Instant.now();accounts.states.put(id,new AccountDirectory.State(id,"DELETE_PENDING",now,now.plus(java.time.Duration.ofDays(30)),true));
   var draining=pool.submit(()->{cleanup.drain(id);return true;});
   assertThat(req("GET","/files",token,null,null).statusCode()).isEqualTo(403);
   Thread.sleep(200);assertThat(draining.isDone()).isFalse();
   fake.release.countDown();
   assertThat(writing.get(15,java.util.concurrent.TimeUnit.SECONDS).statusCode()).isGreaterThanOrEqualTo(400);
   assertThat(draining.get(15,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
   assertThat(fake.objects.keySet()).anyMatch(k->k.startsWith(id+"/")&&k.endsWith("keep.bin"));
   assertThatThrownBy(()->cleanup.purge(id)).isInstanceOf(AppException.class);
   accounts.states.put(id,new AccountDirectory.State(id,"PURGING",now.minus(java.time.Duration.ofDays(31)),now.minusSeconds(1),false));
   cleanup.purge(id);
   assertThat(fake.objects.keySet()).noneMatch(k->k.startsWith(id+"/"));
  }finally{fake.release.countDown();fake.blockKey=null;pool.shutdownNow();}
 }

 static class FakeAccounts implements AccountDirectory,AccountAccess,SessionAdministration {
  final Map<UUID,State> states=new ConcurrentHashMap<>();final Map<UUID,Long> versions=new ConcurrentHashMap<>();
  void seed(UUID id){states.put(id,new State(id,"ACTIVE",null,null,false));versions.put(id,1L);}
  public State state(UUID id){var s=states.get(id);if(s==null)throw new AppException("USER_NOT_FOUND","Missing",ErrorType.NOT_FOUND);return s;}
  public void requireActive(UUID id){if(!state(id).active())throw new AppException("ACCOUNT_LOCKED","Locked",ErrorType.FORBIDDEN);}
  public void requireSession(UUID id,long v,UUID sid,UUID jti){requireActive(id);if(versions.get(id)!=v)throw new AppException("TOKEN_STALE","Refresh",ErrorType.UNAUTHORIZED);}
  public State lock(UUID id,boolean value){var s=new State(id,value?"LOCKED":"ACTIVE",null,null,false);states.put(id,s);return s;}
  public State delete(UUID id){var now=Instant.now();var s=new State(id,"DELETE_PENDING",now,now.plus(java.time.Duration.ofDays(30)),false);states.put(id,s);return s;}
  public State cancel(UUID id){return lock(id,true);}
  public Summary summary(){return new Summary(states.size(),states.values().stream().filter(s->!s.active()).count());}
  public Page users(String s,int p,int z){return new Page(List.of(),0,p,z);}
  public long activeSessions(){return 0;}public void revoke(UUID id){versions.compute(id,(k,v)->v+1);}
  public Map<UUID,List<String>> providers(List<UUID> ids){return Map.of();}
 }
 @TestConfiguration static class ExternalTestAdapters {
  @Bean @Primary FakeAccounts fakeAccounts(){return new FakeAccounts();}
  @Bean @Primary IFileStorageService fakeStorage(){return new FakeStorage();}
  @Bean @Primary UploadTimeoutPort fakeTimeout(){return new UploadTimeoutPort(){private final Set<UUID> ids=ConcurrentHashMap.newKeySet();public void addOrRefreshUploadTimeout(UUID id){ids.add(id);}public void removeUploadTimeout(UUID id){ids.remove(id);}public boolean isActive(UUID id){return ids.contains(id);}};}
 }

 @Test void partsReallyOverlapAndCompletionWaitsForAllWrites() throws Exception {
  var registered=register("paralleluser");String access=registered.get("accessToken").asString();
  var init=req("POST","/files/uploads",access,"{\"path\":\"docs\",\"fileName\":\"parallel.bin\",\"size\":6}","dev-parallel");assertThat(init.statusCode()).isEqualTo(200);
  String id=json(init).get("fileUploadId").asString();
  var fake=(FakeStorage)storage;fake.blockKey="parallel.bin";fake.entered=new java.util.concurrent.CountDownLatch(2);fake.release=new java.util.concurrent.CountDownLatch(1);
  var pool=java.util.concurrent.Executors.newFixedThreadPool(3);
  try{
   var a=pool.submit(()->req("PUT","/files/uploads/"+id+"/parts/1",access,"abc",null));
   var b=pool.submit(()->req("PUT","/files/uploads/"+id+"/parts/2",access,"def",null));
   assertThat(fake.entered.await(7,java.util.concurrent.TimeUnit.SECONDS)).as("two part writes simultaneously inside storage").isTrue();
   var c=pool.submit(()->req("POST","/files/uploads/"+id+"/complete",access,"{\"partNumbers\":[1,2]}",null));
   Thread.sleep(250);assertThat(c.isDone()).as("compose waits for active writes").isFalse();
   fake.release.countDown();
   assertThat(a.get(10,java.util.concurrent.TimeUnit.SECONDS).statusCode()).isEqualTo(200);
   assertThat(b.get(10,java.util.concurrent.TimeUnit.SECONDS).statusCode()).isEqualTo(200);
   var result=c.get(10,java.util.concurrent.TimeUnit.SECONDS);assertThat(result.statusCode()).as(result.body()).isEqualTo(200);
   assertThat(json(result).get("status").asString()).isEqualTo("COMPLETED");
   assertThat(req("GET","/files/"+id+"/download",access,null,null).body()).isEqualTo("abcdef");
   var next=req("POST","/files/uploads",access,"{\"path\":\"docs\",\"fileName\":\"limit.bin\",\"size\":5}","dev-parallel");String limited=json(next).get("fileUploadId").asString();
   assertThat(req("PUT","/files/uploads/"+limited+"/parts/1",access,"abc",null).statusCode()).isEqualTo(200);
   assertThat(req("PUT","/files/uploads/"+limited+"/parts/1",access,"abc",null).statusCode()).isEqualTo(200);
   assertThat(req("PUT","/files/uploads/"+limited+"/parts/2",access,"def",null).statusCode()).isEqualTo(409);
   assertThat(req("POST","/files/uploads/"+limited+"/abort",access,null,null).statusCode()).isEqualTo(204);

  }finally{fake.release.countDown();fake.blockKey=null;pool.shutdownNow();}
 }
 private JsonNode json(HttpResponse<String> r){return mapper.readTree(r.body());}
 private HttpResponse<String> req(String method,String path,String token,String body,String device)throws Exception{
  var builder=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+path));if(token!=null)builder.header("Authorization","Bearer "+token);if(device!=null)builder.header("X-Device-Id",device);if(body!=null)builder.header("Content-Type",method.equals("PUT")?"application/octet-stream":"application/json");return client.send(builder.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(body)).build(),HttpResponse.BodyHandlers.ofString());
 }
 static class FakeStorage implements IFileStorageService {
  Map<String,byte[]> objects=new ConcurrentHashMap<>();
  volatile boolean failPurge;volatile String slowDownloadKey;volatile java.util.concurrent.CountDownLatch downloadStarted,downloadClosed;volatile String blockKey;volatile java.util.concurrent.CountDownLatch entered,release;
  public String bucketName(){return "isolated-test";}
  public InputStream open(String key){
   if(slowDownloadKey!=null&&key.endsWith(slowDownloadKey))return new InputStream(){
    @Override public int read()throws IOException{downloadStarted.countDown();try{if(!downloadClosed.await(15,java.util.concurrent.TimeUnit.SECONDS))throw new IOException("download test timeout");}catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IOException(ex);}throw new IOException("download cancelled");}
    @Override public void close(){downloadClosed.countDown();}
   };
   return new ByteArrayInputStream(Objects.requireNonNull(objects.get(key)));
  }
  public void createEmpty(String key){objects.put(key,new byte[0]);}
  public String uploadPart(String key,int part,InputStream data,long size){try{if(blockKey!=null&&key.endsWith(blockKey)){entered.countDown();try{if(!release.await(15,java.util.concurrent.TimeUnit.SECONDS))throw new IllegalStateException("Part barrier timed out");}catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IllegalStateException(ex);}}byte[] b=data.readAllBytes();objects.put(key+".parts/"+part,b);return "test-etag";}catch(IOException e){throw new UncheckedIOException(e);}}
  public long composeParts(String key,List<Integer> parts){var out=new ByteArrayOutputStream();for(int n:parts)out.writeBytes(Objects.requireNonNull(objects.get(key+".parts/"+n)));byte[] b=out.toByteArray();objects.put(key,b);return b.length;}
  public String computeChecksum(String key){try{return "sha256:"+HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(objects.get(key)));}catch(Exception e){throw new IllegalStateException(e);}}
  public void deleteParts(String key,List<Integer> parts){for(int n:parts)objects.remove(key+".parts/"+n);}
  public void deleteUploadParts(String key){objects.keySet().removeIf(k->k.startsWith(key+".parts/"));}
  public void deleteInvalidObject(String key){objects.remove(key);}
  public void purgeUserObjects(UUID userId){if(failPurge)throw new IllegalStateException("simulated storage failure");objects.keySet().removeIf(k->k.startsWith(userId.toString()+"/"));}
 }
}

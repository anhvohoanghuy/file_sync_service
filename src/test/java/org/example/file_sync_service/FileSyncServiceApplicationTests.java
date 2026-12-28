package org.example.file_sync_service;
import org.example.file_sync_service.file_context.application.port.IFileStorageService;
import org.example.file_sync_service.file_context.application.port.UploadTimeoutPort;
import io.github.anhvohoanghuy.identityauth.auth.domain.model.TokenKey;
import org.junit.jupiter.api.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.JsonNode;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.security.MessageDigest;
import static org.assertj.core.api.Assertions.*;
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT, properties={
 "spring.datasource.url=jdbc:h2:mem:syncfile_ddd_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
 "spring.datasource.username=sa","spring.datasource.password=","spring.datasource.driver-class-name=org.h2.Driver",
 "spring.jpa.hibernate.ddl-auto=create-drop","spring.jpa.database-platform=org.hibernate.dialect.H2Dialect","spring.jpa.show-sql=false",
 "minio.auto-create-bucket=false","minio.endpoint=http://127.0.0.1:1","minio.access-key=test-only","minio.secret-key=test-only-secret","minio.bucket=isolated-test",
 "app.redis.expiration-listener-enabled=false","app.admin.username=testops","app.admin.password=isolated-admin-password-not-production","jwt.secret=isolated-test-not-a-production-key-1234567890000000000","jwt.access-expiration=600000","jwt.refresh-expiration=3600000"})
class FileSyncServiceApplicationTests {
 @LocalServerPort int port;
 @Autowired ObjectMapper mapper;
 @Autowired JdbcTemplate jdbc;
 @Autowired IFileStorageService storage;
 @Autowired org.example.file_sync_service.identity_context.application.AccountLifecycleService lifecycle;
 HttpClient client=HttpClient.newHttpClient();
 @Test void authFileLifecycleAndOwnership() throws Exception {
  JsonNode a=register("alice"),b=register("bob");String access=a.get("accessToken").asString(),other=b.get("accessToken").asString(),refresh=a.get("refreshToken").asString();
  assertThat(jdbc.queryForObject("select count(*) from refresh_tokens where token=?",Long.class,refresh)).isZero();assertThat(jdbc.queryForObject("select count(*) from refresh_tokens where token=?",Long.class,TokenKey.hash(refresh))).isEqualTo(1);
  var me=req("GET","/users/me",access,null,null);assertThat(me.statusCode()).isEqualTo(200);String userId=json(me).get("id").asString();assertThat(req("GET","/users/"+userId,other,null,null).statusCode()).isEqualTo(404);
  var init=req("POST","/files/uploads",access,"{\"path\":\"docs\",\"fileName\":\"sample.txt\",\"size\":3}","dev-a");assertThat(init.statusCode()).isEqualTo(200);String id=json(init).get("fileUploadId").asString();
  assertThat(req("PUT","/files/uploads/"+id+"/parts/1",other,"abc",null).statusCode()).isEqualTo(404);
  assertThat(req("PUT","/files/uploads/"+id+"/parts/1",access,"abc",null).statusCode()).isEqualTo(200);
  var complete=req("POST","/files/uploads/"+id+"/complete",access,"{\"partNumbers\":[1]}",null);assertThat(complete.statusCode()).isEqualTo(200);assertThat(json(complete).get("status").asString()).isEqualTo("COMPLETED");
  assertThat(req("POST","/files/uploads/"+id+"/complete",access,"{\"partNumbers\":[1]}",null).statusCode()).isEqualTo(200);
  assertThat(json(req("GET","/files",other,null,null)).size()).isZero();assertThat(json(req("GET","/files",access,null,null)).size()).isEqualTo(1);
  var downloaded=req("GET","/files/"+id+"/download",access,null,null);assertThat(downloaded.statusCode()).isEqualTo(200);assertThat(downloaded.body()).isEqualTo("abc");assertThat(req("GET","/files/"+id+"/download",other,null,null).statusCode()).isEqualTo(404);
  assertThat(req("DELETE","/files/"+id,access,null,null).statusCode()).isEqualTo(204);assertThat(req("GET","/files/"+id+"/download",access,null,null).statusCode()).isEqualTo(409);assertThat(json(req("GET","/files/"+id,access,null,null)).get("status").asString()).isEqualTo("DELETED");
  var empty=req("POST","/files/uploads",access,"{\"path\":\"docs\",\"fileName\":\"empty.txt\",\"size\":0}","dev-a");String emptyId=json(empty).get("fileUploadId").asString();assertThat(req("POST","/files/uploads/"+emptyId+"/complete",access,"{\"partNumbers\":[]}",null).statusCode()).isEqualTo(200);
  var bad=req("POST","/files/uploads",access,"{\"fileName\":\"wrong.txt\",\"size\":5}","dev-a");String badId=json(bad).get("fileUploadId").asString();assertThat(req("PUT","/files/uploads/"+badId+"/parts/1",access,"abc",null).statusCode()).isEqualTo(200);assertThat(req("POST","/files/uploads/"+badId+"/complete",access,"{\"partNumbers\":[1]}",null).statusCode()).isEqualTo(409);assertThat(json(req("GET","/files/"+badId,access,null,null)).get("status").asString()).isEqualTo("CHECKSUM_MISMATCH");
  var next=req("POST","/auth/refresh",null,"{\"refreshToken\":\""+refresh+"\"}",null);assertThat(next.statusCode()).isEqualTo(200);String nextRefresh=json(next).get("refreshToken").asString();
  assertThat(req("POST","/auth/refresh",null,"{\"refreshToken\":\""+refresh+"\"}",null).statusCode()).isEqualTo(401);assertThat(req("POST","/auth/refresh",null,"{\"refreshToken\":\""+nextRefresh+"\"}",null).statusCode()).isEqualTo(401);
 }
 @Test void googleAuthPreservesOwnerAndRequiresExplicitLink() throws Exception {
  var local=register("googleowner"); String access=local.get("accessToken").asString();
  String before=json(req("GET","/users/me",access,null,null)).get("id").asString();
  String payload=approved("/auth/google",null,"owner");
  assertThat(req("POST","/auth/google/exchange",null,payload,null).statusCode()).isEqualTo(409);
  String linked=approved("/auth/google/link",access,"owner");
  linked=linked.substring(0,linked.length()-1)+",\"password\":\"test-pass-123\"}";
  assertThat(req("POST","/auth/google/link/exchange",null,linked,null).statusCode()).isEqualTo(401);
  assertThat(req("POST","/auth/google/exchange",null,linked,null).statusCode()).isEqualTo(401);
  assertThat(req("POST","/auth/google/link/exchange",access,linked,null).statusCode()).isEqualTo(204);
  payload=approved("/auth/google",null,"owner");
  var login=req("POST","/auth/google/exchange",null,payload,null);assertThat(login.statusCode()).as(login.body()).isEqualTo(200);
  String reused=json(login).get("accessToken").asString();assertThat(json(req("GET","/users/me",reused,null,null)).get("id").asString()).isEqualTo(before);
  assertThat(req("POST","/auth/google/exchange",null,payload,null).statusCode()).isEqualTo(401);
  payload=approved("/auth/google",null,"new");
  var created=req("POST","/auth/google/exchange",null,payload,null);assertThat(created.statusCode()).as(created.body()).isEqualTo(200);
  assertThat(json(req("GET","/users/me",json(created).get("accessToken").asString(),null,null)).get("id").asString()).isNotEqualTo(before);
  assertThat(req("POST","/auth/google/challenge",null,"{}",null).statusCode()).isEqualTo(401);
 }
 @Test void desktopGoogleRelayAuthenticatesOnlyWithPkce() throws Exception {
  String verifier="C".repeat(43), challenge=Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
  var started=req("POST","/auth/google/desktop/start",null,"{\"challenge\":\""+challenge+"\"}",null);assertThat(started.statusCode()).isEqualTo(200);
  String id=json(started).get("id").asString();
  assertThat(req("GET","/auth/google/desktop/browser?flow="+id,null,null,null).statusCode()).isEqualTo(200);
  String exchange="{\"id\":\""+id+"\",\"verifier\":\""+verifier+"\"}";
  assertThat(req("POST","/auth/google/desktop/exchange",null,exchange,null).statusCode()).isEqualTo(202);
  approve(id,"new");
  assertThat(req("POST","/auth/google/desktop/exchange",null,"{\"id\":\""+id+"\",\"verifier\":\""+"B".repeat(43)+"\"}",null).statusCode()).isEqualTo(401);
  var success=req("POST","/auth/google/desktop/exchange",null,exchange,null);assertThat(success.statusCode()).as(success.body()).isEqualTo(200);
  assertThat(req("GET","/users/me",json(success).get("accessToken").asString(),null,null).statusCode()).isEqualTo(200);
  assertThat(req("POST","/auth/google/desktop/exchange",null,exchange,null).statusCode()).isEqualTo(401);
 }
 private String approved(String prefix,String access,String code)throws Exception{
  String verifier="C".repeat(43), challenge=Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
  var start=req("POST",prefix+"/start",access,"{\"challenge\":\""+challenge+"\"}",null);assertThat(start.statusCode()).isEqualTo(200);
  String id=json(start).get("id").asString();approve(id,code);return "{\"id\":\""+id+"\",\"verifier\":\""+verifier+"\"}";
 }
 private void approve(String id,String code)throws Exception{
  var page=req("GET","/auth/google/browser?flow="+id,null,null,null);assertThat(page.statusCode()).isEqualTo(200);
  String confirm=page.headers().firstValue("Set-Cookie").orElseThrow().split(";")[0];
  var authReq=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/auth/google/authorize")).header("Cookie",confirm).header("Content-Type","application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString("flow="+id)).build();
  var auth=client.send(authReq,HttpResponse.BodyHandlers.ofString());assertThat(auth.statusCode()).isEqualTo(303);
  String location=auth.headers().firstValue("Location").orElseThrow();String state=URI.create(location).getQuery().split("=")[1];
  String cookie=auth.headers().firstValue("Set-Cookie").orElseThrow().split(";")[0];
  String path="/auth/google/callback?state="+state+"&code="+code;
  assertThat(req("GET",path,null,null,null).statusCode()).isEqualTo(401);
  var request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+path)).header("Cookie",cookie).GET().build();
  var callback=client.send(request,HttpResponse.BodyHandlers.ofString());
  assertThat(callback.statusCode()).as(callback.body()).isEqualTo(303);
  String result=callback.headers().firstValue("Location").orElseThrow();assertThat(result).isEqualTo("/auth/google/result?status=ok");
  assertThat(req("GET",result,null,null,null).body()).contains("Google verified").doesNotContain("accessToken","refreshToken");
  assertThat(client.send(request,HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(401);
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
 @Test void deletionLocksNowDrainsUploadsAndPurgesOnlyAfter30Days() throws Exception {
  var a=register("lifecyclevictim");var other=register("lifecycleother");
  String token=a.get("accessToken").asString(),otherToken=other.get("accessToken").asString();
  UUID id=UUID.fromString(json(req("GET","/users/me",token,null,null)).get("id").asString());
  UUID otherId=UUID.fromString(json(req("GET","/users/me",otherToken,null,null)).get("id").asString());
  var stored=req("POST","/files/uploads",token,"{\"path\":\"docs\",\"fileName\":\"keep.bin\",\"size\":3}","dev-life");
  String fid=json(stored).get("fileUploadId").asString();assertThat(req("PUT","/files/uploads/"+fid+"/parts/1",token,"abc",null).statusCode()).isEqualTo(200);
  assertThat(req("POST","/files/uploads/"+fid+"/complete",token,"{\"partNumbers\":[1]}",null).statusCode()).isEqualTo(200);
  var second=req("POST","/files/uploads",otherToken,"{\"path\":\"docs\",\"fileName\":\"other.bin\",\"size\":3}","dev-life");
  String oid=json(second).get("fileUploadId").asString();assertThat(req("PUT","/files/uploads/"+oid+"/parts/1",otherToken,"xyz",null).statusCode()).isEqualTo(200);assertThat(req("POST","/files/uploads/"+oid+"/complete",otherToken,"{\"partNumbers\":[1]}",null).statusCode()).isEqualTo(200);
  var pending=req("POST","/files/uploads",token,"{\"path\":\"docs\",\"fileName\":\"cancel.bin\",\"size\":3}","dev-life");
  String pid=json(pending).get("fileUploadId").asString();
  var fake=(FakeStorage)storage;fake.blockKey="cancel.bin";fake.entered=new java.util.concurrent.CountDownLatch(1);fake.release=new java.util.concurrent.CountDownLatch(1);
  var pool=java.util.concurrent.Executors.newFixedThreadPool(3);
  fake.slowDownloadKey="keep.bin";fake.downloadStarted=new java.util.concurrent.CountDownLatch(1);fake.downloadClosed=new java.util.concurrent.CountDownLatch(1);
  try{
   var downloading=pool.submit(()->{try{var resp=req("GET","/files/"+fid+"/download",token,null,null);return resp.statusCode()!=200||resp.body().length()<3;}catch(IOException cancelled){return true;}});
   assertThat(fake.downloadStarted.await(7,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
   var writing=pool.submit(()->req("PUT","/files/uploads/"+pid+"/parts/1",token,"abc",null));
   assertThat(fake.entered.await(7,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
   var deleting=pool.submit(()->lifecycle.requestDeletion(id));
   long end=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(7);
   while(lifecycle.state(id).status()!=org.example.file_sync_service.identity_context.domain.AccountLifecycle.Status.DELETE_PENDING&&System.nanoTime()<end)Thread.sleep(50);
   assertThat(lifecycle.state(id).status().name()).isEqualTo("DELETE_PENDING");
   assertThat(req("GET","/files",token,null,null).statusCode()).isEqualTo(401);
   assertThat(deleting.isDone()).isFalse();
   assertThat(fake.downloadClosed.await(7,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
   assertThat(downloading.get(10,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
   fake.release.countDown();
   assertThat(writing.get(10,java.util.concurrent.TimeUnit.SECONDS).statusCode()).isGreaterThanOrEqualTo(400);
   var state=deleting.get(15,java.util.concurrent.TimeUnit.SECONDS);assertThat(state.drainPending()).isFalse();
   assertThat(java.time.Duration.between(state.requestedAt(),state.purgeAfter()).toDays()).isEqualTo(30);
   assertThat(fake.objects.keySet()).anyMatch(k->k.startsWith(id+"/")&&k.endsWith("keep.bin"));
   assertThat(fake.objects.keySet()).anyMatch(k->k.startsWith(otherId+"/")&&k.endsWith("other.bin"));
   assertThat(lifecycle.purgeIfDue(id,state.purgeAfter().minusSeconds(1))).isFalse();
   fake.failPurge=true;assertThatThrownBy(()->lifecycle.purgeIfDue(id,state.purgeAfter())).isInstanceOf(RuntimeException.class);fake.failPurge=false;
   assertThat(lifecycle.state(id).status().name()).isEqualTo("PURGING");
   assertThat(jdbc.queryForObject("select count(*) from users where email='lifecyclevictim@example.test'",Long.class)).isEqualTo(1);
   assertThat(lifecycle.purgeIfDue(id,state.purgeAfter())).isTrue();
   assertThat(fake.objects.keySet()).noneMatch(k->k.startsWith(id+"/"));
   assertThat(fake.objects.keySet()).anyMatch(k->k.startsWith(otherId+"/"));
   assertThat(jdbc.queryForObject("select count(*) from users where email='lifecyclevictim@example.test'",Long.class)).isZero();
   assertThat(lifecycle.state(id).status().name()).isEqualTo("DELETED");
   assertThat(req("GET","/files/"+oid+"/download",otherToken,null,null).body()).isEqualTo("xyz");
  }finally{fake.release.countDown();fake.blockKey=null;fake.slowDownloadKey=null;fake.failPurge=false;pool.shutdownNow();}
 }
 @Test void ordinaryLockIsNotDeletionAndSelfDeleteRequiresReauth() throws Exception {
  var a=register("ordinarylock");String token=a.get("accessToken").asString();UUID id=UUID.fromString(json(req("GET","/users/me",token,null,null)).get("id").asString());
  var state=lifecycle.setLocked(id,true);assertThat(state.status().name()).isEqualTo("LOCKED");assertThat(state.purgeAfter()).isNull();
  assertThat(lifecycle.purgeIfDue(id,java.time.Instant.now().plus(java.time.Duration.ofDays(60)))).isFalse();
  assertThat(lifecycle.setLocked(id,false).status().name()).isEqualTo("ACTIVE");
  String access=json(req("POST","/auth/login",null,"{\"username\":\"ordinarylock\",\"password\":\"test-pass-123\"}",null)).get("accessToken").asString();
  String wrong="{\"confirm\":\""+id+"\",\"username\":\"ordinarylock\",\"password\":\"wrong\"}";
  assertThat(req("DELETE","/users/me",access,wrong,null).statusCode()).isEqualTo(403);
  String correct="{\"confirm\":\""+id+"\",\"username\":\"ordinarylock\",\"password\":\"test-pass-123\"}";
  var result=req("DELETE","/users/me",access,correct,null);assertThat(result.statusCode()).as(result.body()).isEqualTo(202);
  assertThat(lifecycle.state(id).status().name()).isEqualTo("DELETE_PENDING");
  assertThat(lifecycle.cancelDeletion(id).status().name()).isEqualTo("LOCKED");
 }
 @Test void adminDashboardHasIsolatedSessionCsrfUserPolicyAndAudit() throws Exception {
  var regular=register("adminpolicyuser");String access=regular.get("accessToken").asString(), refresh=regular.get("refreshToken").asString();
  String id=json(req("GET","/users/me",access,null,null)).get("id").asString();
  assertThat(req("GET","/admin/api/summary",access,null,null).statusCode()).isIn(302,401,403);
  assertThat(req("GET","/admin",null,null,null).statusCode()).isIn(302,401,403);
  var admin=HttpClient.newBuilder().cookieHandler(new java.net.CookieManager(null,java.net.CookiePolicy.ACCEPT_ALL)).followRedirects(HttpClient.Redirect.NEVER).build();
  var login=adminReq(admin,"GET","/admin/login",null,null,null);assertThat(login.statusCode()).isEqualTo(200);
  String loginCsrf=extract(login.body(),"name='_csrf' value='([^']+)'");
  String loginBody="username=testops&password=isolated-admin-password-not-production&_csrf="+java.net.URLEncoder.encode(loginCsrf,StandardCharsets.UTF_8);
  assertThat(adminReq(admin,"POST","/admin/login",null,"username=testops&password=isolated-admin-password-not-production","application/x-www-form-urlencoded").statusCode()).isEqualTo(403);
  var signed=adminReq(admin,"POST","/admin/login",null,loginBody,"application/x-www-form-urlencoded");
  assertThat(signed.statusCode()).as(signed.body()).isEqualTo(302);
  assertThat(signed.headers().firstValue("Location").orElseThrow()).endsWith("/admin");
  var app=adminReq(admin,"GET","/admin",null,null,null);assertThat(app.statusCode()).isEqualTo(200);assertThat(app.body()).contains("/admin/assets/admin.js");
  String csrf=extract(app.body(),"name='csrf-token' content='([^']+)'");
  assertThat(adminReq(admin,"GET","/admin/assets/admin.js",null,null,null).statusCode()).isEqualTo(200);
  assertThat(adminReq(admin,"GET","/users/me",null,null,null).statusCode()).isEqualTo(401);
  var summary=adminReq(admin,"GET","/admin/api/summary",null,null,null);assertThat(summary.statusCode()).as(summary.body()).isEqualTo(200);assertThat(json(summary).get("users").asLong()).isGreaterThanOrEqualTo(1);
  var users=adminReq(admin,"GET","/admin/api/users?q=adminpolicyuser&page=0&size=10",null,null,null);assertThat(users.statusCode()).as(users.body()).isEqualTo(200);
  assertThat(json(users).get("total").asLong()).isEqualTo(1);
  assertThat(users.body()).doesNotContain("passwordHash","refreshToken","accessToken");
  String policy="{\"locked\":false,\"quotaBytes\":5}";
  assertThat(adminReq(admin,"PUT","/admin/api/users/"+id+"/policy",null,policy,"application/json").statusCode()).isEqualTo(403);
  assertThat(adminReq(admin,"PUT","/admin/api/users/"+id+"/policy",csrf,policy,"application/json").statusCode()).isEqualTo(204);
  var over=req("POST","/files/uploads",access,"{\"path\":\"docs\",\"fileName\":\"big.txt\",\"size\":6}","dev-quota");assertThat(over.statusCode()).as(over.body()).isEqualTo(409);
  var allowed=req("POST","/files/uploads",access,"{\"path\":\"docs\",\"fileName\":\"small.txt\",\"size\":3}","dev-quota");assertThat(allowed.statusCode()).as(allowed.body()).isEqualTo(200);
  var reserved=req("POST","/files/uploads",access,"{\"path\":\"docs\",\"fileName\":\"other.txt\",\"size\":3}","dev-quota");assertThat(reserved.statusCode()).as(reserved.body()).isEqualTo(409);
  assertThat(adminReq(admin,"PUT","/admin/api/users/"+id+"/policy",csrf,"{\"locked\":true,\"quotaBytes\":5}","application/json").statusCode()).isEqualTo(204);
  assertThat(req("GET","/users/me",access,null,null).statusCode()).isEqualTo(401);
  assertThat(req("POST","/auth/login",null,"{\"username\":\"adminpolicyuser\",\"password\":\"test-pass-123\"}",null).statusCode()).isEqualTo(401);
  assertThat(req("POST","/auth/refresh",null,"{\"refreshToken\":\""+refresh+"\"}",null).statusCode()).isEqualTo(401);
  assertThat(adminReq(admin,"PUT","/admin/api/users/"+id+"/policy",csrf,"{\"locked\":false,\"quotaBytes\":null}","application/json").statusCode()).isEqualTo(204);
  assertThat(req("POST","/auth/login",null,"{\"username\":\"adminpolicyuser\",\"password\":\"test-pass-123\"}",null).statusCode()).isEqualTo(200);
  assertThat(adminReq(admin,"POST","/admin/api/users/"+id+"/revoke",csrf,null,null).statusCode()).isEqualTo(204);
  assertThat(adminReq(admin,"DELETE","/admin/api/users/"+id+"?confirm=wrong",csrf,null,null).statusCode()).isEqualTo(400);
  var deleting=adminReq(admin,"DELETE","/admin/api/users/"+id+"?confirm="+id,csrf,null,null);assertThat(deleting.statusCode()).as(deleting.body()).isEqualTo(202);
  assertThat(json(deleting).get("status").asString()).isEqualTo("DELETE_PENDING");
  assertThat(adminReq(admin,"POST","/admin/api/users/"+id+"/cancel-delete",csrf,null,null).statusCode()).isEqualTo(200);
  assertThat(lifecycle.state(UUID.fromString(id)).status().name()).isEqualTo("LOCKED");

  var concurrentUser=register("concurrentquota");String concurrentAccess=concurrentUser.get("accessToken").asString();
  String concurrentId=json(req("GET","/users/me",concurrentAccess,null,null)).get("id").asString();
  assertThat(adminReq(admin,"PUT","/admin/api/users/"+concurrentId+"/policy",csrf,"{\"locked\":false,\"quotaBytes\":5}","application/json").statusCode()).isEqualTo(204);
  var executor=java.util.concurrent.Executors.newFixedThreadPool(2);
  try {
   var barrier=new java.util.concurrent.CyclicBarrier(2);
   var a=executor.submit(()->{barrier.await();return req("POST","/files/uploads",concurrentAccess,"{\"path\":\"docs\",\"fileName\":\"a.txt\",\"size\":3}","dev-concurrent").statusCode();});
   var b=executor.submit(()->{barrier.await();return req("POST","/files/uploads",concurrentAccess,"{\"path\":\"docs\",\"fileName\":\"b.txt\",\"size\":3}","dev-concurrent").statusCode();});
   assertThat(java.util.List.of(a.get(20,java.util.concurrent.TimeUnit.SECONDS),b.get(20,java.util.concurrent.TimeUnit.SECONDS))).containsExactlyInAnyOrder(200,409);
  } finally {executor.shutdownNow();}

  var audit=adminReq(admin,"GET","/admin/api/audit",null,null,null);assertThat(audit.statusCode()).isEqualTo(200);assertThat(audit.body()).contains("UPDATE_POLICY","REVOKE_REFRESH",id);
  assertThat(adminReq(admin,"GET","/admin/api/uploads",null,null,null).statusCode()).isEqualTo(200);
  assertThat(adminReq(admin,"POST","/admin/logout",csrf,null,null).statusCode()).isEqualTo(302);
  assertThat(adminReq(admin,"GET","/admin/api/summary",null,null,null).statusCode()).isIn(302,401,403);
 }
 private String extract(String html,String expression){var m=java.util.regex.Pattern.compile(expression).matcher(html);assertThat(m.find()).as("CSRF available").isTrue();return m.group(1);}
 private HttpResponse<String> adminReq(HttpClient admin,String method,String path,String csrf,String body,String type)throws Exception{
  var builder=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+path));
  if(csrf!=null)builder.header("X-CSRF-TOKEN",csrf);if(type!=null)builder.header("Content-Type",type);
  return admin.send(builder.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(body)).build(),HttpResponse.BodyHandlers.ofString());
 }
 private JsonNode register(String name)throws Exception{var r=req("POST","/auth/register",null,"{\"username\":\""+name+"\",\"email\":\""+name+"@example.test\",\"password\":\"test-pass-123\"}",null);assertThat(r.statusCode()).as(r.body()).isEqualTo(201);return json(r);}
 private JsonNode json(HttpResponse<String> r){return mapper.readTree(r.body());}
 private HttpResponse<String> req(String method,String path,String token,String body,String device)throws Exception{
  var builder=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+path));if(token!=null)builder.header("Authorization","Bearer "+token);if(device!=null)builder.header("X-Device-Id",device);if(body!=null)builder.header("Content-Type",method.equals("PUT")?"application/octet-stream":"application/json");return client.send(builder.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(body)).build(),HttpResponse.BodyHandlers.ofString());
 }
 @TestConfiguration static class ExternalTestAdapters {
  @Bean @Primary org.example.file_sync_service.auth.application.port.GoogleOAuthClient fakeGoogle() {
    return new org.example.file_sync_service.auth.application.port.GoogleOAuthClient() {
     public boolean enabled(){return true;} public URI authorize(String state,String nonce,String providerVerifier){return URI.create("https://accounts.google.com/o/oauth2/v2/auth?state="+state);}
     public io.github.anhvohoanghuy.identityauth.identity_context.application.api.VerifiedExternalIdentity exchange(String credential,String nonce,String providerVerifier){
       if(nonce==null||!(credential.equals("owner")||credential.equals("new")))throw new io.github.anhvohoanghuy.identityauth.common.exception.AppException("GOOGLE_TOKEN_INVALID","Invalid token",io.github.anhvohoanghuy.identityauth.common.exception.ErrorType.UNAUTHORIZED);
       return new io.github.anhvohoanghuy.identityauth.identity_context.application.api.VerifiedExternalIdentity(credential,credential.equals("owner")?"googleowner@example.test":"new@gmail.com","Google user",true);
     }
    };
  }
  @Bean @Primary IFileStorageService fakeStorage(){return new FakeStorage();}
  @Bean @Primary UploadTimeoutPort fakeTimeout(){return new UploadTimeoutPort(){private final Set<UUID> ids=ConcurrentHashMap.newKeySet();public void addOrRefreshUploadTimeout(UUID id){ids.add(id);}public void removeUploadTimeout(UUID id){ids.remove(id);}public boolean isActive(UUID id){return ids.contains(id);}};}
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

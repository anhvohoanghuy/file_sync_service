package org.example.file_sync_service.account.infrastructure;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import org.example.file_sync_service.account.application.*;
import org.example.file_sync_service.common.exception.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;
@Component
public class RemoteAccountServices implements AccountDirectory, SessionAdministration {
 private final URI identity,auth; private final String token; private final ObjectMapper mapper;
 private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).followRedirects(HttpClient.Redirect.NEVER).build();
 public RemoteAccountServices(@Value("${services.identity-url}") String i,@Value("${services.auth-url}") String a,@Value("${services.internal-token}") String token,ObjectMapper mapper){
  this.identity=base(i);this.auth=base(a);this.token=token;this.mapper=mapper;
  if(token==null||token.getBytes(StandardCharsets.UTF_8).length<32)throw new IllegalStateException("INTERNAL_SERVICE_TOKEN requires at least 32 bytes");
 }
 private URI base(String value){URI u=URI.create(value);if(!List.of("http","https").contains(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||u.getQuery()!=null||u.getFragment()!=null)throw new IllegalStateException("Invalid service URL");return u;}
 private String execute(URI origin,String method,String path,Object body){
  try{
   var b=HttpRequest.newBuilder(origin.resolve(path)).header("X-Internal-Token",token).timeout(Duration.ofSeconds(method.equals("GET")?4:40));
   var payload=body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body));
   if(body!=null)b.header("Content-Type","application/json");
   var r=client.send(b.method(method,payload).build(),HttpResponse.BodyHandlers.ofString());
   if(r.statusCode()>=200&&r.statusCode()<300)return r.body();
   if(r.statusCode()==404)throw new AppException("USER_NOT_FOUND","User not found",ErrorType.NOT_FOUND);
   if(r.statusCode()==403)throw new AppException("ACCOUNT_LOCKED","Account is locked",ErrorType.FORBIDDEN);
   if(r.statusCode()==409)throw new AppException("ACCOUNT_LIFECYCLE_CONFLICT","The state cannot be changed",ErrorType.CONFLICT);
   throw unavailable();
  }catch(AppException ex){throw ex;}catch(InterruptedException ex){Thread.currentThread().interrupt();throw unavailable();}catch(Exception ex){throw unavailable();}
 }
 private <T>T read(URI host,String method,String path,Object body,Class<T> type){try{return mapper.readValue(execute(host,method,path,body),type);}catch(AppException e){throw e;}catch(Exception e){throw unavailable();}}
 private static AppException unavailable(){return new AppException("ACCOUNT_SERVICE_UNAVAILABLE","Account service unavailable",ErrorType.SERVICE_UNAVAILABLE);}
 private String path(UUID id){return "/internal/identity/users/"+id;}
 public State state(UUID id){return read(identity,"GET",path(id)+"/state",null,State.class);}
 public State lock(UUID id,boolean value){return read(identity,"PUT",path(id)+"/lock",Map.of("locked",value),State.class);}
 public State delete(UUID id){return read(identity,"POST",path(id)+"/delete",null,State.class);}
 public State cancel(UUID id){return read(identity,"POST",path(id)+"/cancel-delete",null,State.class);}
 public Summary summary(){return read(identity,"GET","/internal/identity/summary",null,Summary.class);}
 public Page users(String s,int p,int size){return read(identity,"GET","/internal/identity/users?search="+URLEncoder.encode(s,StandardCharsets.UTF_8)+"&page="+p+"&size="+size,null,Page.class);}
 record Count(long count){}
 record Providers(Map<UUID,List<String>> providers){}
 public void revoke(UUID id){execute(auth,"POST","/internal/auth/users/"+id+"/revoke",null);}
 public long activeSessions(){return read(auth,"GET","/internal/auth/sessions/count",null,Count.class).count();}
 public Map<UUID,List<String>> providers(List<UUID> ids){return ids.isEmpty()?Map.of():read(auth,"POST","/internal/auth/providers",Map.of("ids",ids),Providers.class).providers();}
}
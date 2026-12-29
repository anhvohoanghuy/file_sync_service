package org.example.file_sync_service.account.infrastructure;
import java.util.*;
import org.example.file_sync_service.account.application.AccountAccess;
import org.example.file_sync_service.common.exception.*;
import org.springframework.stereotype.Component;
import org.springframework.data.redis.core.StringRedisTemplate;
@Component
public class RedisAccountAccess implements AccountAccess {
 private final StringRedisTemplate redis;
 public RedisAccountAccess(StringRedisTemplate redis){this.redis=redis;}
 private void requireState(String value){
  if(value==null||value.startsWith("FENCED:"))throw unavailable();
  if(!value.matches("ACTIVE:[0-9]+"))throw new AppException("ACCOUNT_LOCKED","Account is locked",ErrorType.FORBIDDEN);
 }
 private AppException unavailable(){return new AppException("ACCOUNT_SERVICE_UNAVAILABLE","Account state unavailable or syncing",ErrorType.SERVICE_UNAVAILABLE);}
 private AppException stale(){return new AppException("TOKEN_STALE","Access token must be refreshed",ErrorType.UNAUTHORIZED);}
 public void requireActive(UUID id){String value;try{value=redis.opsForValue().get("identity:account:"+id);}catch(RuntimeException e){throw unavailable();}requireState(value);}
 public void requireSession(UUID id,long version,UUID sid,UUID jti){
  List<String> values;
  try{values=redis.opsForValue().multiGet(List.of("identity:account:"+id,"auth:session:"+sid));}
  catch(RuntimeException e){throw unavailable();}
  if(values==null||values.size()!=2)throw unavailable();
  requireState(values.get(0));
  if(!("ACTIVE:"+version).equals(values.get(0))||!(id+":"+jti+":"+version).equals(values.get(1)))throw stale();
 }
}
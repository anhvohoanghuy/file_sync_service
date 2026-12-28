package org.example.file_sync_service.admin_context.infrastructure;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.example.file_sync_service.config.MinioProperties;
import org.springframework.stereotype.Component;
import lombok.RequiredArgsConstructor;
@Component @RequiredArgsConstructor
public class AdminHealth implements org.example.file_sync_service.admin_context.application.AdminHealthPort{
 private final DataSource db;private final RedisConnectionFactory redis;private final MinioProperties minio;
 private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).followRedirects(HttpClient.Redirect.NEVER).build();
 private interface Test{boolean run()throws Exception;}
 private Status probe(String name,Test action){long begin=System.nanoTime();boolean ok=false;try{ok=action.run();}catch(Exception ignored){}return new Status(name,ok,(System.nanoTime()-begin)/1000000);}
 @Override public List<Status> check(){
  return List.of(probe("Backend",()->true),probe("Database",()->{try(var c=db.getConnection();var stmt=c.createStatement()){stmt.setQueryTimeout(2);try(var rs=stmt.executeQuery("SELECT 1")){return rs.next();}}}),
    probe("Redis",()->{try(var c=redis.getConnection()){return "PONG".equalsIgnoreCase(c.ping());}}),
    probe("MinIO",()->http.send(HttpRequest.newBuilder(URI.create(minio.getEndpoint()).resolve("/minio/health/live")).timeout(Duration.ofSeconds(3)).GET().build(),HttpResponse.BodyHandlers.discarding()).statusCode()==200));
 }
}

package org.example.file_sync_service;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.WebApplicationType;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
class JwtConfigurationFailureTest {
 @Test void appFailsClosedWithoutJwtSecret() {
  assertThatThrownBy(()->{
    try(var context=new SpringApplicationBuilder(FileSyncServiceApplication.class)
        .web(WebApplicationType.SERVLET)
        .run("--spring.datasource.url=jdbc:h2:mem:missing_secret;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE","--spring.datasource.username=sa","--spring.datasource.password=","--spring.datasource.driver-class-name=org.h2.Driver","--server.port=0","--jwt.secret=","--spring.jpa.hibernate.ddl-auto=create-drop","--minio.auto-create-bucket=false","--minio.endpoint=http://127.0.0.1:1","--minio.access-key=test-only","--minio.secret-key=test-only-secret","--minio.bucket=isolated-test","--app.redis.expiration-listener-enabled=false")) {}
  }).hasStackTraceContaining("JWT secret must be supplied through environment");
 }
}

package org.example.file_sync_service.architecture;
import java.nio.file.*;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
class ArchitectureBoundaryTest {
 @Test void dependenciesPointInward() throws Exception {
  Path root=Path.of("src/main/java/org/example/file_sync_service");
  try(var files=Files.walk(root)){
   for(Path p:files.filter(f->f.toString().endsWith(".java")).toList()){
    String path=root.relativize(p).toString().replace('\\','/');String s=Files.readString(p);
    if(path.contains("/domain/"))assertThat(s).as(path).doesNotContain("import org.springframework.","import jakarta.persistence.",".infrastructure.",".presentation.",".application.");
    if(path.contains("/application/"))assertThat(s).as(path).doesNotContain(".infrastructure.",".presentation.","import jakarta.persistence.","import org.springframework.http.");
    assertThat(path).doesNotStartWith("auth/").doesNotStartWith("identity_context/");
    assertThat(s).as(path).doesNotContain("io.github.anhvohoanghuy.identityauth.","identity_context.infrastructure.");
   }
  }
 }
}

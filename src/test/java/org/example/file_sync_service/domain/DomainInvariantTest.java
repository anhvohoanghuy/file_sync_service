package org.example.file_sync_service.domain;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import io.github.anhvohoanghuy.identityauth.identity_context.domain.model.aggregate.User;
import io.github.anhvohoanghuy.identityauth.identity_context.domain.model.entity.Role;
import org.example.file_sync_service.file_context.domain.model.aggregate.SyncedFile;
import org.example.file_sync_service.file_context.domain.model.enums.FileStatus;
import org.example.file_sync_service.file_context.domain.model.valueobject.RelativeFilePath;
import io.github.anhvohoanghuy.identityauth.auth.domain.model.RefreshSession;
import io.github.anhvohoanghuy.identityauth.auth.domain.model.TokenKey;
import static org.assertj.core.api.Assertions.*;
class DomainInvariantTest {
 @Test void userRoleIsStableAndCannotBeAssignedTwice(){var u=User.register("test","test@example.com");var role=Role.create("USER");u.assignRole(role);u.assignRole(role);assertThat(u.getUserRoles()).hasSize(1);assertThat(u.getUserRoles().iterator().next().getUserId()).isEqualTo(u.getId());assertThatThrownBy(()->u.getUserRoles().clear()).isInstanceOf(UnsupportedOperationException.class);assertThatThrownBy(()->User.register("test","invalid")).isInstanceOf(IllegalArgumentException.class);}
 @Test void pathRejectsTraversalAndAbsolute(){assertThat(RelativeFilePath.of("docs\\work","readme.txt").value()).isEqualTo("docs/work/readme.txt");assertThat(RelativeFilePath.of("docs","readme.txt").withSuffix(1).value()).isEqualTo("docs/readme (1).txt");assertThatThrownBy(()->RelativeFilePath.of("../other","x")).isInstanceOf(IllegalArgumentException.class);assertThatThrownBy(()->RelativeFilePath.of("C:\\Windows","x")).isInstanceOf(IllegalArgumentException.class);assertThatThrownBy(()->RelativeFilePath.of("","../x")).isInstanceOf(IllegalArgumentException.class);}
 @Test void aggregateEnforcesLifecycle(){var f=SyncedFile.register(UUID.randomUUID(),"dev","docs/test","key",3,null);assertThatThrownBy(f::markVerifying).isInstanceOf(IllegalStateException.class);f.markInitiated();assertThatThrownBy(f::markDeleted).isInstanceOf(IllegalStateException.class);f.markUploading();f.markVerifying();assertThatThrownBy(()->f.completeUpload(2,"sha256:a")).isInstanceOf(IllegalArgumentException.class);f.completeUpload(3,"sha256:a");assertThat(f.isDownloadable()).isTrue();assertThatThrownBy(f::markAborted).isInstanceOf(IllegalStateException.class);f.markDeleted();assertThat(f.getStatus()).isEqualTo(FileStatus.DELETED);f.markDeleted();}
 @Test void emptyFileAndRefreshDomain(){var f=SyncedFile.register(UUID.randomUUID(),"dev","empty","key",0,null);f.markInitiated();f.markVerifying();f.completeUpload(0,"sha256:a");assertThat(f.isDownloadable()).isTrue();Instant now=Instant.now();var token=RefreshSession.active(TokenKey.hash("old"),UUID.randomUUID(),now.plusSeconds(20),now,null,null);var rotated=token.rotate(TokenKey.hash("new"),now,null,null);assertThat(rotated.isRevoked()).isTrue();assertThat(rotated.replacedByToken()).isEqualTo(TokenKey.hash("new"));assertThat(rotated.toString()).doesNotContain(TokenKey.hash("new"));assertThatThrownBy(()->rotated.rotate("other",now,null,null)).isInstanceOf(IllegalStateException.class);}
}

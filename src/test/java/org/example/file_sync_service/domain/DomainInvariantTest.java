package org.example.file_sync_service.domain;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.example.file_sync_service.file_context.domain.model.aggregate.SyncedFile;
import org.example.file_sync_service.file_context.domain.model.enums.FileStatus;
import org.example.file_sync_service.file_context.domain.model.valueobject.RelativeFilePath;
import static org.assertj.core.api.Assertions.*;
class DomainInvariantTest {
 @Test void pathRejectsTraversalAndAbsolute(){assertThat(RelativeFilePath.of("docs\\work","readme.txt").value()).isEqualTo("docs/work/readme.txt");assertThat(RelativeFilePath.of("docs","readme.txt").withSuffix(1).value()).isEqualTo("docs/readme (1).txt");assertThatThrownBy(()->RelativeFilePath.of("../other","x")).isInstanceOf(IllegalArgumentException.class);assertThatThrownBy(()->RelativeFilePath.of("C:\\Windows","x")).isInstanceOf(IllegalArgumentException.class);assertThatThrownBy(()->RelativeFilePath.of("","../x")).isInstanceOf(IllegalArgumentException.class);}
 @Test void aggregateEnforcesLifecycle(){var f=SyncedFile.register(UUID.randomUUID(),"dev","docs/test","key",3,null);assertThatThrownBy(f::markVerifying).isInstanceOf(IllegalStateException.class);f.markInitiated();assertThatThrownBy(f::markDeleted).isInstanceOf(IllegalStateException.class);f.markUploading();f.markVerifying();assertThatThrownBy(()->f.completeUpload(2,"sha256:a")).isInstanceOf(IllegalArgumentException.class);f.completeUpload(3,"sha256:a");assertThat(f.isDownloadable()).isTrue();assertThatThrownBy(f::markAborted).isInstanceOf(IllegalStateException.class);f.markDeleted();assertThat(f.getStatus()).isEqualTo(FileStatus.DELETED);f.markDeleted();}
 @Test void emptyFileLifecycle(){var f=SyncedFile.register(UUID.randomUUID(),"dev","empty","key",0,null);f.markInitiated();f.markVerifying();f.completeUpload(0,"sha256:a");assertThat(f.isDownloadable()).isTrue();}
}

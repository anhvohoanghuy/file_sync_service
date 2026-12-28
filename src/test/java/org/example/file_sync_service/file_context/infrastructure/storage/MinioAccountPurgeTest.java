package org.example.file_sync_service.file_context.infrastructure.storage;
import io.minio.*;
import io.minio.messages.Item;
import org.example.file_sync_service.config.MinioProperties;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
class MinioAccountPurgeTest {
 private MinioFileStorageService storage(MinioClient client){var p=new MinioProperties();p.setBucket("test");return new MinioFileStorageService(client,p);}
 private Item item(String key,String version){var i=mock(Item.class);when(i.objectName()).thenReturn(key);when(i.versionId()).thenReturn(version);when(i.isDir()).thenReturn(false);return i;}
 private MinioClient mockClient(io.minio.messages.VersioningConfiguration.Status mode)throws Exception{MinioClient c=mock(MinioClient.class);var config=mode==io.minio.messages.VersioningConfiguration.Status.OFF?new io.minio.messages.VersioningConfiguration():new io.minio.messages.VersioningConfiguration(mode,null,null,null);when(c.getBucketVersioning(any(GetBucketVersioningArgs.class))).thenReturn(config);return c;}
 @Test void removesExactlyReturnedVersionsAndVerifiesEmpty()throws Exception{
  UUID owner=UUID.randomUUID();String prefix=owner+"/",key=prefix+"a.bin";
  MinioClient client=mockClient(io.minio.messages.VersioningConfiguration.Status.OFF);
  var versions=List.of(new Result<>(item(key,"v1")),new Result<>(item(key,"v2")),new Result<>(item(prefix+"b.parts/1",null)));
  when(client.listObjects(any(ListObjectsArgs.class))).thenReturn(versions,List.of(),List.of());
  storage(client).purgeUserObjects(owner);
  var remove=org.mockito.ArgumentCaptor.forClass(RemoveObjectArgs.class);verify(client,times(3)).removeObject(remove.capture());
  assertThat(remove.getAllValues()).allMatch(x->x.object().startsWith(prefix));assertThat(remove.getAllValues().stream().map(RemoveObjectArgs::versionId).toList()).containsExactly("v1","v2",null);
  var query=org.mockito.ArgumentCaptor.forClass(ListObjectsArgs.class);verify(client,times(3)).listObjects(query.capture());
  assertThat(query.getAllValues()).allMatch(x->x.prefix().equals(prefix)&&x.recursive());
  assertThat(query.getAllValues().stream().map(ListObjectsArgs::includeVersions).toList()).containsExactly(true,true,false);
 }
 @Test void forbidsUnexpectedPrefixAndNoProgress()throws Exception{
  UUID user=UUID.randomUUID();MinioClient foreign=mockClient(io.minio.messages.VersioningConfiguration.Status.OFF);
  var foreignRows=List.of(new Result<>(item(UUID.randomUUID()+"/file","v1")));
  when(foreign.listObjects(any(ListObjectsArgs.class))).thenReturn(foreignRows);
  assertThatThrownBy(()->storage(foreign).purgeUserObjects(user)).isInstanceOf(RuntimeException.class);verify(foreign,never()).removeObject(any(RemoveObjectArgs.class));
  MinioClient stuck=mockClient(io.minio.messages.VersioningConfiguration.Status.OFF);var stuckRows=List.of(new Result<>(item(user+"/file","v1")));when(stuck.listObjects(any(ListObjectsArgs.class))).thenReturn(stuckRows);
  assertThatThrownBy(()->storage(stuck).purgeUserObjects(user)).isInstanceOf(RuntimeException.class);verify(stuck,times(1)).removeObject(any(RemoveObjectArgs.class));
 }
 @Test void explicitNullVersionInSuspendedBucket()throws Exception{
  UUID owner=UUID.randomUUID();var c=mockClient(io.minio.messages.VersioningConfiguration.Status.SUSPENDED);var rows=List.of(new Result<>(item(owner+"/file",null)));when(c.listObjects(any(ListObjectsArgs.class))).thenReturn(rows,List.of(),List.of());
  storage(c).purgeUserObjects(owner);var args=org.mockito.ArgumentCaptor.forClass(RemoveObjectArgs.class);verify(c).removeObject(args.capture());assertThat(args.getValue().versionId()).isEqualTo("null");
 }
}

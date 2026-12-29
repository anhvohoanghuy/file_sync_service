package org.example.file_sync_service.file_context.infrastructure.storage;

import io.minio.*;
import java.io.ByteArrayInputStream;
import java.security.MessageDigest;
import java.util.*;
import org.example.file_sync_service.config.MinioProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static org.assertj.core.api.Assertions.*;

/** Opt-in integration regression against a disposable loopback MinIO bucket. */
@EnabledIfEnvironmentVariable(named="FILE_SYNC_MINIO_SMOKE",matches="yes")
class MinioComposeSmokeTest {
 @Test void composesFivePartsIncludingSmallLastPart() throws Exception {
  String endpoint=System.getenv("FILE_SYNC_MINIO_SMOKE_ENDPOINT");
  assertThat(java.net.URI.create(endpoint).getHost()).isEqualTo("127.0.0.1");
  var client=MinioClient.builder().endpoint(endpoint).credentials(System.getenv("FILE_SYNC_MINIO_SMOKE_USER"),System.getenv("FILE_SYNC_MINIO_SMOKE_PASSWORD")).build();
  var bucket="fs-compose-smoke-"+UUID.randomUUID().toString().substring(0,12);
  client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
  var props=new MinioProperties();
  props.setBucket(bucket);
  var storage=new MinioFileStorageService(client,props);
  String key=UUID.randomUUID()+"/device/"+UUID.randomUUID()+"/result.bin";
  var hash=MessageDigest.getInstance("SHA-256");
  try {
   for(int i=1;i<=5;i++){
    byte[] part=new byte[i==5?1048593:8388608];
    Arrays.fill(part,(byte)i);
    hash.update(part);
    storage.uploadPart(key,i,new ByteArrayInputStream(part),part.length);
   }
   assertThat(storage.composeParts(key,List.of(1,2,3,4,5))).isEqualTo(34603025L);
   assertThat(storage.computeChecksum(key)).isEqualTo("sha256:"+HexFormat.of().formatHex(hash.digest()));
  }finally{
   storage.deleteParts(key,List.of(1,2,3,4,5));
   storage.deleteInvalidObject(key);
   client.removeBucket(RemoveBucketArgs.builder().bucket(bucket).build());
  }
 }
}

package org.example.file_sync_service.file_context.infrastructure.entity;
import jakarta.persistence.*;
import java.util.UUID;
@Entity @Table(name="file_sync_upload_part_reservations",uniqueConstraints=@UniqueConstraint(name="uk_upload_part_reservation",columnNames={"upload_id","part_number"}),indexes=@Index(name="idx_upload_part_reservation_upload",columnList="upload_id"))
public class UploadPartReservation {
 @Id public UUID id;
 @Column(name="upload_id",nullable=false) public UUID uploadId;
 @Column(name="part_number",nullable=false) public int partNumber;
 @Column(nullable=false) public long byteCount;
 protected UploadPartReservation(){}
 public UploadPartReservation(UUID uploadId,int part,long bytes){id=UUID.randomUUID();this.uploadId=uploadId;partNumber=part;byteCount=bytes;}
}

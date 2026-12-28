package org.example.file_sync_service.file_context.infrastructure.repository;
import java.util.UUID;
import jakarta.persistence.*;
import io.github.anhvohoanghuy.identityauth.common.exception.*;
import org.example.file_sync_service.file_context.application.port.PartReservationPort;
import org.example.file_sync_service.file_context.infrastructure.entity.UploadPartReservation;
import org.springframework.stereotype.Repository;
/** Called inside the upload metadata row lock, not during storage I/O. */
@Repository
public class JpaPartReservation implements PartReservationPort {
 @PersistenceContext private EntityManager em;
 public void reserve(UUID uploadId,int part,long bytes,long declared){
  var rows=em.createQuery("select r from UploadPartReservation r where r.uploadId=:upload and r.partNumber=:part",UploadPartReservation.class).setParameter("upload",uploadId).setParameter("part",part).getResultList();
  var existing=rows.isEmpty()?null:rows.get(0);
  if(existing!=null&&existing.byteCount!=bytes)throw new AppException("PART_SIZE_CHANGED","Retry the immutable part with the same byte length",ErrorType.CONFLICT);
  long other=em.createQuery("select coalesce(sum(r.byteCount),0) from UploadPartReservation r where r.uploadId=:upload and r.partNumber<>:part",Long.class).setParameter("upload",uploadId).setParameter("part",part).getSingleResult();
  if(other>declared||bytes>declared-other)throw new AppException("PART_RESERVATION_EXCEEDED","Total reserved part bytes exceed declared file size",ErrorType.CONFLICT);
  if(existing==null)em.persist(new UploadPartReservation(uploadId,part,bytes));
 }
 public void clear(UUID uploadId){em.createQuery("delete from UploadPartReservation r where r.uploadId=:upload").setParameter("upload",uploadId).executeUpdate();}
}

package org.example.file_sync_service.file_context.application.service;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.locks.*;
import java.util.function.Supplier;
import io.github.anhvohoanghuy.identityauth.common.exception.*;
import org.springframework.stereotype.Component;
/** Bounded single-instance coordination: distinct parts may write concurrently;
 * finalization/abort waits for in-flight parts; same-part retries serialize.
 * Multiple API replicas must share durable/distributed coordination. */
@Component
public class UploadOperationGate {
 private static final int STRIPES=256;
 private final ReentrantReadWriteLock[] files=new ReentrantReadWriteLock[STRIPES];
 private final Semaphore[] slots=new Semaphore[STRIPES];
 private final ReentrantLock[] parts=new ReentrantLock[4096];
 private final Semaphore global=new Semaphore(32,true);
 public UploadOperationGate(){for(int i=0;i<STRIPES;i++){files[i]=new ReentrantReadWriteLock(true);slots[i]=new Semaphore(4,true);}for(int i=0;i<parts.length;i++)parts[i]=new ReentrantLock(true);}
 private int stripe(UUID id){if(id==null)throw new AppException("UPLOAD_ID_REQUIRED","Upload ID required",ErrorType.BAD_REQUEST);return Math.floorMod(id.hashCode(),STRIPES);}
 private AppException busy(){return new AppException("UPLOAD_BUSY","Too many concurrent parts; retry shortly",ErrorType.SERVICE_UNAVAILABLE);}
 public <T> T part(UUID id,int number,Supplier<T> operation){
  int i=stripe(id);if(!global.tryAcquire())throw busy();
  if(!slots[i].tryAcquire()){global.release();throw busy();}
  Lock read=files[i].readLock();Lock part=parts[Math.floorMod(31*id.hashCode()+number,parts.length)];
  read.lock();part.lock();
  try{return operation.get();}finally{part.unlock();read.unlock();slots[i].release();global.release();}
 }
 public <T> T exclusive(UUID id,Supplier<T> operation){Lock write=files[stripe(id)].writeLock();write.lock();try{return operation.get();}finally{write.unlock();}}
}

package org.example.file_sync_service.file_context.application.service;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;
@Component
public class OwnerQuotaLocks {
 private final Object[] stripes=new Object[256];
 public OwnerQuotaLocks(){for(int i=0;i<stripes.length;i++)stripes[i]=new Object();}
 public <T>T with(UUID id,Supplier<T> work){synchronized(stripes[Math.floorMod(id.hashCode(),stripes.length)]){return work.get();}}
}
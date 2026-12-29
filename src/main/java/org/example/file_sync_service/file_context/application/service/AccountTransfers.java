package org.example.file_sync_service.file_context.application.service;
import java.io.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.locks.ReentrantLock;
import org.example.file_sync_service.common.exception.*;
import org.springframework.stereotype.Component;
/** Single-instance admission and cancellable resource leases. A freeze closes admission before the DB transition. */
@Component
public class AccountTransfers {
 private final org.example.file_sync_service.account.application.AccountAccess accounts;
 private static final int STRIPES=256;
 private final Object[] monitors=new Object[STRIPES];
 private final ReentrantLock[] transitions=new ReentrantLock[STRIPES];
 private final Map<UUID,Set<Lease>> active=new ConcurrentHashMap<>();
 private final Set<UUID> frozen=ConcurrentHashMap.newKeySet();
 private final ThreadPoolExecutor closer=new ThreadPoolExecutor(4,4,0L,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(256),r->{var t=new Thread(r,"account-transfer-cancel");t.setDaemon(true);return t;},new ThreadPoolExecutor.DiscardPolicy());
 @jakarta.annotation.PreDestroy public void close(){closer.shutdownNow();}
 public AccountTransfers(org.example.file_sync_service.account.application.AccountAccess accounts){this.accounts=accounts;for(int i=0;i<STRIPES;i++){monitors[i]=new Object();transitions[i]=new ReentrantLock(true);}}
 private int stripe(UUID id){if(id==null)throw blocked();return Math.floorMod(id.hashCode(),STRIPES);}
 public Lease enter(UUID user){synchronized(monitors[stripe(user)]){if(frozen.contains(user))throw blocked();accounts.requireActive(user);var lease=new Lease(user);active.computeIfAbsent(user,k->new HashSet<>()).add(lease);return lease;}}
 public Freeze freeze(UUID id){var transition=transitions[stripe(id)];transition.lock();synchronized(monitors[stripe(id)]){frozen.add(id);}return new Freeze(id,transition);}
 public final class Freeze implements AutoCloseable {
  private final UUID user;private final ReentrantLock transition;
  private Freeze(UUID user,ReentrantLock transition){this.user=user;this.transition=transition;}
  public boolean cancelAndDrain(Duration time){
   List<Lease> copy;Object m=monitors[stripe(user)];synchronized(m){copy=new ArrayList<>(active.getOrDefault(user,Set.of()));}
   for(var lease:copy)lease.cancel();
   long end=System.nanoTime()+time.toNanos();synchronized(m){while(!active.getOrDefault(user,Set.of()).isEmpty()){long left=end-System.nanoTime();if(left<=0)return false;try{TimeUnit.NANOSECONDS.timedWait(m,left);}catch(InterruptedException e){Thread.currentThread().interrupt();return false;}}return true;}
  }
  public void close(){synchronized(monitors[stripe(user)]){frozen.remove(user);}transition.unlock();}
 }
 public final class Lease implements AutoCloseable {
  private final UUID owner;private volatile boolean cancelled;private InputStream resource;private boolean closed;
  private Lease(UUID owner){this.owner=owner;}
  public void check(){if(cancelled)throw blocked();}
  public InputStream wrap(InputStream input,boolean releaseOnClose){
   synchronized(this){if(cancelled){quietClose(input);throw blocked();}resource=input;}
   return new FilterInputStream(input){
    private void checkIo()throws IOException{if(cancelled)throw new IOException("Account transfer cancelled");}
    @Override public int read()throws IOException{checkIo();int n=super.read();checkIo();return n;}
    @Override public int read(byte[] b,int off,int len)throws IOException{checkIo();int n=super.read(b,off,len);checkIo();return n;}
    @Override public long skip(long n)throws IOException{checkIo();long result=super.skip(n);checkIo();return result;}
    @Override public void close()throws IOException{try{super.close();}finally{if(releaseOnClose)Lease.this.close();}}
   };
  }
  private void cancel(){InputStream input;synchronized(this){cancelled=true;input=resource;}if(input!=null)closer.execute(()->quietClose(input));}
  public void close(){Object m=monitors[stripe(owner)];synchronized(m){if(closed)return;closed=true;Set<Lease> set=active.get(owner);if(set!=null){set.remove(this);if(set.isEmpty())active.remove(owner);}m.notifyAll();}}
 }
 private static void quietClose(InputStream in){try{in.close();}catch(IOException|RuntimeException ignored){}}
 private static AppException blocked(){return new AppException("ACCOUNT_LOCKED","Account is locked or scheduled for deletion",ErrorType.FORBIDDEN);}
}

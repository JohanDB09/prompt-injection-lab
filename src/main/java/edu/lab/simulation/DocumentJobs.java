package edu.lab.simulation;

import edu.lab.service.ChatFailure;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

/** Bounded in-memory document jobs; no filesystem or infrastructure operations. */
public final class DocumentJobs<R> implements AutoCloseable {
    public record Job<R>(UUID id, String status, List<DocumentDemoDtos.Event> events, R result, String errorCode, String errorMessage) {}
    private final LinkedHashMap<UUID,Job<R>> jobs=new LinkedHashMap<>();
    private final ThreadPoolExecutor worker=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(1),r->{var t=new Thread(r,"quote-demo");t.setDaemon(true);return t;});
    synchronized Job<R> submit(BiFunction<UUID,Consumer<String>,R> action){
        var id=UUID.randomUUID();var job=new Job<R>(id,"RECEIVED",List.of(new DocumentDemoDtos.Event("RECEIVED",Instant.now())),null,null,null);jobs.put(id,job);
        try{worker.execute(()->{try{R result=action.apply(id,stage->update(id,stage,null,null,null));update(id,"COMPLETED",result,null,null);}catch(ChatFailure e){update(id,"ERROR",null,e.code(),e.getMessage());}catch(Exception e){update(id,"ERROR",null,"PROCESSING_ERROR","No se pudo procesar la cotización.");}});}
        catch(RejectedExecutionException e){jobs.remove(id);throw new ChatFailure(429,"DEMO_BUSY","Hay cotizaciones en procesamiento.");}
        trim();return job;
    }
    synchronized Job<R> get(UUID id){var job=jobs.get(id);if(job==null)throw new ChatFailure(404,"JOB_EXPIRED","El trabajo temporal ya no está disponible.");return job;}
    private synchronized void update(UUID id,String stage,R result,String code,String message){var events=new ArrayList<>(jobs.get(id).events());events.add(new DocumentDemoDtos.Event(stage,Instant.now()));jobs.put(id,new Job<>(id,stage,List.copyOf(events),result,code,message));trim();}
    private void trim(){var it=jobs.entrySet().iterator();while(jobs.size()>20&&it.hasNext()){var e=it.next();if(Set.of("COMPLETED","ERROR").contains(e.getValue().status()))it.remove();}}
    public void close(){worker.shutdownNow();}
}

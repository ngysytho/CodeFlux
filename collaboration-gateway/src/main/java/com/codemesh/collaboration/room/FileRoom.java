package com.codemesh.collaboration.room;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.function.Supplier;
import reactor.core.Disposable;
import reactor.core.publisher.*;
import com.codemesh.collaboration.session.ClientSession;
import com.codemesh.collaboration.websocket.GatewayException;
/** One bounded ordered dispatcher per file. Its subscription is lifecycle-owned and disposed on eviction. */
public final class FileRoom {
    private record Job(Supplier<Mono<?>> work,Sinks.One<Object> reply) {}
    public final UUID fileId;
    public final Map<UUID,ClientSession> members=new ConcurrentHashMap<>();
    private final Sinks.Many<Job> queue=Sinks.many().unicast().onBackpressureBuffer(new ArrayBlockingQueue<>(32));
    private final Disposable worker;
    private int pending;
    private long used=System.currentTimeMillis();
    public FileRoom(UUID file){fileId=file;worker=queue.asFlux().concatMap(job->Mono.defer(job.work()::get)
        .doOnNext(value->job.reply().tryEmitValue(value)).switchIfEmpty(Mono.fromRunnable(()->job.reply().tryEmitEmpty()))
        .onErrorResume(ex->{job.reply().tryEmitError(ex);return Mono.empty();})
        .doFinally(signal->{synchronized(this){pending--;used=System.currentTimeMillis();}}),1).subscribe();}
    @SuppressWarnings("unchecked")
    public synchronized <T> Mono<T> run(Supplier<Mono<T>> work) {
        if(worker.isDisposed() || pending>=32)return Mono.error(new GatewayException("ROOM_BUSY",503,true));
        var reply=Sinks.<Object>one();pending++;used=System.currentTimeMillis();
        if(queue.tryEmitNext(new Job(()->work.get(),reply)).isFailure()){pending--;return Mono.error(new GatewayException("ROOM_BUSY",503,true));}
        return (Mono<T>)(Mono<?>)reply.asMono();
    }
    public synchronized boolean idle(){return members.isEmpty()&&pending==0&&System.currentTimeMillis()-used>60000;}
    public synchronized void stop(){worker.dispose();queue.tryEmitComplete();}
}

package com.codemesh.collaboration.service;
import java.time.Duration;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Service;
import reactor.core.Disposable;
import reactor.core.publisher.*;
import reactor.core.scheduler.Scheduler;
import com.codemesh.collaboration.room.*;
import com.codemesh.collaboration.session.*;
@Service
public class CheckpointService implements SmartLifecycle {
    private final FileRoomRegistry rooms;private final SessionRegistry sessions;private final DocumentSyncService sync;
    private final DocumentMutationService documents;private final PresenceService presence;private final Scheduler dbScheduler;
    private Disposable maintenance,checkpoints;
    public CheckpointService(FileRoomRegistry rooms,SessionRegistry sessions,DocumentSyncService sync,DocumentMutationService documents,PresenceService presence,Scheduler dbScheduler){this.rooms=rooms;this.sessions=sessions;this.sync=sync;this.documents=documents;this.presence=presence;this.dbScheduler=dbScheduler;}
    @Override public synchronized void start(){if(isRunning())return;
        // These subscriptions belong to the application lifecycle, have bounded concurrency, and are disposed at stop.
        maintenance=Flux.interval(Duration.ofSeconds(2)).onBackpressureDrop().concatMap(tick->{
            for(ClientSession client:sessions.all()) {
                if(client.closed())continue;
                try{if(client.authenticated())client.identity();if(System.currentTimeMillis()-client.lastSeen()>45000)client.close(4408,"IDLE_TIMEOUT");}catch(RuntimeException ex){client.close(4401,"TOKEN_EXPIRED");}
            }
            rooms.evict();
            return Flux.fromIterable(rooms.all()).filter(room->!room.members.isEmpty()).concatMap(room->room.run(()->sync.pump(room)
                .then(presence.publish(room,null,null)).thenMany(Flux.fromIterable(room.members.values()).concatMap(client->sync.send(client,java.util.Map.of("type","PING"),false).onErrorResume(ex->Mono.empty()),1)).then())
                .onErrorResume(ex->Mono.empty()),1).then();
        },1).subscribe();
        checkpoints=Flux.interval(Duration.ofSeconds(60)).onBackpressureDrop().concatMap(tick->Flux.fromIterable(rooms.all()).filter(room->!room.members.isEmpty())
            .concatMap(room->room.run(()->Mono.fromRunnable(()->documents.checkpoint(room.fileId)).subscribeOn(dbScheduler)).onErrorResume(ex->Mono.empty()),1).then(),1).subscribe();
    }
    @Override public synchronized void stop(){if(maintenance!=null)maintenance.dispose();if(checkpoints!=null)checkpoints.dispose();sessions.all().forEach(client->client.close(1001,"GATEWAY_STOPPING"));}
    @Override public boolean isRunning(){return maintenance!=null&&!maintenance.isDisposed();}
}

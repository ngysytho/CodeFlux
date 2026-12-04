package com.codemesh.collaboration.service;
import java.util.*;
import org.springframework.stereotype.Service;
import reactor.core.publisher.*;
import reactor.core.scheduler.Scheduler;
import com.codemesh.collaboration.auth.*;
import com.codemesh.collaboration.config.GatewayProperties;
import com.codemesh.collaboration.crdt.*;
import com.codemesh.collaboration.room.*;
import com.codemesh.collaboration.session.ClientSession;
import com.codemesh.collaboration.websocket.*;
@Service
public class DocumentSyncService {
    private final DocumentMutationService documents;private final CrdtEncoding encoding;private final ProtocolCodec codec;
    private final FileAuthorizationService authorization;private final FileRoomRegistry rooms;private final Scheduler dbScheduler;private final GatewayProperties limits;
    public DocumentSyncService(DocumentMutationService documents,CrdtEncoding encoding,ProtocolCodec codec,FileAuthorizationService authorization,FileRoomRegistry rooms,Scheduler dbScheduler,GatewayProperties limits){this.documents=documents;this.encoding=encoding;this.codec=codec;this.authorization=authorization;this.rooms=rooms;this.dbScheduler=dbScheduler;this.limits=limits;}
    public Mono<Void> send(ClientSession client,Object value,boolean durable){return client.send(codec.write(value),durable);}
    public Mono<Void> baseline(ClientSession client,UUID file,boolean joining,String requestId) {
        return Mono.fromCallable(()->documents.view(client.identity(),file)).subscribeOn(dbScheduler).flatMap(view->{
            if(client.closed())return Mono.empty();
            long revision=Long.parseLong(view.revision());
            if(joining)rooms.join(rooms.room(file),client,view.permission().role(),view.permission().archived(),revision);
            List<Atom> atoms=view.document().canonicalAtoms();int count=Math.max(1,(atoms.size()+99)/100);UUID sync=UUID.randomUUID();
            Mono<Void> begin=joining?send(client,Map.of("type","SUBSCRIBED","fileId",file,"requestId",requestId,"role",view.permission().role(),"readOnly",!view.permission().editor()),true):Mono.empty();
            return begin.then(send(client,Map.of("type","SYNC_BEGIN","fileId",file,"revision",view.revision(),"syncId",sync,"chunks",count),true))
                .thenMany(Flux.range(0,count).concatMap(index->send(client,Map.of("type","SYNC_STATE","fileId",file,"revision",view.revision(),"syncId",sync,"chunkIndex",index,
                    "atoms",atoms.subList(index*100,Math.min(atoms.size(),(index+1)*100))),true),1)).then()
                .then(send(client,Map.of("type","SYNC_END","fileId",file,"revision",view.revision(),"syncId",sync),true))
                .doOnSuccess(ignored->client.cursor(file,revision));
        });
    }
    public Mono<Void> refresh(ClientSession client,UUID file){return Mono.fromCallable(()->authorization.read(client.identity(),file)).subscribeOn(dbScheduler).flatMap(permission->{
        var old=client.subscription(file);if(old==null||client.closed())return Mono.empty();
        client.role(file,permission.role(),permission.archived());
        return (!old.role().equals(permission.role())||old.archived()!=permission.archived())?send(client,Map.of("type","ROLE_CHANGED","fileId",file,"role",permission.role(),"readOnly",!permission.editor()),true):Mono.empty();
    }).onErrorResume(ex->{client.close(4403,"AUTHORIZATION_REVOKED");rooms.cleanup(client);return Mono.empty();});}
    public Mono<Void> pump(FileRoom room){return Flux.fromIterable(List.copyOf(room.members.values())).concatMap(client->refresh(client,room.fileId).then(Mono.defer(()->drain(client,room.fileId))).onErrorResume(ex->{client.close(4408,"RESYNC_REQUIRED");rooms.cleanup(client);return Mono.empty();}),1).then();}
    private Mono<Void> drain(ClientSession client,UUID file){
        var subscription=client.subscription(file);if(client.closed()||subscription==null)return Mono.empty();
        return Mono.fromCallable(()->documents.replay(client.identity(),file,subscription.revision())).subscribeOn(dbScheduler).flatMap(page->
            Flux.fromIterable(page.updates()).concatMap(row->{
                if(client.closed()||client.subscription(file)==null)return Mono.empty();
                if(client.subscription(file).revision()>=row.revision())return Mono.empty();
                if(client.subscription(file).revision()+1!=row.revision())return baseline(client,file,false,"");
                var batch=encoding.batch(row.payload());String frame=codec.write(Map.of("type","COMMITTED_UPDATE","fileId",file,"revision",Long.toString(row.revision()),
                    "operationId",row.operationId(),"actor",row.actor(),"origin",row.origin(),"protocolVersion",1,"ops",codec.operations(batch.ops())));
                if(codec.bytes(frame)>limits.maxFrameBytes())return baseline(client,file,false,"");
                return client.send(frame,true).doOnSuccess(ignored->client.cursor(file,row.revision()));
            },1).then(Mono.defer(()->{
                var current=client.subscription(file);
                return current!=null && current.revision()<Long.parseLong(page.head())?send(client,Map.of("type","SYNC_MORE","fileId",file,"lastRevision",Long.toString(current.revision())),true):Mono.empty();
            })));
    }
}

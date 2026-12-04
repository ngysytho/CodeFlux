package com.codemesh.collaboration.websocket;
import java.util.*;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.socket.*;
import reactor.core.publisher.*;
import reactor.core.scheduler.*;
import com.codemesh.collaboration.auth.*;
import com.codemesh.collaboration.config.GatewayProperties;
import com.codemesh.collaboration.session.*;
import com.codemesh.collaboration.room.*;
import com.codemesh.collaboration.service.*;
import io.micrometer.core.instrument.MeterRegistry;
@Component
public class CollaborationWebSocketHandler implements WebSocketHandler {
    private final SessionRegistry sessions;private final FileRoomRegistry rooms;private final JwtVerifier jwt;private final ProtocolCodec codec;
    private final DocumentMutationService documents;private final DocumentSyncService sync;private final PresenceService presence;
    private final GatewayProperties limits;private final Scheduler dbScheduler;private final MeterRegistry metrics;
    public CollaborationWebSocketHandler(SessionRegistry sessions,FileRoomRegistry rooms,JwtVerifier jwt,ProtocolCodec codec,DocumentMutationService documents,
            DocumentSyncService sync,PresenceService presence,GatewayProperties limits,Scheduler dbScheduler,MeterRegistry metrics){this.sessions=sessions;this.rooms=rooms;this.jwt=jwt;this.codec=codec;this.documents=documents;this.sync=sync;this.presence=presence;this.limits=limits;this.dbScheduler=dbScheduler;this.metrics=metrics;}
    @Override public Mono<Void> handle(WebSocketSession socket) {
        ClientSession client;try{client=sessions.open();}catch(RuntimeException ex){return socket.close(new CloseStatus(4429,"CAPACITY"));}
        var deadline=Schedulers.parallel().schedule(()->{if(!client.authenticated())client.close(4401,"AUTH_TIMEOUT");},5,TimeUnit.SECONDS);
        Mono<Void> receive=socket.receive().map(message->{if(message.getType()!=WebSocketMessage.Type.TEXT)throw GatewayException.invalid();return message.getPayloadAsText();})
            .onBackpressureBuffer(8,ignored->client.close(4429,"INBOUND_OVERFLOW"),reactor.core.publisher.BufferOverflowStrategy.ERROR)
            .concatMap(text->action(client,text).onErrorResume(error->error(client,text,error)),1).then()
            .doFinally(signal->client.close(1000,"DISCONNECTED"));
        Mono<Void> send=socket.send(client.outbound().map(socket::textMessage));
        return Mono.firstWithSignal(Mono.when(receive,send),client.closing().flatMap(socket::close))
            .doFinally(signal->{deadline.dispose();client.close(1000,"DISCONNECTED");rooms.cleanup(client);sessions.remove(client);});
    }
    private Mono<Void> action(ClientSession client,String text) {
        return Mono.defer(()->{
            client.incoming();if(codec.bytes(text)>limits.maxFrameBytes())throw GatewayException.limit();
            var frame=codec.read(text);String type=frame.path("type").asText();
            if(!client.authenticated()) {
                codec.keys(frame,"type","token");if(!type.equals("AUTH"))throw new GatewayException("UNAUTHORIZED",401);
                return Mono.fromCallable(()->jwt.verify(frame.path("token").asText())).subscribeOn(dbScheduler)
                    .flatMap(identity->{client.authenticate(identity);return sync.send(client,Map.of("type","AUTH_OK","sessionId",client.id),true);});
            }
            Identity identity=client.identity();sessions.rate(identity.userId());
            if(type.equals("PONG")){codec.keys(frame,"type");return Mono.empty();}
            UUID file=codec.id(frame,"fileId");FileRoom room=rooms.room(file);
            if(type.equals("SUBSCRIBE")) {
                codec.keys(frame,"type","requestId","fileId");String request=frame.path("requestId").asText("");if(request.length()>100)throw GatewayException.invalid();
                return room.run(()->sync.baseline(client,file,true,request).then(presence.publish(room,null,null)));
            }
            if(client.subscription(file)==null)throw new GatewayException("NOT_SUBSCRIBED",403);
            return room.run(()->{
                return switch(type) {
                    case "UNSUBSCRIBE" -> {codec.keys(frame,"type","fileId");rooms.leave(client,file);yield presence.publish(room,null,null);}
                    case "SYNC_REQUEST" -> {
                        codec.keys(frame,"type","fileId","lastRevision","baseline");
                        if(frame.path("baseline").asBoolean(false))yield sync.baseline(client,file,false,"");
                        long cursor=codec.revision(frame,"lastRevision");client.cursor(file,cursor);yield sync.pump(room);
                    }
                    case "AWARENESS" -> {
                        codec.keys(frame,"type","fileId","cursor");var cursor=frame.path("cursor");codec.keys(cursor,"line","column");
                        if(!cursor.path("line").isIntegralNumber()||!cursor.path("column").isIntegralNumber()||cursor.path("line").asLong()<1||cursor.path("line").asLong()>1000000||cursor.path("column").asLong()<1||cursor.path("column").asLong()>1000000)throw GatewayException.invalid();
                        yield client.awareness()?sync.refresh(client,file).then(presence.publish(room,cursor,client.id)):Mono.empty();
                    }
                    case "DOCUMENT_UPDATE" -> {
                        codec.keys(frame,"type","protocolVersion","fileId","operationId","ops");UUID operation=codec.id(frame,"operationId");var batch=codec.batch(frame);long start=System.nanoTime();
                        yield Mono.fromCallable(()->documents.commit(identity,file,operation,batch)).subscribeOn(dbScheduler).flatMap(committed->{
                            metrics.timer("collaboration.commit").record(System.nanoTime()-start,TimeUnit.NANOSECONDS);
                            return sync.send(client,Map.of("type","ACK","fileId",file,"operationId",operation,"revision",committed.revision(),"duplicate",committed.duplicate()),true)
                                .onErrorResume(ex->Mono.empty()).then(sync.pump(room));
                        });
                    }
                    default -> Mono.error(GatewayException.invalid());
                };
            });
        });
    }
    private Mono<Void> error(ClientSession client,String text,Throwable error) {
        GatewayException failure=error instanceof GatewayException known?known:new GatewayException("TEMPORARY_FAILURE",503,true);
        String request="",operation="",file="";
        try{var node=codec.read(text);request=node.path("requestId").asText("");operation=node.path("operationId").asText("");file=node.path("fileId").asText("");}catch(RuntimeException ignored){}
        Mono<Void> response=sync.send(client,Map.of("type","ERROR","code",failure.code,"retryable",failure.retryable,
            "requestId",request,"operationId",operation,"fileId",file),true).onErrorResume(ex->Mono.empty());
        if(failure.status==401||failure.status==429)return response.doFinally(signal->client.close(failure.status==401?4401:4429,failure.code));
        if(failure.code.equals("NOT_FOUND")){rooms.cleanup(client);return response.doFinally(signal->client.close(4403,"AUTHORIZATION_REVOKED"));}
        return response;
    }
}

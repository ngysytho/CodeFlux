package com.codemesh.collaboration.config;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import org.springframework.http.server.reactive.ReactorHttpHandlerAdapter;
import org.springframework.web.reactive.function.server.*;
import org.springframework.web.server.adapter.WebHttpHandlerBuilder;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;
import reactor.netty.DisposableServer;
import reactor.netty.http.server.HttpServer;
import com.codemesh.collaboration.auth.Identity;
import com.codemesh.collaboration.room.FileRoomRegistry;
import com.codemesh.collaboration.service.*;
import com.codemesh.collaboration.websocket.*;
import com.fasterxml.jackson.databind.JsonNode;
@Component
public class PrivateGatewayServer implements SmartLifecycle {
    private final GatewayProperties properties;private final ProtocolCodec codec;private final DocumentMutationService documents;
    private final DocumentSyncService sync;private final FileRoomRegistry rooms;private final Scheduler dbScheduler;
    private final javax.sql.DataSource dataSource;private final com.codemesh.collaboration.session.SessionRegistry sessions;private final io.micrometer.core.instrument.MeterRegistry metrics;
    private DisposableServer server;
    public PrivateGatewayServer(GatewayProperties properties,ProtocolCodec codec,DocumentMutationService documents,DocumentSyncService sync,FileRoomRegistry rooms,Scheduler dbScheduler,javax.sql.DataSource dataSource,com.codemesh.collaboration.session.SessionRegistry sessions,io.micrometer.core.instrument.MeterRegistry metrics){this.properties=properties;this.codec=codec;this.documents=documents;this.sync=sync;this.rooms=rooms;this.dbScheduler=dbScheduler;this.dataSource=dataSource;this.sessions=sessions;this.metrics=metrics;}
    private Identity identity(JsonNode body){Identity identity=new Identity(codec.id(body,"actorUserId"),Instant.ofEpochSecond(body.path("expiresAt").asLong()));identity.requireCurrent();return identity;}
    @Override public synchronized void start(){
        if(server!=null || properties.serviceToken()==null || properties.serviceToken().length()<32)return;
        RouterFunction<ServerResponse> routes=RouterFunctions.route().GET("/internal/metrics",request->{
            Map<String,Object> values=new HashMap<>();var memory=java.lang.management.ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
            values.put("heapUsedBytes",memory.getUsed());values.put("heapMaxBytes",memory.getMax());values.put("sessions",sessions.all().size());values.put("rooms",rooms.all().size());
            var os=java.lang.management.ManagementFactory.getOperatingSystemMXBean();if(os instanceof com.sun.management.OperatingSystemMXBean operating)values.put("processCpuTimeNs",operating.getProcessCpuTime());
            values.put("gcCount",java.lang.management.ManagementFactory.getGarbageCollectorMXBeans().stream().mapToLong(java.lang.management.GarbageCollectorMXBean::getCollectionCount).filter(n->n>=0).sum());
            values.put("gcTimeMs",java.lang.management.ManagementFactory.getGarbageCollectorMXBeans().stream().mapToLong(java.lang.management.GarbageCollectorMXBean::getCollectionTime).filter(n->n>=0).sum());
            if(dataSource instanceof com.zaxxer.hikari.HikariDataSource hikari && hikari.getHikariPoolMXBean()!=null){var pool=hikari.getHikariPoolMXBean();values.put("poolActive",pool.getActiveConnections());values.put("poolIdle",pool.getIdleConnections());values.put("poolWaiting",pool.getThreadsAwaitingConnection());}
            List<Map<String,Object>> samples=new ArrayList<>();for(var meter:metrics.getMeters())if(meter.getId().getName().startsWith("collaboration."))for(var measurement:meter.measure())samples.add(Map.of("name",meter.getId().getName(),"statistic",measurement.getStatistic().toString(),"value",measurement.getValue()));values.put("metrics",samples);
            return ServerResponse.ok().bodyValue(values);
        }).POST("/internal/snapshots",request->request.bodyToMono(JsonNode.class).flatMap(body->{
            codec.keys(body,"actorUserId","expiresAt","fileId","label");Identity actor=identity(body);UUID file=codec.id(body,"fileId");
            return rooms.room(file).run(()->Mono.fromCallable(()->documents.snapshot(actor,file,body.path("label").asText())).subscribeOn(dbScheduler))
                .flatMap(result->ServerResponse.status(201).bodyValue(result));
        }).switchIfEmpty(ServerResponse.badRequest().build())).POST("/internal/restores",request->request.bodyToMono(JsonNode.class).flatMap(body->{
            codec.keys(body,"actorUserId","expiresAt","fileId","snapshotId","expectedRevision","operationId");
            Identity actor=identity(body);UUID file=codec.id(body,"fileId");UUID snapshot=codec.id(body,"snapshotId"),operation=codec.id(body,"operationId");long expected=codec.revision(body,"expectedRevision");var room=rooms.room(file);
            return room.run(()->Mono.fromCallable(()->documents.restore(actor,file,snapshot,expected,operation)).subscribeOn(dbScheduler)
                .flatMap(result->sync.pump(room).onErrorResume(ex->Mono.empty()).thenReturn(result)))
                .flatMap(result->ServerResponse.ok().bodyValue(result));
        }).switchIfEmpty(ServerResponse.badRequest().build())).filter((request,next)->{
            String supplied=request.headers().firstHeader("Authorization");
            byte[] expected=("Bearer "+properties.serviceToken()).getBytes(StandardCharsets.UTF_8);
            if(supplied==null || supplied.length()>4096 || !MessageDigest.isEqual(expected,supplied.getBytes(StandardCharsets.UTF_8)))return ServerResponse.status(401).build();
            return next.handle(request).onErrorResume(ex->{GatewayException error=ex instanceof GatewayException known?known:new GatewayException("TEMPORARY_FAILURE",503,true);
                return ServerResponse.status(error.status).bodyValue(Map.of("code",error.code,"message",error.code,"retryable",error.retryable));});
        }).build();
        var strategies=HandlerStrategies.builder().codecs(codecs->codecs.defaultCodecs().maxInMemorySize(8192)).build();
        var handler=WebHttpHandlerBuilder.webHandler(RouterFunctions.toWebHandler(routes,strategies)).build();
        server=HttpServer.create().host(properties.privateHost()).port(properties.privatePort()).handle(new ReactorHttpHandlerAdapter(handler)).bindNow();
    }
    @Override public synchronized void stop(){if(server!=null){server.disposeNow();server=null;}}
    @Override public boolean isRunning(){return server!=null&&!server.isDisposed();}
}

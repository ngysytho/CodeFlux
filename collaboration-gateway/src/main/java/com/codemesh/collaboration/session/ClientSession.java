package com.codemesh.collaboration.session;
import java.util.*;
import java.time.Duration;
import java.util.concurrent.ArrayBlockingQueue;
import org.springframework.web.reactive.socket.CloseStatus;
import reactor.core.publisher.*;
import com.codemesh.collaboration.auth.Identity;
import com.codemesh.collaboration.websocket.GatewayException;
/** Exactly one outbound publisher is attached to WebSocketSession.send. All producers share its budgets. */
public final class ClientSession {
    private record Packet(String text,int bytes,Sinks.One<Void> consumed) {}
    public record Subscription(String role,boolean archived,long revision) {}
    public final UUID id=UUID.randomUUID();
    private volatile Identity identity;
    private final Map<UUID,Subscription> subscriptions=new java.util.concurrent.ConcurrentHashMap<>();
    private final Sinks.Many<Packet> outbound=Sinks.many().unicast().onBackpressureBuffer(new ArrayBlockingQueue<>(256));
    private final Sinks.One<CloseStatus> closing=Sinks.one();
    private final int byteLimit;
    private int queuedBytes;
    private boolean closed;
    private long window=System.currentTimeMillis()/1000,lastSeen=System.currentTimeMillis();
    private int events,awareness;
    public ClientSession(int byteLimit){this.byteLimit=byteLimit;}
    public Identity identity(){Identity value=identity;if(value==null)throw new GatewayException("UNAUTHORIZED",401);value.requireCurrent();return value;}
    public boolean authenticated(){return identity!=null;}
    public synchronized void authenticate(Identity value){if(closed || identity!=null)throw new GatewayException("UNAUTHORIZED",401);identity=value;}
    public synchronized boolean closed(){return closed;}
    public synchronized void attach(UUID file,Subscription subscription,int max){if(closed)throw new GatewayException("SESSION_CLOSED",409);if(!subscriptions.containsKey(file)&&subscriptions.size()>=max)throw GatewayException.limit();subscriptions.put(file,subscription);}
    public synchronized void detach(UUID file){subscriptions.remove(file);}
    public Set<UUID> files(){return Set.copyOf(subscriptions.keySet());}
    public Subscription subscription(UUID file){return subscriptions.get(file);}
    public void cursor(UUID file,long revision){subscriptions.computeIfPresent(file,(key,old)->new Subscription(old.role(),old.archived(),revision));}
    public void role(UUID file,String role,boolean archived){subscriptions.computeIfPresent(file,(key,old)->new Subscription(role,archived,old.revision()));}
    public synchronized void incoming(){long now=System.currentTimeMillis();lastSeen=now;long second=now/1000;if(second!=window){window=second;events=0;awareness=0;}if(++events>100)throw new GatewayException("RATE_LIMITED",429);}
    public synchronized boolean awareness(){return ++awareness<=5;}
    public synchronized long lastSeen(){return lastSeen;}
    public synchronized Mono<Void> send(String text,boolean durable) {
        if(closed)return Mono.error(new GatewayException("SESSION_CLOSED",409));
        int bytes=text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
        if(bytes>byteLimit || queuedBytes+bytes>byteLimit){if(!durable)return Mono.empty();close(4408,"SLOW_CONSUMER");return Mono.error(GatewayException.limit());}
        var consumed=Sinks.<Void>one();Packet packet=new Packet(text,bytes,consumed);queuedBytes+=bytes;
        if(outbound.tryEmitNext(packet).isFailure()){
            queuedBytes-=bytes;if(!durable)return Mono.empty();close(4408,"SLOW_CONSUMER");return Mono.error(GatewayException.limit());
        }
        return consumed.asMono().timeout(Duration.ofSeconds(5)).doOnError(ex->close(4408,"SLOW_CONSUMER"));
    }
    public Flux<String> outbound(){return outbound.asFlux().doOnNext(packet->{synchronized(this){queuedBytes-=packet.bytes();}packet.consumed().tryEmitEmpty();}).map(Packet::text);}
    public synchronized void close(int code,String reason){if(closed)return;closed=true;closing.tryEmitValue(new CloseStatus(code,reason));outbound.tryEmitComplete();}
    public Mono<CloseStatus> closing(){return closing.asMono();}
}

package com.codemesh.collaboration.config;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import jakarta.annotation.PreDestroy;
import org.springframework.boot.web.embedded.netty.NettyReactiveWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.stereotype.Component;
import io.micrometer.core.instrument.*;
import io.netty.channel.EventLoop;
@Component
public class NettyMetrics implements WebServerFactoryCustomizer<NettyReactiveWebServerFactory> {
    private final Map<EventLoop,io.netty.util.concurrent.ScheduledFuture<?>> probes=new ConcurrentHashMap<>();
    private final io.micrometer.core.instrument.Timer lag;
    public NettyMetrics(MeterRegistry metrics){lag=io.micrometer.core.instrument.Timer.builder("collaboration.eventloop.lag").publishPercentiles(.5,.95,.99).register(metrics);}
    @Override public void customize(NettyReactiveWebServerFactory factory){factory.addServerCustomizers(server->server.doOnConnection(connection->{
        EventLoop loop=connection.channel().eventLoop();probes.computeIfAbsent(loop,key->{
            var expected=new AtomicLong(System.nanoTime()+TimeUnit.SECONDS.toNanos(1));
            return key.scheduleAtFixedRate(()->{long now=System.nanoTime();lag.record(Math.max(0,now-expected.getAndAdd(TimeUnit.SECONDS.toNanos(1))),TimeUnit.NANOSECONDS);},1,1,TimeUnit.SECONDS);
        });
    }));}
    @PreDestroy void stop(){probes.values().forEach(probe->probe.cancel(false));probes.clear();}
}

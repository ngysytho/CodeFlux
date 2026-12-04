package com.codemesh.collaboration.config;
import org.springframework.context.annotation.*;
import reactor.core.scheduler.*;
@Configuration
public class DbSchedulerConfig {
    @Bean(destroyMethod="dispose") Scheduler dbScheduler(GatewayProperties p) {
        return Schedulers.newBoundedElastic(p.dbThreads(),p.dbQueue(),"gateway-db",60);
    }
}

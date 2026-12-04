package com.codemesh.collaboration.service;
import java.util.UUID;
import org.springframework.boot.*;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;
import com.codemesh.collaboration.persistence.DocumentRepository;
import com.codemesh.collaboration.config.GatewayProperties;
@Component
public class DocumentBackfill implements ApplicationRunner {
    private final GatewayProperties properties;private final DocumentRepository repository;private final DocumentMutationService documents;private final Scheduler dbScheduler;
    public DocumentBackfill(GatewayProperties properties,DocumentRepository repository,DocumentMutationService documents,Scheduler dbScheduler){this.properties=properties;this.repository=repository;this.documents=documents;this.dbScheduler=dbScheduler;}
    @Override public void run(ApplicationArguments args){if(!properties.backfill())return;
        // ApplicationRunner waits off the Netty event loop; the actual blocking work uses the dedicated bounded scheduler.
        Mono.fromRunnable(()->{UUID cursor=new UUID(0,0);for(;;){var page=repository.missingAfter(cursor);if(page.isEmpty())break;for(UUID file:page){documents.initialize(file);cursor=file;}}})
            .subscribeOn(dbScheduler).block();
    }
}

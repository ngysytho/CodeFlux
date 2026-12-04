package com.codemesh.collaboration.config;
import org.springframework.context.annotation.*;
import com.codemesh.collaboration.crdt.*;
@Configuration
public class CrdtConfig {
    @Bean CrdtEngine crdtEngine(GatewayProperties p){return new CrdtEngine(p.maxAtoms(),p.maxTombstones(),p.maxTextBytes());}
    @Bean CrdtEncoding crdtEncoding(CrdtEngine engine,GatewayProperties p){return new CrdtEncoding(engine,p.maxStateBytes());}
}

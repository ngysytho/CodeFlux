package com.codemesh.collaboration;
import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import com.codemesh.collaboration.config.GatewayProperties;
@SpringBootApplication(exclude=org.springframework.boot.autoconfigure.security.reactive.ReactiveUserDetailsServiceAutoConfiguration.class) @EnableConfigurationProperties(GatewayProperties.class)
public class CollaborationGatewayApplication {
    public static void main(String[] args) { SpringApplication.run(CollaborationGatewayApplication.class,args); }
}

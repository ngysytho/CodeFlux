package com.codemesh.collaboration.config;
import java.util.Map;
import org.springframework.context.annotation.*;
import org.springframework.web.reactive.HandlerMapping;
import org.springframework.web.reactive.handler.SimpleUrlHandlerMapping;
import org.springframework.web.reactive.socket.server.support.*;
import org.springframework.web.reactive.socket.server.upgrade.ReactorNettyRequestUpgradeStrategy;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.web.server.*;
import org.springframework.http.HttpStatus;
import reactor.core.publisher.Mono;
import reactor.netty.http.server.WebsocketServerSpec;
import com.codemesh.collaboration.websocket.CollaborationWebSocketHandler;
@Configuration
public class WebSocketConfig {
    @Bean HandlerMapping webSocketMapping(CollaborationWebSocketHandler handler){return new SimpleUrlHandlerMapping(Map.of("/ws/collaboration",handler),-1);}
    @Bean WebSocketHandlerAdapter webSocketAdapter(GatewayProperties p){return new WebSocketHandlerAdapter(new HandshakeWebSocketService(new ReactorNettyRequestUpgradeStrategy(()->WebsocketServerSpec.builder().maxFramePayloadLength(p.maxFrameBytes()))));}
    @Bean SecurityWebFilterChain security(ServerHttpSecurity http){return http.csrf(c->c.disable()).httpBasic(c->c.disable()).formLogin(c->c.disable())
        .authorizeExchange(a->a.pathMatchers("/ws/collaboration","/health","/actuator/health").permitAll().anyExchange().denyAll()).build();}
    @Bean WebFilter originCheck(GatewayProperties p){return (exchange,chain)->{
        if(exchange.getRequest().getPath().value().equals("/ws/collaboration")) {
            String origin=exchange.getRequest().getHeaders().getOrigin();
            if(origin==null || !p.allowedOrigins().contains(origin) || exchange.getRequest().getURI().getRawQuery()!=null ||
                (p.production()&&!"https".equals(exchange.getRequest().getURI().getScheme()))) {
                exchange.getResponse().setStatusCode(HttpStatus.FORBIDDEN);return exchange.getResponse().setComplete();
            }
        }
        return chain.filter(exchange);
    };}
}

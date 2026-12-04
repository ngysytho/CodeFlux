package com.codemesh.collaboration.auth;
import java.time.Instant;
import java.util.UUID;
import com.codemesh.collaboration.websocket.GatewayException;
public record Identity(UUID userId,Instant expiresAt) {
    public void requireCurrent() {if(userId==null || expiresAt==null || !expiresAt.isAfter(Instant.now()))throw new GatewayException("UNAUTHORIZED",401);}
}

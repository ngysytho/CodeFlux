package com.codemesh.collaboration.config;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.core.io.Resource;
@ConfigurationProperties("gateway")
public record GatewayProperties(Resource publicKey,String issuer,String audience,List<String> allowedOrigins,
        String serviceToken,String privateHost,int privatePort,boolean production,int maxSessions,int maxUnauthenticated,int maxRooms,int maxSubscriptions,
        int maxEditors,int maxFrameBytes,int maxOutboundBytes,int maxAtoms,int maxTombstones,int maxTextBytes,
        int maxStateBytes,int maxOps,int maxRestoreOps,int maxLogBatches,int dbThreads,int dbQueue,boolean backfill) {
    public GatewayProperties {
        if (maxSessions<1 || maxUnauthenticated<1 || maxRooms<1 || maxSubscriptions<1 || maxEditors<1 ||
            maxFrameBytes<1024 || maxOutboundBytes<maxFrameBytes || maxAtoms<1 || maxTombstones<1 || maxTextBytes<1 ||
            maxStateBytes<maxFrameBytes || maxOps<1 || maxRestoreOps<1 || maxLogBatches<1 || dbThreads<1 || dbQueue<1)
            throw new IllegalArgumentException("Invalid gateway limits");
        allowedOrigins=List.copyOf(allowedOrigins);
        if (allowedOrigins.isEmpty() || allowedOrigins.contains("*") ||
                (production && allowedOrigins.stream().anyMatch(origin -> !origin.startsWith("https://"))))
            throw new IllegalArgumentException("Explicit HTTPS origins required in production");
        if (production && (serviceToken==null || serviceToken.length()<32))
            throw new IllegalArgumentException("Separate >=32-character private service token required");
    }
}

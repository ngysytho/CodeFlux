package com.codemesh.collaboration.session;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import com.codemesh.collaboration.config.GatewayProperties;
import com.codemesh.collaboration.websocket.GatewayException;
@Component
public class SessionRegistry {
    private record Rate(long second,int count) {}
    private final Map<UUID,ClientSession> sessions=new ConcurrentHashMap<>();
    private final Map<UUID,Rate> rates=new HashMap<>();
    private final GatewayProperties limits;
    public SessionRegistry(GatewayProperties limits){this.limits=limits;}
    public synchronized ClientSession open(){if(sessions.size()>=limits.maxSessions() || sessions.values().stream().filter(s->!s.authenticated()).count()>=limits.maxUnauthenticated())throw GatewayException.limit();var client=new ClientSession(limits.maxOutboundBytes());sessions.put(client.id,client);return client;}
    public void remove(ClientSession client){sessions.remove(client.id,client);}
    public Collection<ClientSession> all(){return List.copyOf(sessions.values());}
    public synchronized void rate(UUID user){long second=System.currentTimeMillis()/1000;rates.entrySet().removeIf(e->e.getValue().second()!=second);Rate old=rates.get(user);if((old==null&&rates.size()>=10000)||(old!=null&&old.count()>=100))throw new GatewayException("RATE_LIMITED",429);rates.put(user,new Rate(second,old==null?1:old.count()+1));}
}

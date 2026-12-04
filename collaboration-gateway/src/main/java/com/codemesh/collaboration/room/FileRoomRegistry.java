package com.codemesh.collaboration.room;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import com.codemesh.collaboration.config.GatewayProperties;
import com.codemesh.collaboration.session.ClientSession;
import com.codemesh.collaboration.websocket.GatewayException;
@Component
public class FileRoomRegistry implements AutoCloseable {
    private final Map<UUID,FileRoom> rooms=new ConcurrentHashMap<>();
    private final GatewayProperties limits;
    public FileRoomRegistry(GatewayProperties limits){this.limits=limits;}
    public synchronized FileRoom room(UUID file){FileRoom found=rooms.get(file);if(found!=null)return found;if(rooms.size()>=limits.maxRooms())throw GatewayException.limit();FileRoom created=new FileRoom(file);rooms.put(file,created);return created;}
    public void join(FileRoom room,ClientSession client,String role,boolean archived,long revision) {
        synchronized(client){synchronized(room){
            if(client.closed())throw new GatewayException("SESSION_CLOSED",409);
            long editors=room.members.values().stream().map(c->c.subscription(room.fileId)).filter(Objects::nonNull).filter(s->!s.archived()&&!s.role().equals("VIEWER")).count();
            if(!room.members.containsKey(client.id)&&!archived&&!role.equals("VIEWER")&&editors>=limits.maxEditors())throw new GatewayException("EDITOR_LIMIT",429);
            client.attach(room.fileId,new ClientSession.Subscription(role,archived,revision),limits.maxSubscriptions());room.members.put(client.id,client);
        }}
    }
    public void leave(ClientSession client,UUID file){synchronized(client){FileRoom room=rooms.get(file);if(room!=null)room.members.remove(client.id);client.detach(file);}}
    public void cleanup(ClientSession client){for(UUID file:client.files())leave(client,file);}
    public Collection<FileRoom> all(){return List.copyOf(rooms.values());}
    public synchronized void evict(){rooms.entrySet().removeIf(entry->{if(entry.getValue().idle()){entry.getValue().stop();return true;}return false;});}
    @Override public void close(){rooms.values().forEach(FileRoom::stop);rooms.clear();}
}

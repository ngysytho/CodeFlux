package com.codemesh.collaboration.room;
import java.util.*;
import org.springframework.stereotype.Service;
import reactor.core.publisher.*;
import com.codemesh.collaboration.service.DocumentSyncService;
@Service
public class PresenceService {
    private final DocumentSyncService sync;
    public PresenceService(DocumentSyncService sync){this.sync=sync;}
    public Mono<Void> publish(FileRoom room,Object cursor,UUID from) {
        return Flux.fromIterable(List.copyOf(room.members.values())).concatMap(client->sync.refresh(client,room.fileId).then(Mono.defer(()->{
            if(client.closed()||client.subscription(room.fileId)==null)return Mono.empty();
            if(cursor!=null)return sync.send(client,Map.of("type","AWARENESS","fileId",room.fileId,"sessionId",from,"cursor",cursor),false);
            List<Map<String,Object>> members=room.members.values().stream().filter(member->!member.closed()&&member.subscription(room.fileId)!=null)
                .map(member->Map.<String,Object>of("sessionId",member.id,"userId",member.identity().userId(),"role",member.subscription(room.fileId).role())).toList();
            return sync.send(client,Map.of("type","PRESENCE","fileId",room.fileId,"members",members),false);
        })).onErrorResume(ex->Mono.empty()),1).then();
    }
}

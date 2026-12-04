package com.codemesh.collaboration.session;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import reactor.test.StepVerifier;
import com.codemesh.collaboration.auth.Identity;
import com.codemesh.collaboration.room.*;
import com.codemesh.collaboration.config.GatewayProperties;
import com.codemesh.collaboration.websocket.GatewayException;
class SessionTest {
    @Test void closedSessionCannotRejoinAndOtherTabSurvives(){
        GatewayProperties p=mock(GatewayProperties.class);when(p.maxRooms()).thenReturn(10);when(p.maxSubscriptions()).thenReturn(3);when(p.maxEditors()).thenReturn(20);
        try(var rooms=new FileRoomRegistry(p)){
            UUID user=UUID.randomUUID(),file=UUID.randomUUID();var first=new ClientSession(1024);var second=new ClientSession(1024);
            first.authenticate(new Identity(user,Instant.now().plusSeconds(100)));second.authenticate(new Identity(user,Instant.now().plusSeconds(100)));
            var room=rooms.room(file);rooms.join(room,first,"EDITOR",false,0);rooms.join(room,second,"EDITOR",false,0);
            first.close(1000,"close");rooms.cleanup(first);assertEquals(1,room.members.size());assertTrue(room.members.containsKey(second.id));
            assertThrows(GatewayException.class,()->rooms.join(room,first,"EDITOR",false,0));assertFalse(first.id.equals(second.id));
        }
    }
    @Test void byteAndMessageBudgetsCloseSlowConsumers(){
        var session=new ClientSession(100);StepVerifier.create(session.send("x".repeat(101),true)).expectError(GatewayException.class).verify();assertTrue(session.closed());
        var second=new ClientSession(100000);for(int i=0;i<256;i++)second.send("x",true);StepVerifier.create(second.send("x",true)).expectError(GatewayException.class).verify();assertTrue(second.closed());
    }
}

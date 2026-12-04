package com.codemesh.collaboration.persistence;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
class WebSocketIntegrationTest extends PostgresGatewayTest {
    String token(UUID user,boolean expired){
        var rsa=new RSAKey.Builder((java.security.interfaces.RSAPublicKey)KEYS.getPublic()).privateKey((java.security.interfaces.RSAPrivateKey)KEYS.getPrivate()).build();
        var encoder=new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(rsa)));Instant now=Instant.now();
        var claims=JwtClaimsSet.builder().subject(user.toString()).issuer("codemesh").audience(List.of("codemesh-api")).issuedAt(now.minusSeconds(100)).expiresAt(expired?now.minusSeconds(1):now.plusSeconds(300)).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(),claims)).getTokenValue();
    }
    @Test void invalidExpiredTokensAndAuthenticationDeadline()throws Exception{
        for(String value:List.of("bad.token",token(editor,true)))try(var client=new HeadlessClient(port)){client.send(Map.of("type","AUTH","token",value));assertEquals(4401,client.await("CLOSED").path("code").asInt());}
        try(var client=new HeadlessClient(port)){assertEquals(4401,client.await("CLOSED").path("code").asInt());}
    }
    @Test void sameFilePresenceIsolatedFromOtherFileAndTabsRemainIndependent()throws Exception{
        try(var a=new HeadlessClient(port);var b=new HeadlessClient(port);var c=new HeadlessClient(port)){
            a.auth(token(editor,false));b.auth(token(editor,false));c.auth(token(viewer,false));a.subscribe(file);b.subscribe(file);c.subscribe(other);
            a.send(Map.of("type","AWARENESS","fileId",file,"cursor",Map.of("line",4,"column",2)));
            assertEquals(file.toString(),b.await("AWARENESS").path("fileId").asText());assertFalse(c.receives(node->node.path("type").asText().equals("AWARENESS"),500));
            a.close();b.send(Map.of("type","SYNC_REQUEST","fileId",file,"baseline",true));b.await("SYNC_END");
        }
    }
    @Test void viewerCannotUploadAndRevokedSubscriptionIsInvalidated()throws Exception{
        try(var client=new HeadlessClient(port)){
            client.auth(token(viewer,false));client.subscribe(file);
            var batch=insert(viewer,UUID.randomUUID(),1,null,"x");client.send(Map.of("type","DOCUMENT_UPDATE","protocolVersion",1,"fileId",file,"operationId",UUID.randomUUID(),"ops",batch.ops()));
            assertEquals("FORBIDDEN",client.await("ERROR").path("code").asText());
            admin.update("DELETE FROM workspace_members WHERE workspace_id=? AND user_id=?",workspace,viewer);
            assertEquals(4403,client.await("CLOSED").path("code").asInt());
        }
    }
    @Test void durableAckAndPeerReplayUseRealOperations()throws Exception{
        try(var author=new HeadlessClient(port);var peer=new HeadlessClient(port)){
            author.auth(token(editor,false));peer.auth(token(viewer,false));author.subscribe(file);peer.subscribe(file);
            UUID operation=UUID.randomUUID();var batch=insert(editor,UUID.randomUUID(),1,null,"😀");var frame=Map.of("type","DOCUMENT_UPDATE","protocolVersion",1,"fileId",file,"operationId",operation,"ops",batch.ops());
            author.send(frame);assertEquals("1",author.await("ACK").path("revision").asText());assertEquals("1",peer.await("COMMITTED_UPDATE").path("revision").asText());
            author.send(frame);assertTrue(author.await("ACK").path("duplicate").asBoolean());assertEquals("😀",service.view(ownerIdentity,file).document().text());
        }
    }
    @Test void joinAfterCommitWithoutPublishGetsCoherentBaseline()throws Exception{
        service.commit(editorIdentity,file,UUID.randomUUID(),insert(editor,UUID.randomUUID(),1,null,"x"));
        try(var client=new HeadlessClient(port)){client.auth(token(viewer,false));client.send(Map.of("type","SUBSCRIBE","requestId","late","fileId",file));client.await("SUBSCRIBED");assertEquals("1",client.await("SYNC_BEGIN").path("revision").asText());assertEquals("x",client.await("SYNC_STATE").path("atoms").get(0).path("value").asText());client.await("SYNC_END");}
    }
    @Test void foreignWorkspaceSubscriptionDoesNotLeakState()throws Exception{
        UUID foreignWorkspace=UUID.randomUUID(),foreignFile=UUID.randomUUID();
        admin.update("INSERT INTO workspaces(id,name,created_by) VALUES (?,'Foreign',?)",foreignWorkspace,owner);
        admin.update("INSERT INTO workspace_files(id,workspace_id,name,type) VALUES (?,?,'foreign.txt','FILE')",foreignFile,foreignWorkspace);
        try(var client=new HeadlessClient(port)){client.auth(token(viewer,false));client.send(Map.of("type","SUBSCRIBE","requestId","foreign","fileId",foreignFile));
            assertEquals(4403,client.await("CLOSED").path("code").asInt());}
    }
}

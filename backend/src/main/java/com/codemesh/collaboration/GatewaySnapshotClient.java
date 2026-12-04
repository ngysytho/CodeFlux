package com.codemesh.collaboration;
import java.net.URI;
import java.time.Duration;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import org.springframework.security.oauth2.jwt.Jwt;
import com.codemesh.common.error.ApiException;
import org.springframework.http.HttpStatus;
@Component
public class GatewaySnapshotClient {
    public record Restored(UUID fileId,UUID operationId,String revision,boolean duplicate) {}
    private final RestClient client;
    private final String token;
    public GatewaySnapshotClient(@Value("${codemesh.gateway.url:http://127.0.0.1:8082}") String url,@Value("${codemesh.gateway.service-token:}") String token) {
        URI uri=URI.create(url);if(!Set.of("http","https").contains(uri.getScheme()) || uri.getHost()==null || uri.getUserInfo()!=null)throw new IllegalArgumentException("Invalid private gateway URL");
        var http=java.net.http.HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        var factory=new JdkClientHttpRequestFactory(http);factory.setReadTimeout(Duration.ofSeconds(15));
        this.client=RestClient.builder().baseUrl(url).requestFactory(factory).build();this.token=token;
    }
    private Map<String,Object> actor(Jwt jwt,UUID file){
        if(token==null || token.length()<32)throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,"GATEWAY_UNAVAILABLE","Collaboration gateway is not configured");
        Map<String,Object> body=new HashMap<>();body.put("actorUserId",UUID.fromString(jwt.getSubject()));body.put("expiresAt",jwt.getExpiresAt().getEpochSecond());body.put("fileId",file);return body;
    }
    private <T>T post(String path,Map<String,Object> body,Class<T> type) {
        try{return client.post().uri(path).header("Authorization","Bearer "+token).contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(body).retrieve().body(type);}
        catch(RestClientResponseException ex){
            String code="GATEWAY_ERROR";
            try{var error=ex.getResponseBodyAs(com.fasterxml.jackson.databind.JsonNode.class);if(error!=null)code=error.path("code").asText(code);}catch(RuntimeException ignored){}
            HttpStatus status=HttpStatus.resolve(ex.getStatusCode().value());if(status==null || status.value()<400)status=HttpStatus.SERVICE_UNAVAILABLE;
            throw new ApiException(status,code,"Collaboration request could not be completed");
        }catch(RestClientException ex){throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,"GATEWAY_UNAVAILABLE","Collaboration gateway temporarily unavailable");}
    }
    public SnapshotDtos.View create(Jwt jwt,UUID file,String label){var body=actor(jwt,file);body.put("label",label);return post("/internal/snapshots",body,SnapshotDtos.View.class);}
    public Restored restore(Jwt jwt,UUID file,UUID snapshot,long expected,UUID operation){var body=actor(jwt,file);body.put("snapshotId",snapshot);body.put("expectedRevision",Long.toString(expected));body.put("operationId",operation);return post("/internal/restores",body,Restored.class);}
}

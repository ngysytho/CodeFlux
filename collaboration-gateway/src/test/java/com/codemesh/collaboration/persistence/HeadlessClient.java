package com.codemesh.collaboration.persistence;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Predicate;
import com.fasterxml.jackson.databind.*;
import com.codemesh.collaboration.crdt.CrdtEncoding;
/** Real protocol test client. Bounded queue, fragmented-message limit and serialized writes. */
final class HeadlessClient implements WebSocket.Listener,AutoCloseable {
    private final com.codemesh.collaboration.crdt.CrdtEngine engine=new com.codemesh.collaboration.crdt.CrdtEngine(30000,25000,262144);
    volatile com.codemesh.collaboration.crdt.SequenceDocument document=new com.codemesh.collaboration.crdt.SequenceDocument();volatile long revision;
    private List<com.codemesh.collaboration.crdt.Atom> baseline;private String baselineRevision;
    volatile java.util.function.Consumer<JsonNode> observer;
    private final ObjectMapper json=CrdtEncoding.mapper();private final ArrayBlockingQueue<JsonNode> messages=new ArrayBlockingQueue<>(256);
    private final StringBuilder fragments=new StringBuilder();private WebSocket socket;private CompletableFuture<?> tail=CompletableFuture.completedFuture(null);private int writes;
    HeadlessClient(int port)throws Exception {socket=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build().newWebSocketBuilder().header("Origin","http://localhost:5173").buildAsync(URI.create("ws://localhost:"+port+"/ws/collaboration"),this).get(5,TimeUnit.SECONDS);}
    @Override public void onOpen(WebSocket socket){socket.request(1);}
    @Override public CompletionStage<?> onText(WebSocket socket,CharSequence data,boolean last){
        try{fragments.append(data);if(fragments.length()>65536){socket.abort();return CompletableFuture.completedFuture(null);}
            if(last){JsonNode message=json.readTree(fragments.toString());fragments.setLength(0);if(message.path("type").asText().equals("PING"))send(Map.of("type","PONG"));else {
                String type=message.path("type").asText();
                if(type.equals("SYNC_BEGIN")){baseline=new ArrayList<>();baselineRevision=message.path("revision").asText();}
                if(type.equals("SYNC_STATE")){if(baseline==null||baseline.size()+message.path("atoms").size()>30000)throw new IllegalStateException("Bad baseline");for(var atom:message.path("atoms"))baseline.add(json.treeToValue(atom,com.codemesh.collaboration.crdt.Atom.class));}
                if(type.equals("SYNC_END")){document=engine.state(baseline);revision=Long.parseLong(baselineRevision);baseline=null;}
                if(type.equals("COMMITTED_UPDATE")){long next=Long.parseLong(message.path("revision").asText());
                    if(next==revision+1){var batch=json.treeToValue(json.createObjectNode().put("protocolVersion",1).set("ops",message.get("ops")),com.codemesh.collaboration.crdt.EditBatch.class);document=engine.apply(document,batch,UUID.fromString(message.path("actor").asText()),message.path("origin").asText().equals("RESTORE"));revision=next;}
                    else if(next>revision)send(Map.of("type","SYNC_REQUEST","fileId",message.path("fileId").asText(),"baseline",true));
                }
                var listener=observer;if(listener!=null)listener.accept(message);else if(!messages.offer(message))socket.abort();
            }}
        }catch(Exception ex){socket.abort();}socket.request(1);return CompletableFuture.completedFuture(null);
    }
    @Override public CompletionStage<?> onClose(WebSocket socket,int status,String reason){messages.offer(json.createObjectNode().put("type","CLOSED").put("code",status));return CompletableFuture.completedFuture(null);}
    synchronized void send(Object value){if(++writes>8){writes--;throw new IllegalStateException("Client write queue full");}
        try{JsonNode tree=json.valueToTree(value);
            if(value instanceof Map<?,?> map && map.get("ops") instanceof List<?> ops)
                ((com.fasterxml.jackson.databind.node.ObjectNode)tree).set("ops",json.readTree(json.writerFor(json.getTypeFactory().constructCollectionType(List.class,com.codemesh.collaboration.crdt.EditOp.class)).writeValueAsBytes(ops)));
            String text=json.writeValueAsString(tree);tail=tail.handle((ignored,error)->null).thenCompose(ignored->socket.sendText(text,true)).whenComplete((ignored,error)->{synchronized(this){writes--;}});}
        catch(Exception ex){writes--;throw new IllegalStateException(ex);}
    }
    JsonNode await(String type)throws Exception{return await(node->node.path("type").asText().equals(type),8000);}
    JsonNode await(Predicate<JsonNode> predicate,long timeout)throws Exception{long end=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(timeout);while(System.nanoTime()<end){JsonNode node=messages.poll(Math.max(1,TimeUnit.NANOSECONDS.toMillis(end-System.nanoTime())),TimeUnit.MILLISECONDS);if(node!=null&&predicate.test(node))return node;}throw new TimeoutException("No matching protocol event");}
    boolean receives(Predicate<JsonNode> predicate,long timeout)throws Exception{try{await(predicate,timeout);return true;}catch(TimeoutException ex){return false;}}
    void auth(String token)throws Exception{send(Map.of("type","AUTH","token",token));await("AUTH_OK");}
    JsonNode subscribe(UUID file)throws Exception{send(Map.of("type","SUBSCRIBE","fileId",file,"requestId","test"));JsonNode subscribed=await("SUBSCRIBED");await("SYNC_END");return subscribed;}
    @Override public void close(){if(socket!=null)socket.abort();}
}

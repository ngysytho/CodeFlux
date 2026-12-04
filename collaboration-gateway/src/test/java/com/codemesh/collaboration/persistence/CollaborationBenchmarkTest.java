package com.codemesh.collaboration.persistence;
import java.time.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static org.junit.jupiter.api.Assertions.*;
import com.codemesh.collaboration.crdt.*;
/** Opt-in external single-gateway benchmark. Normal tests do not start it or fabricate results. */
@EnabledIfEnvironmentVariable(named="CODEMESH_RUN_BENCH",matches="true")
class CollaborationBenchmarkTest {
    record Start(int sender,long nano) {}
    @Test void realProtocolBaseline()throws Exception{
        var json=CrdtEncoding.mapper();UUID file=UUID.fromString(required("BENCH_FILE_ID"));int port=Integer.parseInt(System.getenv().getOrDefault("BENCH_PORT","8081"));
        List<String> editors=List.of(required("BENCH_EDITOR_TOKENS").split(",")),viewers=List.of(required("BENCH_VIEWER_TOKENS").split(","));
        int connections=Integer.parseInt(System.getenv().getOrDefault("BENCH_CONNECTIONS","100")),seconds=Integer.parseInt(System.getenv().getOrDefault("BENCH_SECONDS","30"));
        if(editors.isEmpty()||editors.size()>20||connections<editors.size()||connections>1000||seconds<1||seconds>120)throw new IllegalArgumentException("Invalid benchmark bounds");
        List<HeadlessClient> clients=new ArrayList<>();List<Long> acks=Collections.synchronizedList(new ArrayList<>()),peers=Collections.synchronizedList(new ArrayList<>());
        var starts=new ConcurrentHashMap<UUID,Start>();var received=new AtomicLong();var errors=new AtomicInteger();var maxClock=new AtomicLong();
        Map<String,Object> report=new LinkedHashMap<>();report.put("startedAt",Instant.now().toString());report.put("java",System.getProperty("java.version"));report.put("os",System.getProperty("os.name"));report.put("arch",System.getProperty("os.arch"));report.put("processors",Runtime.getRuntime().availableProcessors());report.put("connections",connections);report.put("activeEditors",editors.size());report.put("durationSeconds",seconds);report.put("sampleCap",100000);
        Throwable failure=null;int issued=0;long begin=System.nanoTime();
        try{
            for(int i=0;i<connections;i++){
                var client=new HeadlessClient(port);clients.add(client);client.auth(i<editors.size()?editors.get(i):viewers.get((i-editors.size())%viewers.size()));
                boolean readOnly=client.subscribe(file).path("readOnly").asBoolean();if(i>=editors.size()&&!readOnly)throw new IllegalStateException("Idle benchmark tokens must be VIEWERs");
                int index=i;client.observer=message->{String type=message.path("type").asText();
                    if(type.equals("ERROR")){errors.incrementAndGet();return;}if(!type.equals("ACK")&&!type.equals("COMMITTED_UPDATE"))return;
                    if(type.equals("COMMITTED_UPDATE"))for(var op:message.path("ops"))if(op.path("type").asText().equals("INSERT"))maxClock.accumulateAndGet(op.path("id").path("clock").asLong(),Math::max);
                    Start start=starts.get(UUID.fromString(message.path("operationId").asText()));if(start==null)return;long elapsed=System.nanoTime()-start.nano();
                    if(type.equals("ACK")){synchronized(acks){if(acks.size()<100000)acks.add(elapsed);}}else if(index!=start.sender()){received.incrementAndGet();synchronized(peers){if(peers.size()<100000)peers.add(elapsed);}}
                };
                maxClock.accumulateAndGet(client.document.maxClock(),Math::max);
            }
            List<UUID> replicas=new ArrayList<>(),actors=new ArrayList<>();for(String token:editors){replicas.add(UUID.randomUUID());actors.add(UUID.fromString(json.readTree(Base64.getUrlDecoder().decode(token.split("\\.")[1])).path("sub").asText()));}
            begin=System.nanoTime();long end=begin+TimeUnit.SECONDS.toNanos(seconds);
            while(System.nanoTime()<end&&issued<5000){
                for(int i=0;i<editors.size();i++){
                    UUID operation=UUID.randomUUID();long clock=maxClock.incrementAndGet();var batch=new EditBatch(1,List.of(new InsertOp(new AtomId(actors.get(i),replicas.get(i),clock),null,"x")));
                    starts.put(operation,new Start(i,System.nanoTime()));clients.get(i).send(Map.of("type","DOCUMENT_UPDATE","protocolVersion",1,"fileId",file,"operationId",operation,"ops",batch.ops()));issued++;
                }
                Thread.sleep(500); // workload pacing in the opt-in benchmark, never application/event-loop code
            }
            long settle=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);while(acks.size()<issued&&System.nanoTime()<settle)Thread.sleep(50);
            long head=clients.stream().mapToLong(client->client.revision).max().orElse(0);while(clients.stream().anyMatch(client->client.revision!=head)&&System.nanoTime()<settle)Thread.sleep(50);
            assertEquals(0,errors.get(),"Record throttles/failures; do not claim a passing run");assertEquals(issued,acks.size());
            List<Atom> expected=clients.getFirst().document.canonicalAtoms();for(var client:clients)assertEquals(expected,client.document.canonicalAtoms(),"Convergence failure");
        }catch(Throwable ex){failure=ex;report.put("failure",ex.getClass().getSimpleName()+": "+ex.getMessage());}
        finally{
            report.put("issuedBatches",issued);report.put("ackSamples",acks.size());report.put("peerDeliveries",received.get());report.put("peerSamples",peers.size());report.put("errors",errors.get());
            report.put("elapsedSeconds",(System.nanoTime()-begin)/1e9);report.put("ackLatencyMs",percentiles(acks));report.put("peerVisibilityMs",percentiles(peers));
            report.put("loadGeneratorHeapUsed",Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory());
            report.put("serverResources","Collect authenticated /internal/metrics and JFR separately; no server CPU/RSS result inferred from load generator");
            clients.forEach(HeadlessClient::close);
            Path output=Path.of(System.getenv().getOrDefault("BENCH_OUTPUT","../docs/benchmarks/java-baseline-"+Instant.now().toString().replace(':','-')+".json"));Files.createDirectories(output.toAbsolutePath().getParent());Files.writeString(output,json.writerWithDefaultPrettyPrinter().writeValueAsString(report),StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW);
        }
        if(failure!=null)throw new AssertionError("Benchmark failed; raw report retained",failure);
    }
    static Map<String,Object> percentiles(List<Long> samples){synchronized(samples){if(samples.isEmpty())return Map.of("status","unmeasured");var sorted=samples.stream().sorted().toList();return Map.of("p50",sorted.get((int)Math.floor((sorted.size()-1)*.50))/1e6,"p95",sorted.get((int)Math.floor((sorted.size()-1)*.95))/1e6,"p99",sorted.get((int)Math.floor((sorted.size()-1)*.99))/1e6);}}
    static String required(String key){String value=System.getenv(key);if(value==null||value.isBlank())throw new IllegalArgumentException("Missing "+key);return value;}
}

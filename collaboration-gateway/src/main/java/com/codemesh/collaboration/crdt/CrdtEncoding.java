package com.codemesh.collaboration.crdt;
import java.util.*;
import com.fasterxml.jackson.core.*;
import com.fasterxml.jackson.databind.*;
import com.codemesh.collaboration.websocket.GatewayException;
public final class CrdtEncoding {
    public record State(String encoding,int protocolVersion,List<Atom> atoms) {}
    public record Restore(UUID snapshotId,long expectedRevision) {}
    public record StoredBatch(int protocolVersion,UUID actor,Restore restore,List<EditOp> ops) {
        public EditBatch batch() { return new EditBatch(protocolVersion,ops); }
    }
    public static ObjectMapper mapper() {
        JsonFactory factory=JsonFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(32).maxStringLength(8388608).maxNumberLength(20).build()).build();
        return new ObjectMapper(factory).enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
            DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES,DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT);
    }
    private final ObjectMapper json=mapper();
    private final CrdtEngine engine;
    private final int maxBytes;
    public CrdtEncoding(CrdtEngine engine,int maxBytes) {this.engine=engine;this.maxBytes=maxBytes;}
    public byte[] state(SequenceDocument doc) {return bytes(new State("codemesh-rga",1,doc.canonicalAtoms()));}
    public SequenceDocument state(byte[] encoded) {
        try {
            if(encoded==null || encoded.length>maxBytes)throw GatewayException.limit();
            State state=json.readValue(encoded,State.class);
            if(!"codemesh-rga".equals(state.encoding()) || state.protocolVersion()!=1)throw GatewayException.invalid();
            return engine.state(state.atoms());
        } catch(GatewayException ex){throw ex;} catch(Exception ex){throw new GatewayException("UNSUPPORTED_ENCODING",409);}
    }
    public byte[] bytes(Object value) {
        try {byte[] bytes=json.writeValueAsBytes(value);if(bytes.length>maxBytes)throw GatewayException.limit();return bytes;}
        catch(GatewayException ex){throw ex;} catch(Exception ex){throw GatewayException.invalid();}
    }
    public StoredBatch batch(byte[] encoded) {
        try { if(encoded.length>maxBytes)throw GatewayException.limit();StoredBatch result=json.readValue(encoded,StoredBatch.class);
            if(result.protocolVersion()!=1 || result.actor()==null || result.ops()==null)throw GatewayException.invalid();return result;
        } catch(GatewayException ex){throw ex;} catch(Exception ex){throw GatewayException.invalid();}
    }
}

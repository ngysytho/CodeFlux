package com.codemesh.collaboration.crdt;
import java.util.List;
import com.codemesh.collaboration.websocket.GatewayException;
public record EditBatch(int protocolVersion,List<EditOp> ops) {
    public EditBatch { if(protocolVersion!=1 || ops==null || ops.stream().anyMatch(op -> op==null))throw GatewayException.invalid();ops=List.copyOf(ops); }
}

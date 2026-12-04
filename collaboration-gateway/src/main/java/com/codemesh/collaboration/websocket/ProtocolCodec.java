package com.codemesh.collaboration.websocket;
import java.util.*;
import java.nio.charset.StandardCharsets;
import com.fasterxml.jackson.databind.*;
import com.codemesh.collaboration.crdt.*;
import org.springframework.stereotype.Component;
@Component
public class ProtocolCodec {
    private final ObjectMapper json=CrdtEncoding.mapper();
    public JsonNode read(String text){try{return json.readTree(text);}catch(Exception ex){throw GatewayException.invalid();}}
    public String write(Object value){try{return json.writeValueAsString(value);}catch(Exception ex){throw GatewayException.invalid();}}
    public UUID id(JsonNode node,String name) {
        String value=node.path(name).asText();if(!value.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))throw GatewayException.invalid();return UUID.fromString(value);
    }
    public long revision(JsonNode node,String name){String value=node.path(name).asText();if(!value.matches("0|[1-9][0-9]{0,18}"))throw GatewayException.invalid();try{return Long.parseLong(value);}catch(NumberFormatException ex){throw GatewayException.invalid();}}
    public EditBatch batch(JsonNode node) {
        try {
            if(!node.path("protocolVersion").isIntegralNumber() || node.path("protocolVersion").asInt()!=1 || !node.path("ops").isArray())throw GatewayException.invalid();
            for(JsonNode op:node.get("ops")) {
                String type=op.path("type").asText();
                if(type.equals("INSERT")) {
                    atomId(op.path("id"));if(!op.path("afterId").isMissingNode()&&!op.path("afterId").isNull())atomId(op.get("afterId"));
                    if(!op.path("value").isTextual())throw GatewayException.invalid();
                } else if(type.equals("DELETE"))atomId(op.path("targetId"));else throw GatewayException.invalid();
            }
            return json.treeToValue(json.createObjectNode().put("protocolVersion",1).set("ops",node.get("ops")),EditBatch.class);
        }catch(GatewayException ex){throw ex;}catch(Exception ex){throw GatewayException.invalid();}
    }
    private void atomId(JsonNode value) {
        keys(value,"actor","replica","clock");id(value,"actor");id(value,"replica");
        if(!value.path("clock").isIntegralNumber() || !value.path("clock").canConvertToLong() || value.path("clock").asLong()<1 || value.path("clock").asLong()>AtomId.MAX_CLOCK)throw GatewayException.invalid();
    }
    public void keys(JsonNode node,String... allowed) {
        if(!node.isObject())throw GatewayException.invalid();Set<String> valid=Set.of(allowed);
        node.fieldNames().forEachRemaining(name->{if(!valid.contains(name))throw GatewayException.invalid();});
    }
    public JsonNode operations(java.util.List<EditOp> operations) {
        try {return json.readTree(json.writerFor(json.getTypeFactory().constructCollectionType(java.util.List.class,EditOp.class)).writeValueAsBytes(operations));}
        catch(Exception ex){throw GatewayException.invalid();}
    }
    public int bytes(String value){return value.getBytes(StandardCharsets.UTF_8).length;}
}

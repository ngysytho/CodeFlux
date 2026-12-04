package com.codemesh.collaboration.crdt;
import java.nio.charset.StandardCharsets;
import java.util.*;
import com.codemesh.collaboration.websocket.GatewayException;
/** Pure in-memory RGA-style engine; no transport, Spring or SQL dependency. */
public final class CrdtEngine {
    private final int maxAtoms,maxTombstones,maxTextBytes;
    public CrdtEngine(int maxAtoms,int maxTombstones,int maxTextBytes) {this.maxAtoms=maxAtoms;this.maxTombstones=maxTombstones;this.maxTextBytes=maxTextBytes;}
    public SequenceDocument apply(SequenceDocument before,EditBatch batch,UUID actor,boolean serverGenerated) {
        Map<AtomId,Atom> index=before.copyIndex();
        for(EditOp op:batch.ops()) {
            if(op instanceof InsertOp insert) {
                AtomId id=insert.id(),after=insert.afterId();
                if(id==null || (!serverGenerated && (!id.actor().equals(actor) || id.actor().equals(AtomId.SERVER_ACTOR))) ||
                    (serverGenerated && !id.actor().equals(AtomId.SERVER_ACTOR)) || !scalar(insert.value()) || id.equals(after))throw GatewayException.invalid();
                Atom existing=index.get(id);
                if(existing!=null) {
                    if(!Objects.equals(existing.afterId(),after) || !existing.value().equals(insert.value()))throw GatewayException.invalid();
                    continue;
                }
                if(after!=null && !index.containsKey(after))throw GatewayException.missing();
                if(after!=null && id.clock()<=after.clock())throw GatewayException.invalid();
                index.put(id,new Atom(id,after,insert.value(),false));
            } else if(op instanceof DeleteOp delete) {
                Atom target=index.get(delete.targetId());if(target==null)throw GatewayException.missing();
                index.put(target.id(),target.tombstone());
            } else throw GatewayException.invalid();
            if(index.size()>maxAtoms)throw GatewayException.limit();
        }
        SequenceDocument result=new SequenceDocument(index);validate(result);return result;
    }
    public SequenceDocument state(List<Atom> atoms) {
        if(atoms==null || atoms.size()>maxAtoms)throw GatewayException.limit();
        Map<AtomId,Atom> index=new HashMap<>();
        for(Atom atom:atoms) {
            if(atom==null || atom.id()==null || !scalar(atom.value()) || index.putIfAbsent(atom.id(),atom)!=null)throw GatewayException.invalid();
        }
        for(Atom atom:atoms)if(atom.afterId()!=null && (!index.containsKey(atom.afterId()) || atom.id().clock()<=atom.afterId().clock()))throw GatewayException.invalid();
        SequenceDocument result=new SequenceDocument(index);validate(result);return result;
    }
    private void validate(SequenceDocument doc) {
        List<Atom> atoms=doc.canonicalAtoms();
        if(atoms.size()>maxAtoms || atoms.stream().filter(Atom::deleted).count()>maxTombstones ||
            doc.text().getBytes(StandardCharsets.UTF_8).length>maxTextBytes)throw GatewayException.limit();
    }
    public static boolean scalar(String value) {
        return value!=null && value.codePointCount(0,value.length())==1 &&
            !(value.length()==1 && Character.isSurrogate(value.charAt(0))) && value.codePointAt(0)!=0;
    }
    public EditBatch restore(SequenceDocument doc,String text,UUID operationId,int maxOps) {
        if(text==null || text.indexOf(0)>=0)throw GatewayException.invalid();
        if((long)doc.visibleAtoms().size()+text.codePointCount(0,text.length())>maxOps)throw GatewayException.limit();
        List<EditOp> ops=new ArrayList<>();doc.visibleAtoms().forEach(atom -> ops.add(new DeleteOp(atom.id())));
        long clock=doc.maxClock();AtomId after=null;
        for(String value:text.codePoints().mapToObj(cp -> new String(Character.toChars(cp))).toList()) {
            AtomId id=new AtomId(AtomId.SERVER_ACTOR,operationId,++clock);ops.add(new InsertOp(id,after,value));after=id;
        }
        if(ops.size()>maxOps)throw GatewayException.limit();return new EditBatch(1,ops);
    }
}

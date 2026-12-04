package com.codemesh.collaboration.crdt;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.codemesh.collaboration.websocket.GatewayException;
class CrdtEngineTest {
    private final CrdtEngine engine=new CrdtEngine(30000,25000,262144);
    private final CrdtEncoding encoding=new CrdtEncoding(engine,8388608);
    private final UUID actor=UUID.fromString("11111111-1111-4111-8111-111111111111"),replica=UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa");
    @Test void sharedFixturesConvergeInBothValidOrders()throws Exception {
        var json=CrdtEncoding.mapper();
        try(var input=getClass().getResourceAsStream("/fixtures/crdt-v1.json")) {
            for(var fixture:json.readTree(input).get("cases"))for(boolean reverse:List.of(false,true)) {
                SequenceDocument initial=encoding.state(json.writeValueAsBytes(fixture.get("initial"))),current=initial;
                var edits=fixture.get("edits");for(int i:reverse?List.of(1,0):List.of(0,1)) {
                    var edit=edits.get(i);current=engine.apply(current,json.treeToValue(edit.get("batch"),EditBatch.class),UUID.fromString(edit.get("actor").asText()),false);
                }
                assertEquals(fixture.get("text").asText(),current.text(),fixture.get("name").asText());
                assertEquals(encoding.state(json.writeValueAsBytes(fixture.get("expected"))).canonicalAtoms(),current.canonicalAtoms());
                assertEquals(initial.text(),encoding.state(json.writeValueAsBytes(fixture.get("initial"))).text());
                assertEquals(current.canonicalAtoms(),encoding.state(encoding.state(current)).canonicalAtoms());
            }
        }
    }
    @Test void seededRandomPermutationsOfIndependentOperationsConverge() {
        var batches=new ArrayList<EditBatch>();var actors=new ArrayList<UUID>();
        for(int i=0;i<100;i++){UUID user=new UUID(1,i+1);actors.add(user);batches.add(new EditBatch(1,List.of(new InsertOp(new AtomId(user,new UUID(2,i+1),1),null,"x"))));}
        List<Atom> expected=null;
        for(int seed=0;seed<20;seed++) {
            var indices=new ArrayList<Integer>();for(int i=0;i<100;i++)indices.add(i);Collections.shuffle(indices,new Random(seed));
            var doc=new SequenceDocument();for(int i:indices)doc=engine.apply(doc,batches.get(i),actors.get(i),false);
            if(expected==null)expected=doc.canonicalAtoms();assertEquals(expected,doc.canonicalAtoms());assertEquals("x".repeat(100),doc.text());
        }
    }
    @Test void missingDependencyAndIdentityReuseRejectEntireBatch() {
        var id=new AtomId(actor,replica,1);var later=new AtomId(actor,replica,2);var empty=new SequenceDocument();
        var invalid=new EditBatch(1,List.of(new InsertOp(id,null,"a"),new DeleteOp(later)));
        assertEquals("MISSING_DEPENDENCY",assertThrows(GatewayException.class,()->engine.apply(empty,invalid,actor,false)).code);assertEquals("",empty.text());
        var once=engine.apply(empty,new EditBatch(1,List.of(new InsertOp(id,null,"a"))),actor,false);
        assertEquals(once.canonicalAtoms(),engine.apply(once,new EditBatch(1,List.of(new InsertOp(id,null,"a"))),actor,false).canonicalAtoms());
        assertThrows(GatewayException.class,()->engine.apply(once,new EditBatch(1,List.of(new InsertOp(id,null,"b"))),actor,false));
        assertThrows(GatewayException.class,()->engine.apply(empty,new EditBatch(1,List.of(new InsertOp(id,id,"a"))),actor,false));
        assertThrows(GatewayException.class,()->engine.apply(empty,new EditBatch(1,List.of(new InsertOp(id,null,"a"))),UUID.randomUUID(),false));
    }
    @Test void unicodeLongChainTombstonesAndQuotas() {
        List<EditOp> ops=new ArrayList<>();AtomId anchor=null;
        for(int i=1;i<=20000;i++){var id=new AtomId(actor,replica,i);ops.add(new InsertOp(id,anchor,i==1?"😀":"x"));anchor=id;}
        SequenceDocument doc=engine.apply(new SequenceDocument(),new EditBatch(1,ops),actor,false);assertEquals(20001,doc.text().length());
        assertThrows(GatewayException.class,()->new CrdtEngine(10,10,100).apply(new SequenceDocument(),new EditBatch(1,ops),actor,false));
        assertFalse(CrdtEngine.scalar("\ud800"));assertFalse(CrdtEngine.scalar("ab"));assertTrue(CrdtEngine.scalar("😀"));
        var deletes=doc.visibleAtoms().stream().map(atom->(EditOp)new DeleteOp(atom.id())).toList();
        SequenceDocument deleted=engine.apply(doc,new EditBatch(1,deletes),actor,false);assertEquals("",deleted.text());assertEquals(20000,deleted.canonicalAtoms().size());
        assertEquals(deleted.canonicalAtoms(),engine.apply(deleted,new EditBatch(1,deletes),actor,false).canonicalAtoms());
        assertThrows(GatewayException.class,()->encoding.state(new byte[]{0,0}));
    }
    @Test void restoreIsDeterministicAndRetainsOldAtoms() {
        var initial=engine.apply(new SequenceDocument(),new EditBatch(1,List.of(new InsertOp(new AtomId(actor,replica,1),null,"a"))),actor,false);
        UUID operation=UUID.randomUUID();var first=engine.restore(initial,"😀\n",operation,100);assertEquals(first,engine.restore(initial,"😀\n",operation,100));
        var restored=engine.apply(initial,first,actor,true);assertEquals("😀\n",restored.text());assertEquals(3,restored.canonicalAtoms().size());assertTrue(restored.canonicalAtoms().stream().anyMatch(Atom::deleted));
    }
}

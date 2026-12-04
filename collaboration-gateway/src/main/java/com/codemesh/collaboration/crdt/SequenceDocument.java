package com.codemesh.collaboration.crdt;
import java.util.*;
import com.codemesh.collaboration.websocket.GatewayException;
/** Atom graph is immutable from callers; application creates a copy and publishes only a fully valid graph. */
public final class SequenceDocument {
    private final Map<AtomId,Atom> atoms;
    public SequenceDocument() { atoms=new HashMap<>(); }
    SequenceDocument(Map<AtomId,Atom> atoms) { this.atoms=new HashMap<>(atoms); }
    Map<AtomId,Atom> copyIndex() { return new HashMap<>(atoms); }
    public List<Atom> canonicalAtoms() { return atoms.values().stream().sorted(Comparator.comparing(Atom::id)).toList(); }
    public long maxClock() { return atoms.keySet().stream().mapToLong(AtomId::clock).max().orElse(0); }
    public List<Atom> visibleAtoms() {
        Map<AtomId,List<Atom>> children=new HashMap<>();List<Atom> roots=new ArrayList<>();
        for(Atom atom:atoms.values()) {
            if(atom.afterId()==null)roots.add(atom);else children.computeIfAbsent(atom.afterId(),key -> new ArrayList<>()).add(atom);
        }
        Comparator<Atom> order=Comparator.comparing(Atom::id,AtomId.CHILD_ORDER);
        roots.sort(order);children.values().forEach(list -> list.sort(order));
        Deque<Iterator<Atom>> stack=new ArrayDeque<>();stack.push(roots.iterator());
        List<Atom> visible=new ArrayList<>();int visited=0;
        while(!stack.isEmpty()) {
            Iterator<Atom> cursor=stack.peek();if(!cursor.hasNext()){stack.pop();continue;}
            Atom atom=cursor.next();if(++visited>atoms.size())throw GatewayException.invalid();
            if(!atom.deleted())visible.add(atom);
            List<Atom> next=children.get(atom.id());if(next!=null)stack.push(next.iterator());
        }
        if(visited!=atoms.size())throw GatewayException.invalid();
        return visible;
    }
    public String text() { StringBuilder result=new StringBuilder();visibleAtoms().forEach(atom -> result.append(atom.value()));return result.toString(); }
}

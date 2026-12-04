package com.codemesh.collaboration.crdt;
import java.util.*;
import com.codemesh.collaboration.websocket.GatewayException;
public record AtomId(UUID actor,UUID replica,long clock) implements Comparable<AtomId> {
    public static final UUID SERVER_ACTOR=new UUID(0,0);
    public static final long MAX_CLOCK=9007199254740991L;
    public AtomId {
        if (actor==null || replica==null || clock<1 || clock>MAX_CLOCK) throw GatewayException.invalid();
    }
    /** Canonical state ordering, distinct from descending-clock child traversal. */
    @Override public int compareTo(AtomId other) {
        int a=actor.toString().compareTo(other.actor.toString());if(a!=0)return a;
        int r=replica.toString().compareTo(other.replica.toString());return r!=0?r:Long.compare(clock,other.clock);
    }
    public static final Comparator<AtomId> CHILD_ORDER=Comparator.comparingLong(AtomId::clock).reversed()
        .thenComparing(id -> id.actor().toString()).thenComparing(id -> id.replica().toString());
}

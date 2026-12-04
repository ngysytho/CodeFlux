package com.codemesh.collaboration.crdt;
public record Atom(AtomId id,AtomId afterId,String value,boolean deleted) {
    public Atom tombstone() { return deleted?this:new Atom(id,afterId,value,true); }
}

package com.codemesh.collaboration.crdt;
public record InsertOp(AtomId id,AtomId afterId,String value) implements EditOp {}

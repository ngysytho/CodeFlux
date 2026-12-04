package com.codemesh.collaboration.crdt;
public record DeleteOp(AtomId targetId) implements EditOp {}

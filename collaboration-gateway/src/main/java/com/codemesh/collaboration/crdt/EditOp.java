package com.codemesh.collaboration.crdt;
import com.fasterxml.jackson.annotation.*;
@JsonTypeInfo(use=JsonTypeInfo.Id.NAME,include=JsonTypeInfo.As.PROPERTY,property="type")
@JsonSubTypes({@JsonSubTypes.Type(value=InsertOp.class,name="INSERT"),@JsonSubTypes.Type(value=DeleteOp.class,name="DELETE")})
public sealed interface EditOp permits InsertOp,DeleteOp {}

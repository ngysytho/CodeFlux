package com.codemesh.collaboration.websocket;
public class GatewayException extends RuntimeException {
    public final String code;
    public final int status;
    public final boolean retryable;
    public GatewayException(String code,int status) { this(code,status,false); }
    public GatewayException(String code,int status,boolean retryable) { super(code);this.code=code;this.status=status;this.retryable=retryable; }
    public static GatewayException invalid() { return new GatewayException("INVALID_UPDATE",400); }
    public static GatewayException missing() { return new GatewayException("MISSING_DEPENDENCY",409,true); }
    public static GatewayException limit() { return new GatewayException("LIMIT_EXCEEDED",413); }
}

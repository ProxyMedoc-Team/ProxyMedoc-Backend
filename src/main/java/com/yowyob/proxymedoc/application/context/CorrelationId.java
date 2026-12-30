package com.yowyob.proxymedoc.application.context;

/** Clé Reactor partagée pour propager un correlationId sans état global ni blocage. */
public final class CorrelationId {

    public static final String CONTEXT_KEY = CorrelationId.class.getName();

    private CorrelationId() {
    }
}

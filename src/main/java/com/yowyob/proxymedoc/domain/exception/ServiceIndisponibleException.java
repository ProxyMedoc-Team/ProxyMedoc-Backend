package com.yowyob.proxymedoc.domain.exception;

/** Service externe non configuré ou injoignable (traduit en HTTP 503). */
public class ServiceIndisponibleException extends RuntimeException {
    public ServiceIndisponibleException(String message) {
        super(message);
    }
}

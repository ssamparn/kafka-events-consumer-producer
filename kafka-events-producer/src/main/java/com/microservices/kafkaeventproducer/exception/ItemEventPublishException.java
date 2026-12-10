package com.microservices.kafkaeventproducer.exception;

public class ItemEventPublishException extends RuntimeException {

    public ItemEventPublishException(String message, Throwable cause) {
        super(message, cause);
    }
}

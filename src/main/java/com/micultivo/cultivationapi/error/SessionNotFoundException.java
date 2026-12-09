package com.micultivo.cultivationapi.error;

public class SessionNotFoundException extends RuntimeException {
    public SessionNotFoundException(long id) {
        super("No session exists with ID " + id + ".");
    }
}

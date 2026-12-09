package com.micultivo.cultivationapi.error;

public class DuplicateSessionException extends RuntimeException {
    public DuplicateSessionException(Throwable cause) {
        super("A session already exists for this cultivation, activity and date.", cause);
    }
}

package com.wingman.sammy.exceptions;

public class InvalidMediaException extends IllegalArgumentException {
    public enum Reason { INVALID_SIZE, TOO_LARGE, UNSUPPORTED_FORMAT }

    private final Reason reason;

    public InvalidMediaException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}

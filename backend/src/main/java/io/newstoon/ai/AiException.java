package io.newstoon.ai;

public final class AiException extends RuntimeException {
    public enum Reason {
        MODEL_NOT_CONFIGURED, INVALID_CONFIGURATION, UNSUPPORTED_OPTION, INPUT_LIMIT_EXCEEDED, REQUEST_FAILED
    }

    private final Reason reason;

    AiException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}

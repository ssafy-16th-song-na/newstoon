package io.newstoon.ai;

public final class AiException extends RuntimeException {
    public enum Reason {
        ADMIN_REQUIRED, GMS_DISABLED, INVALID_RUN_LIMIT, CREDIT_UNVERIFIED,
        UNSUPPORTED_MODE, MODE_MISMATCH, LIMIT_EXCEEDED,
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

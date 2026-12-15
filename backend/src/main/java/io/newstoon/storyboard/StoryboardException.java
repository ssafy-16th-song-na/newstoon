package io.newstoon.storyboard;

public final class StoryboardException extends RuntimeException {
    public enum Reason {
        NOT_ELIGIBLE, INVALID_REQUEST, MODEL_NOT_CONFIGURED, INVALID_CONFIGURATION,
        UNSUPPORTED_OPTION, INPUT_LIMIT_EXCEEDED, REQUEST_FAILED,
        INVALID_RESPONSE, INVALID_CAST, INVALID_SPEAKER, UNKNOWN_EVIDENCE, UNSUPPORTED_NUMBER
    }

    private final Reason reason;

    StoryboardException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}

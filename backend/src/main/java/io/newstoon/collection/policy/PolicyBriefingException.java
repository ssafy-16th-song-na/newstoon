package io.newstoon.collection.policy;

public final class PolicyBriefingException extends RuntimeException {
    public enum Reason { MISSING_KEY, INVALID_KEY, REQUEST_FAILED, API_ERROR, INVALID_RESPONSE }

    private final Reason reason;

    PolicyBriefingException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}

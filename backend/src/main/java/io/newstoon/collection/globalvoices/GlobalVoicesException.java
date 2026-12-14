package io.newstoon.collection.globalvoices;

public final class GlobalVoicesException extends RuntimeException {
    public enum Reason { REQUEST_FAILED, HTTP_ERROR, INVALID_RESPONSE }

    private final Reason reason;

    GlobalVoicesException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}

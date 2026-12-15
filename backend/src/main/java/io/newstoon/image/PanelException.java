package io.newstoon.image;

/** cutNo는 1~4, 전체 묶음 준비·확정 실패는 0이다. 원본 이미지나 로컬 경로를 노출하지 않는다. */
public final class PanelException extends RuntimeException {
    public enum Reason { INVALID_IMAGE, UNSUPPORTED_REFERENCE, STORAGE_FAILED, INVALID_RESPONSE, REQUEST_FAILED }

    private final Reason reason;
    private final int cutNo;

    public PanelException(Reason reason, int cutNo) {
        super((cutNo == 0 ? "이미지 묶음" : cutNo + "번 컷") + " 처리 실패 (" + reason + ")");
        this.reason = reason;
        this.cutNo = cutNo;
    }

    public Reason reason() {
        return reason;
    }

    public int cutNo() {
        return cutNo;
    }
}

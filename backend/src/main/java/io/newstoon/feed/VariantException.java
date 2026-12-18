package io.newstoon.feed;

final class VariantException extends RuntimeException {
    final int status;
    final String code;
    final String field;

    private VariantException(int status, String code, String message, String field) {
        super(message);
        this.status = status;
        this.code = code;
        this.field = field;
    }

    static VariantException invalid(String field) {
        return new VariantException(400, "INVALID_PARAMETER", "화풍, 등장인물과 직접 입력 조건을 확인하세요.", field);
    }

    static VariantException missing() {
        return new VariantException(404, "TOON_NOT_FOUND", "공개된 뉴스툰을 찾을 수 없습니다.", null);
    }

    static VariantException unavailable() {
        return new VariantException(409, "VARIANT_UNAVAILABLE", "준비되지 않은 조합입니다. 현재 컷을 유지하세요.", null);
    }

    static VariantException limit() {
        return new VariantException(429, "CUSTOM_LIMIT_EXCEEDED", "오늘의 직접 입력 생성 횟수를 모두 사용했습니다.", null);
    }

    static VariantException failed() {
        return new VariantException(502, "VARIANT_GENERATION_FAILED", "로컬 처리기가 유효한 네 컷을 완성하지 못했습니다.", null);
    }
}

package io.newstoon.notice;

import io.newstoon.notice.Notice.Category;
import io.newstoon.notice.Notice.Status;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.Set;

record NoticeRequest(Category category, String title, String content, String author, Boolean isPinned, Status status) {
    private static final Set<String> FIELDS = Set.of("category", "categoryLabel", "title", "content", "author", "isPinned", "status");
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

    static final class Invalid extends RuntimeException {
        final String field;

        Invalid(String field) {
            this.field = field;
        }
    }

    static NoticeRequest parse(byte[] json, boolean creating) {
        var body = JSON.readTree(json);
        if (!body.isObject() || !FIELDS.containsAll(body.propertyNames())) throw new Invalid(null);
        String title = text(body, "title", 200);
        String content = text(body, "content", 10_000);
        String author = body.has("author") ? text(body, "author", 50) : creating ? "운영팀" : null;
        Category category = body.has("category") ? category(body.get("category").asString(""))
                : creating ? Category.SERVICE : null;
        // Vue 편집 폼이 보낸 표시명은 대조만 하고 실제 응답은 분류 코드로 만든다.
        if (body.has("categoryLabel") && (category == null || !category.label.equals(body.get("categoryLabel").asString("")))) {
            throw new Invalid("categoryLabel");
        }
        Boolean pinned = body.has("isPinned") ? pin(body) : creating ? Boolean.FALSE : null;
        Status status = body.has("status") ? status(body.get("status").asString("")) : creating ? Status.DRAFT : null;
        return new NoticeRequest(category, title, content, author, pinned, status);
    }

    static Status parseStatus(byte[] json) {
        return status(singleField(json, "status").get("status").asString(""));
    }

    static boolean parsePin(byte[] json) {
        return pin(singleField(json, "isPinned"));
    }

    private static JsonNode singleField(byte[] json, String field) {
        var body = JSON.readTree(json);
        if (!body.isObject() || body.size() != 1 || !body.has(field)) throw new Invalid(field);
        return body;
    }

    private static Boolean pin(JsonNode body) {
        if (!body.path("isPinned").isBoolean()) throw new Invalid("isPinned");
        return body.get("isPinned").asBoolean();
    }

    static Category category(String value) {
        try {
            return Category.valueOf(value);
        } catch (IllegalArgumentException invalid) {
            throw new Invalid("category");
        }
    }

    static Status status(String value) {
        try {
            return Status.valueOf(value);
        } catch (IllegalArgumentException invalid) {
            throw new Invalid("status");
        }
    }

    private static String text(JsonNode body, String field, int limit) {
        if (!body.path(field).isString()) throw new Invalid(field);
        String value = body.get(field).asString().strip();
        if (value.isEmpty() || value.codePointCount(0, value.length()) > limit
                || !StandardCharsets.UTF_8.newEncoder().canEncode(value)
                || value.codePoints().anyMatch(c -> Character.isISOControl(c)
                    && !(field.equals("content") && (c == '\n' || c == '\r' || c == '\t')))) {
            throw new Invalid(field);
        }
        return value;
    }
}

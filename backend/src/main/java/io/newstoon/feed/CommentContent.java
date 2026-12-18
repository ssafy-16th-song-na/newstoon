package io.newstoon.feed;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

final class CommentContent {
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

    private CommentContent() { }

    static Optional<String> parse(byte[] json) {
        try {
            var body = JSON.readTree(json);
            if (!body.isObject() || body.size() != 1 || !body.path("content").isString()) return Optional.empty();
            String text = body.get("content").asString();
            // 앞뒤의 개행도 한 줄 제한에 포함한다. 줄 구분자를 제거하기 전에 검사한다.
            if (text.codePoints().anyMatch(c -> Character.isISOControl(c) || c == 0x2028 || c == 0x2029)) {
                return Optional.empty();
            }
            int start = 0;
            int end = text.length();
            while (start < end && Character.isSpaceChar(text.charAt(start))) start++;
            while (end > start && Character.isSpaceChar(text.charAt(end - 1))) end--;
            String content = text.substring(start, end);
            if (content.codePointCount(0, content.length()) > 300
                    || !StandardCharsets.UTF_8.newEncoder().canEncode(content)
                    || content.codePoints().allMatch(c -> Character.isSpaceChar(c) || Character.getType(c) == Character.FORMAT)) {
                return Optional.empty();
            }
            return Optional.of(content);
        } catch (JacksonException invalid) {
            return Optional.empty();
        }
    }
}

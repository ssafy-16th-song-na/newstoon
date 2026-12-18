package io.newstoon.notice;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDateTime;

record Notice(String id, Category category, String title, String content, String author,
              @JsonProperty("isPinned") boolean isPinned, Status status, long views,
              LocalDateTime createdAt, LocalDateTime updatedAt) {
    enum Status { DRAFT, PUBLISHED }

    enum Category {
        SERVICE("서비스"), UPDATE("업데이트"), MAINTENANCE("점검"), POLICY("정책");

        final String label;

        Category(String label) {
            this.label = label;
        }
    }

    @JsonProperty("categoryLabel")
    public String categoryLabel() {
        return category.label;
    }
}

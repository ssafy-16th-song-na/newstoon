package io.newstoon.storyboard;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

public record StoryboardDocument(int schemaVersion, Request request, Storyboard storyboard, ImageSpec imageSpec) {
    public record Request(Source article, Style style, List<CharacterPreset> characters) { }

    public record Source(String sourceProvider, String articleId, String sourceRevision, String title,
                         String publisher, String author, String url, String publishedDate,
                         String language, License license, List<Evidence> evidence) { }

    public record License(String code, String url) { }

    public record Evidence(String evidenceId, String text) { }

    public record Style(String styleKey, String visualDirection, String dialogueTone) { }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CharacterPreset(String characterId, String displayName, String role, String appearance,
                                  String speechStyle, String referenceImageKey) { }

    public record Storyboard(String headline, World world, List<Cut> cuts) { }

    public record World(String setting, String time, String palette, List<String> recurringProps) { }

    public record Cut(int cutOrder, String beat, String shot, List<String> castIds, String action,
                      String keyVisual, Overlay overlay, List<String> evidenceIds) { }

    public record Overlay(String speakerId, String bubbleType, String captionText, String note) { }

    public record ImageSpec(int count, String format, String mimeType, int width, int height,
                            String aspectRatio, String colorSpace, int maxBytes) { }

    /** 자막과 날짜·수치·예외 조건을 대조할 때 번역 전 원문을 함께 제공한다. */
    public List<Evidence> evidenceFor(Cut cut) {
        return request.article().evidence().stream()
                .filter(e -> cut.evidenceIds().contains(e.evidenceId()))
                .toList();
    }
}

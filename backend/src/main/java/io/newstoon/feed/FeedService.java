package io.newstoon.feed;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.newstoon.feed.FeedMapper.Row;
import io.newstoon.image.PanelStore;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
public final class FeedService {
    record Page(List<Toon> items, int page, int size, long totalElements, boolean hasNext) { }

    record Toon(String id, String category, String title, String summary, String thumbnailUrl, Source source,
                @JsonInclude(JsonInclude.Include.NON_NULL) List<Cut> cuts) { }

    record Source(String sourceProvider, String title, String publisher, String author, String publishedDate,
                  String language, String url, License license, String adaptation) { }

    record License(String code, String url) { }

    record Cut(int cutOrder, String beat, String imageUrl, String altText, String bubbleType,
               String speakerName, String captionText, String note) { }

    private static final List<String> BEATS = List.of("SETUP", "DEVELOPMENT", "TURN", "RESOLUTION");
    private final FeedMapper mapper;
    private final PanelStore panels;

    FeedService(FeedMapper mapper, PanelStore panels) {
        this.mapper = mapper;
        this.panels = panels;
    }

    Page page(String category, int page, int size, Long bookmarkedBy) {
        // 등록 후 파일이 빠진 작품을 전체 건수와 페이지 경계에서도 제외한다.
        var visible = published(category, null, bookmarkedBy).toList();
        long offset = (long) page * size;
        var items = visible.stream().skip(offset).limit(size).map(rows -> response(rows, false)).toList();
        return new Page(items, page, size, visible.size(), offset + size < visible.size());
    }

    public boolean isPublished(long id) {
        return published("ALL", id, null).findAny().isPresent();
    }

    // 댓글·반응을 쓰는 트랜잭션에서 작품을 먼저 잠그고 공개 조건을 확인한다.
    boolean lockPublished(long id) {
        return mapper.lockToon(id).isPresent() && isPublished(id);
    }

    Optional<Toon> detail(long id) {
        return published("ALL", id, null).findFirst().map(rows -> response(rows, true));
    }

    private Stream<List<Row>> published(String category, Long id, Long bookmarkedBy) {
        var grouped = mapper.find(category, id, bookmarkedBy).stream()
                .collect(Collectors.groupingBy(Row::toonId, LinkedHashMap::new, Collectors.toList()));
        return grouped.values().stream().filter(rows ->
                panels.isComplete(rows.stream().map(Row::imageUrl).toList()));
    }

    private static Toon response(List<Row> rows, boolean detail) {
        Row first = rows.getFirst();
        var source = new Source(first.sourceProvider(), first.originalTitle(), first.publisher(), first.author(),
                first.publishedDate().toString(), first.sourceLang(), first.sourceUrl(),
                new License(first.licenseCode(), first.licenseUrl()), first.adaptation());
        List<Cut> cuts = detail ? rows.stream().map(row -> new Cut(row.cutOrder(), BEATS.get(row.cutOrder() - 1),
                row.imageUrl(), row.altText(), row.bubbleType(), row.speakerName(), row.captionText(), row.note()))
                .toList() : null;
        return new Toon(Long.toString(first.toonId()), first.category(), first.title(), first.summary(),
                first.imageUrl(), source, cuts);
    }
}

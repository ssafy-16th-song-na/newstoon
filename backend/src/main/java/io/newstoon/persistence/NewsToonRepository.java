package io.newstoon.persistence;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

@Repository
public class NewsToonRepository {
    private static final Pattern IMAGE = Pattern.compile("/images/toons/([A-Za-z0-9_-]+)/0([1-4])\\.jpg");
    private final NewsToonMapper mapper;

    NewsToonRepository(NewsToonMapper mapper) {
        this.mapper = mapper;
    }

    @Transactional
    public long save(NewsToon toon, List<NewsToonCut> cuts) {
        validateCuts(cuts);
        if (mapper.insert(toon) != 1) {
            throw new IllegalArgumentException("원문이 없거나 원문 공급원과 카테고리가 일치하지 않습니다.");
        }
        long toonId = mapper.findIdByArticle(toon.articleId()).orElseThrow();
        return insertCuts(toonId, cuts);
    }

    @Transactional
    long correct(NewsToon toon, List<NewsToonCut> cuts) {
        validateCuts(cuts);
        var previous = mapper.findIdByArticle(toon.articleId());
        if (previous.isEmpty()) {
            return save(toon, cuts);
        }
        if (mapper.correct(toon) != 1) {
            throw new IllegalStateException("기존 뉴스툰을 갱신하지 못했습니다.");
        }
        mapper.deleteCuts(previous.get());
        return insertCuts(previous.get(), cuts);
    }

    private long insertCuts(long toonId, List<NewsToonCut> cuts) {
        for (var cut : cuts) {
            mapper.insertCut(toonId, cut);
        }
        return toonId;
    }

    private static void validateCuts(List<NewsToonCut> cuts) {
        if (cuts == null || cuts.size() != 4) {
            throw new IllegalArgumentException("뉴스툰에는 네 컷이 필요합니다.");
        }
        String generation = null;
        for (var cut : cuts) {
            if (cut == null || cut.imageUrl() == null) {
                throw new IllegalArgumentException("네 컷 모두 이미지 경로가 필요합니다.");
            }
            var match = IMAGE.matcher(cut.imageUrl());
            if (!match.matches() || Integer.parseInt(match.group(2)) != cut.cutOrder()
                    || (generation != null && !generation.equals(match.group(1)))) {
                throw new IllegalArgumentException("같은 생성본의 컷 번호와 이미지 경로가 일치해야 합니다.");
            }
            generation = match.group(1);
        }
    }

    public boolean hasPublishedImages(String generationId) {
        return mapper.hasPublishedImages("/images/toons/" + generationId + "/");
    }

    public Optional<Long> findIdByArticle(long articleId) {
        return mapper.findIdByArticle(articleId);
    }

    public Optional<NewsToon> findById(long toonId) {
        return mapper.findById(toonId);
    }

    public List<NewsToonCut> findCuts(long toonId) {
        return mapper.findCuts(toonId);
    }
}

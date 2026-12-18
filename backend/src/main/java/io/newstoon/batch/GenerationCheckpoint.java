package io.newstoon.batch;

import io.newstoon.ai.AiUsage.Outcome;
import io.newstoon.ai.GmsRunGuard;
import io.newstoon.collection.ArticleDecision;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/** 공개 디렉터리와 배치 메타데이터에는 미완성 대본·컷을 두지 않는다. */
@Component
final class GenerationCheckpoint {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final JdbcTemplate db;

    GenerationCheckpoint(JdbcTemplate db) {
        this.db = db;
    }

    static final class Unavailable extends RuntimeException {
        Unavailable(String code) {
            super(code);
        }
    }

    record Saved(byte[] fingerprint, byte[] storyboard, List<byte[]> panels) {
        boolean matches(ArticleDecision decision) {
            return fingerprint == null || Arrays.equals(fingerprint, digest(decision));
        }
    }

    Saved load(String requestId, List<GmsRunGuard.Step> history, boolean gms) {
        var parts = new HashMap<Integer, byte[]>();
        db.query("SELECT part, payload FROM generation_checkpoint WHERE request_id = ?", row -> {
            parts.put(row.getInt(1), row.getBytes(2));
        }, requestId);
        // 응답 성공 직후 프로세스가 중단돼 자료가 누락된 경우에도 유료 요청을 되풀이하지 않는다.
        if (gms) {
            var expected = new HashSet<Integer>();
            for (var step : history) {
                if (step.outcome() == Outcome.SUCCESS) expected.add(step.cutNo() == null ? 0 : step.cutNo());
            }
            if (!history.isEmpty() || !parts.isEmpty()) expected.add(-1);
            if (!parts.keySet().equals(expected)) throw new Unavailable("CHECKPOINT_MISSING");
        }
        for (int i = -1; i < parts.size() - 1; i++) {
            if (!parts.containsKey(i)) throw new Unavailable("CHECKPOINT_MISSING");
        }
        var panels = new ArrayList<byte[]>();
        for (int i = 1; parts.containsKey(i); i++) panels.add(parts.get(i));
        return new Saved(parts.get(-1), parts.get(0), panels);
    }

    void select(String requestId, ArticleDecision decision) {
        save(requestId, -1, digest(decision));
    }

    private static byte[] digest(ArticleDecision decision) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(JSON.writeValueAsBytes(decision));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    void save(String requestId, int part, byte[] payload) {
        db.update("INSERT INTO generation_checkpoint(request_id, part, payload) VALUES (?, ?, ?)", requestId, part, payload);
    }

    void clear(String requestId) {
        db.update("DELETE FROM generation_checkpoint WHERE request_id = ?", requestId);
    }
}

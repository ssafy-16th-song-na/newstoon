package io.newstoon.seed;

import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

/** DemoSetup의 전용 DB 및 계정 생성 트랜잭션에서만 호출한다. */
final class DemoCommunity {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final String READER = "reader@example.org";
    private static final String SECOND = "demo-second@example.org";

    private DemoCommunity() { }

    static void install(JdbcTemplate db) {
        // 공지 수정·삭제와 읽음, 회원 상태 변경은 setup 재실행 시 보존한다.
        if (db.queryForObject("SELECT COUNT(*) FROM users WHERE email = ?", Integer.class, SECOND) != 0) return;
        var hash = db.queryForObject("SELECT password_hash FROM users WHERE email = ?", String.class, READER);
        db.update("""
                INSERT INTO users(email, nickname, password_hash, notice_opt_in, status) VALUES
                (?, '비교 독자', ?, TRUE, 'ACTIVE'),
                ('demo-quiet@example.org', '알림 끈 독자', ?, FALSE, 'ACTIVE'),
                ('demo-paused@example.org', '정지 독자', ?, TRUE, 'SUSPENDED')
                """, SECOND, hash, hash, hash);

        // 전날 발행분으로 구성해 실행 시간대와 무관하게 두 알림을 바로 보여 준다.
        var day = LocalDate.now(SEOUL).minusDays(1);
        var stories = db.queryForList("SELECT toon_id FROM newstoon ORDER BY toon_id LIMIT 2", Long.class);
        if (stories.size() != 2) throw new IllegalStateException("조간과 석간에 사용할 기사 두 편이 필요합니다.");
        for (int i = 0; i < 2; i++) {
            db.update("UPDATE newstoon SET created_at = ? WHERE toon_id = ?",
                    local(day.atTime(i == 0 ? 7 : 18, 0)), stories.get(i));
        }

        post(db, "POLICY", "기사 원문과 이용 조건 확인 방법",
                "릴스 마지막 장에서 출처와 원문 링크를 확인하세요. 기사를 공유할 때는 원문에 표시된 이용 조건을 먼저 확인해 주세요.",
                false, "PUBLISHED", day.minusDays(3).atTime(10, 0));
        post(db, "MAINTENANCE", "[시연] 정기 점검이 끝났어요",
                "저장함과 알림 목록을 다시 이용할 수 있어요. 목록이 비어 있다면 로그인한 계정을 확인한 뒤 새로고침해 주세요.",
                false, "PUBLISHED", day.minusDays(2).atTime(10, 0));
        post(db, "UPDATE", "궁금한 컷에서 AI에게 질문해 보세요",
                "릴스에서 궁금한 컷을 고르고 AI 질문 버튼을 누르세요. 답변 아래의 근거 문단에서 기사 내용을 확인할 수 있어요.",
                false, "PUBLISHED", day.minusDays(1).atTime(10, 0));
        post(db, "SERVICE", "조간과 석간은 언제 도착하나요?",
                "한국 시간 오전 7시와 오후 6시에 새 뉴스툰을 알림에서 확인할 수 있어요. 알림을 열면 해당 기사로 이동해요.",
                true, "PUBLISHED", day.atTime(19, 0));
        post(db, "SERVICE", "[시연] 마음에 드는 기사 저장하기",
                "로그인하고 릴스의 책갈피를 누르세요. 저장한 기사는 저장함에서 다시 볼 수 있어요.",
                false, "DRAFT", day.atTime(20, 0));

        // 기존 시연 DB를 업그레이드할 때 이미 읽은 항목과 다른 회원 기록은 건드리지 않는다.
        db.update("""
                INSERT INTO reader_notification_read(user_id, item_key)
                SELECT u.user_id, x.item_key FROM users u CROSS JOIN (
                    SELECT CONCAT('toon-', toon_id) AS item_key FROM newstoon WHERE toon_id NOT IN (?, ?)
                    UNION ALL
                    SELECT CONCAT('notice-', notice_id) FROM notice WHERE status = 'PUBLISHED' AND NOT is_pinned
                ) x WHERE u.email = ? AND NOT EXISTS (
                    SELECT 1 FROM reader_notification_read r WHERE r.user_id = u.user_id AND r.item_key = x.item_key
                )
                """, stories.get(0), stories.get(1), READER);
    }

    private static LocalDateTime local(LocalDateTime korea) {
        return korea.atZone(SEOUL).withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
    }

    private static void post(JdbcTemplate db, String category, String title, String text,
                             boolean pinned, String status, LocalDateTime korea) {
        var time = local(korea);
        db.update("""
                INSERT INTO notice(category, title, content, author, is_pinned, status, created_at, updated_at)
                VALUES (?, ?, ?, '뉴스툰 운영팀', ?, ?, ?, ?)
                """, category, title, text, pinned, status, time, time);
    }
}

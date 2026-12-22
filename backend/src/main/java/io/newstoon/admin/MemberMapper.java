package io.newstoon.admin;

import io.newstoon.persistence.UserMapper.Status;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Mapper
interface MemberMapper {
    record Member(String userId, String email, String nickname, String role, Status status,
                  LocalDateTime createdAt, String preferredStyleKey) { }

    // 비밀번호 해시와 토큰 버전은 관리자 응답용 조회에서도 읽지 않는다.
    String SELECT = "SELECT user_id, email, nickname, role, status, created_at, preferred_style_key FROM users ";
    // LIKE 패턴을 받지 않으므로 이메일의 %와 _도 일반 문자로 검색한다.
    String FILTER = """
            WHERE (CAST(#{role} AS VARCHAR) IS NULL OR role = #{role})
              AND (CAST(#{status} AS VARCHAR) IS NULL OR status = #{status})
              AND (#{q} = '' OR POSITION(LOWER(#{q}) IN LOWER(nickname)) > 0
                             OR POSITION(LOWER(#{q}) IN LOWER(email)) > 0)
            """;

    @Select("SELECT COUNT(*) FROM users " + FILTER)
    long count(String q, String role, Status status);

    @Select(SELECT + FILTER + " ORDER BY user_id DESC LIMIT #{size} OFFSET #{offset}")
    List<Member> list(String q, String role, Status status, int size, long offset);

    @Select(SELECT + "WHERE user_id = #{id}")
    Optional<Member> find(long id);

    @Select(SELECT + "WHERE user_id = #{id} FOR UPDATE")
    Optional<Member> lock(long id);

    @Update("""
            UPDATE users SET status = #{status}, auth_version = auth_version + 1
            WHERE user_id = #{id} AND role = 'USER' AND status <> #{status}
            """)
    int changeStatus(long id, Status status);
}

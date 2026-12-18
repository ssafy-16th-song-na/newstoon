package io.newstoon.persistence;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Optional;

@Mapper
public interface UserMapper {
    enum Status { ACTIVE, SUSPENDED }

    @Insert("""
            INSERT INTO users (email, password_hash, nickname)
            VALUES (#{email}, #{passwordHash}, #{nickname})
            """)
    int insert(@Param("email") String email, @Param("passwordHash") String passwordHash,
               @Param("nickname") String nickname);

    @Select("""
            SELECT user_id, email, password_hash, nickname, role, preferred_style_key, status, auth_version
            FROM users WHERE email = #{email}
            """)
    Optional<Account> findByEmail(String email);

    @Select("""
            SELECT user_id, email, nickname, role, preferred_style_key
            FROM users WHERE user_id = #{userId} AND status = 'ACTIVE' AND auth_version = #{authVersion}
            """)
    Optional<Profile> findActiveProfile(@Param("userId") long userId, @Param("authVersion") long authVersion);

    // JS에서 BIGINT 정밀도를 잃지 않도록 공개 ID는 문자열로 보낸다.
    record Profile(String userId, String email, String nickname, String role, String preferredStyleKey) { }

    record Account(long userId, String email, String passwordHash, String nickname, String role,
                   String preferredStyleKey, Status status, long authVersion) {
        public Profile profile() {
            return new Profile(Long.toString(userId), email, nickname, role, preferredStyleKey);
        }

        @Override
        public String toString() {
            return "Account[userId=" + userId + ", role=" + role + "]";
        }
    }
}

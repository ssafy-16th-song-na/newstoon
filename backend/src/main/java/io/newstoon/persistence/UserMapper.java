package io.newstoon.persistence;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Optional;

@Mapper
public interface UserMapper {
    @Insert("""
            INSERT INTO users (email, password_hash, nickname)
            VALUES (#{email}, #{passwordHash}, #{nickname})
            """)
    int insert(@Param("email") String email, @Param("passwordHash") String passwordHash,
               @Param("nickname") String nickname);

    @Select("""
            SELECT user_id, email, password_hash, nickname, role, preferred_style_key
            FROM users WHERE email = #{email}
            """)
    Optional<Account> findByEmail(String email);

    @Select("""
            SELECT user_id, email, nickname, role, preferred_style_key
            FROM users WHERE user_id = #{userId}
            """)
    Optional<Profile> findProfile(long userId);

    // JS에서 BIGINT 정밀도를 잃지 않도록 공개 ID는 문자열로 보낸다.
    record Profile(String userId, String email, String nickname, String role, String preferredStyleKey) { }

    record Account(long userId, String email, String passwordHash, String nickname, String role,
                   String preferredStyleKey) {
        public Profile profile() {
            return new Profile(Long.toString(userId), email, nickname, role, preferredStyleKey);
        }

        @Override
        public String toString() {
            return "Account[userId=" + userId + ", role=" + role + "]";
        }
    }
}

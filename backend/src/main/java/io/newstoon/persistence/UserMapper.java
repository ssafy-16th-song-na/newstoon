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

    record Account(long userId, String email, String passwordHash, String nickname, String role,
                   String preferredStyleKey) {
        @Override
        public String toString() {
            return "Account[userId=" + userId + ", role=" + role + "]";
        }
    }
}

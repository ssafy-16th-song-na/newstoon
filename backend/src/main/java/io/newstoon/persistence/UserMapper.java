package io.newstoon.persistence;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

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

    @Insert("""
            INSERT INTO users (email, password_hash, nickname, role)
            VALUES (#{email}, #{passwordHash}, #{nickname}, 'ADMIN')
            """)
    int insertAdmin(@Param("email") String email, @Param("passwordHash") String passwordHash,
                    @Param("nickname") String nickname);

    @Select("""
            SELECT user_id, email, password_hash, nickname, role, preferred_style_key, age_group, status, auth_version
            FROM users WHERE LOWER(email) = LOWER(#{email})
            """)
    Optional<Account> findByEmail(String email);

    @Select("""
            SELECT user_id, email, nickname, role, preferred_style_key, age_group
            FROM users WHERE user_id = #{userId} AND status = 'ACTIVE' AND auth_version = #{authVersion}
            """)
    Optional<Profile> findActiveProfile(@Param("userId") long userId, @Param("authVersion") long authVersion);

    @Update("""
            UPDATE users SET age_group = #{ageGroup,jdbcType=VARCHAR}
            WHERE user_id = #{userId} AND status = 'ACTIVE' AND auth_version = #{authVersion}
            """)
    int updateAgeGroup(@Param("userId") long userId, @Param("authVersion") long authVersion,
                       @Param("ageGroup") String ageGroup);

    // JS에서 BIGINT 정밀도를 잃지 않도록 공개 ID는 문자열로 보낸다.
    record Profile(String userId, String email, String nickname, String role, String preferredStyleKey,
                   String ageGroup) { }

    record Account(long userId, String email, String passwordHash, String nickname, String role,
                   String preferredStyleKey, String ageGroup, Status status, long authVersion) {
        public Profile profile() {
            return new Profile(Long.toString(userId), email, nickname, role, preferredStyleKey, ageGroup);
        }

        @Override
        public String toString() {
            return "Account[userId=" + userId + ", role=" + role + "]";
        }
    }
}

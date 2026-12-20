package io.newstoon.persistence;

import org.apache.ibatis.annotations.*;
import java.util.List;
import java.util.Optional;

@Mapper
public interface ReaderProfileMapper {
    record Info(String name, String nickname, String phone, String gender, String bio,
                String categories, boolean noticePushOptIn, boolean marketingEmailOptIn) { }
    record Comment(String id, String toonId, String toonTitle, String content, String createdAt) { }

    String OWNER = " WHERE user_id = #{id} AND auth_version = #{version} AND role = 'USER' AND status = 'ACTIVE'";

    @Select("""
            SELECT reader_name AS name, nickname, phone, gender, bio, preferred_categories AS categories,
                   notice_opt_in AS notice_push_opt_in, email_opt_in AS marketing_email_opt_in
            FROM users
            """ + OWNER)
    Optional<Info> read(@Param("id") long id, @Param("version") long version);

    @Update("""
            UPDATE users SET reader_name = #{p.name}, nickname = #{p.nickname}, phone = #{p.phone},
                gender = #{p.gender}, bio = #{p.bio}, preferred_categories = #{p.categories},
                notice_opt_in = #{p.noticePushOptIn}, email_opt_in = #{p.marketingEmailOptIn}
            """ + OWNER)
    int save(@Param("id") long id, @Param("version") long version, @Param("p") Info info);

    @Select("SELECT password_hash FROM users" + OWNER + " FOR UPDATE")
    Optional<String> lockPassword(@Param("id") long id, @Param("version") long version);

    @Update("UPDATE users SET password_hash = #{hash}, auth_version = auth_version + 1" + OWNER)
    int change(@Param("id") long id, @Param("version") long version, @Param("hash") String hash);

    @Delete("DELETE FROM users" + OWNER)
    int withdraw(@Param("id") long id, @Param("version") long version);

    @Select("SELECT toon_id FROM user_like WHERE user_id = #{id} ORDER BY like_id DESC")
    List<String> likes(long id);

    @Select("""
            SELECT c.comment_id AS id, c.toon_id, n.title AS toon_title, c.content, c.created_at
            FROM toon_comment c JOIN newstoon n ON n.toon_id = c.toon_id
            WHERE c.user_id = #{id} ORDER BY c.comment_id DESC
            """)
    List<Comment> comments(long id);
}

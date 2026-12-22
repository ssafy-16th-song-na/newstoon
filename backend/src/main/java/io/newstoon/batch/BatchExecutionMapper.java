package io.newstoon.batch;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
interface BatchExecutionMapper {
    // 같은 JobInstance의 재실행도 개별 행이다. Job 종류에 관계없이 전체 실행을 먼저 페이징한다.
    String FROM = """
            FROM BATCH_JOB_EXECUTION e
            JOIN BATCH_JOB_INSTANCE i ON i.JOB_INSTANCE_ID = e.JOB_INSTANCE_ID
            WHERE (CAST(#{jobName} AS VARCHAR) IS NULL OR i.JOB_NAME = #{jobName})
              AND (CAST(#{status} AS VARCHAR) IS NULL OR e.STATUS = #{status})
            """;

    @Select("SELECT EXISTS (SELECT 1 FROM BATCH_JOB_EXECUTION WHERE JOB_EXECUTION_ID = #{id})")
    boolean exists(long id);

    @Select("""
            SELECT MAX(e.JOB_EXECUTION_ID) FROM BATCH_JOB_EXECUTION e
            JOIN BATCH_JOB_INSTANCE i ON i.JOB_INSTANCE_ID = e.JOB_INSTANCE_ID
            WHERE i.JOB_NAME = #{name} AND e.STATUS IN ('STARTING', 'STARTED', 'STOPPING')
            """)
    Long running(String name);

    @Select("""
            SELECT MAX(p.JOB_EXECUTION_ID) FROM BATCH_JOB_EXECUTION_PARAMS p
            JOIN BATCH_JOB_EXECUTION e ON e.JOB_EXECUTION_ID = p.JOB_EXECUTION_ID
            JOIN BATCH_JOB_INSTANCE i ON i.JOB_INSTANCE_ID = e.JOB_INSTANCE_ID
            WHERE i.JOB_NAME = #{job} AND p.PARAMETER_NAME = #{name} AND p.PARAMETER_VALUE = #{value}
            """)
    Long find(String job, String name, String value);

    @Select("SELECT COUNT(*) " + FROM)
    long count(@Param("jobName") String jobName, @Param("status") String status);

    @Select("SELECT e.JOB_EXECUTION_ID " + FROM + " ORDER BY e.JOB_EXECUTION_ID DESC LIMIT #{size} OFFSET #{offset}")
    List<Long> ids(@Param("jobName") String jobName, @Param("status") String status,
                   @Param("size") int size, @Param("offset") long offset);
}

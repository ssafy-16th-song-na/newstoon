package io.newstoon.batch;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.BatchStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;

@RestController
@RequestMapping("/api/admin/batch/executions")
final class BatchExecutionController {
    private static final Logger log = LoggerFactory.getLogger(BatchExecutionController.class);
    private final BatchExecutionQuery query;

    BatchExecutionController(BatchExecutionQuery query) {
        this.query = query;
    }

    record ErrorBody(String code, String message, String field) { }

    @GetMapping
    ResponseEntity<?> list(@RequestParam MultiValueMap<String, String> params) {
        long page = number(one(params, "page", "0"));
        if (page < 0 || page > Integer.MAX_VALUE) {
            return invalid("page", "페이지는 0 이상의 정수로 지정해 주세요.");
        }
        long size = number(one(params, "size", "20"));
        if (size < 1 || size > 50) {
            return invalid("size", "페이지 크기는 1~50으로 지정해 주세요.");
        }
        String name = one(params, "jobName", null);
        if (name != null && !name.matches("[A-Za-z0-9_.-]{1,100}")) {
            return invalid("jobName", "작업 이름을 확인해 주세요.");
        }
        String status = one(params, "status", null);
        if (status != null && Arrays.stream(BatchStatus.values()).noneMatch(s -> s.name().equals(status))) {
            return invalid("status", "Spring Batch 실행 상태를 확인해 주세요.");
        }
        return ResponseEntity.ok(query.page((int) page, (int) size, name, status));
    }

    @GetMapping("/{executionId}")
    ResponseEntity<?> detail(@PathVariable String executionId) {
        long id = number(executionId);
        if (id < 1) {
            return invalid("executionId", "실행 ID는 양의 정수여야 합니다.");
        }
        var result = query.detail(id);
        if (result.isEmpty()) {
            return ResponseEntity.status(404).body(new ErrorBody(
                    "EXECUTION_NOT_FOUND", "배치 실행을 찾을 수 없습니다.", null));
        }
        return ResponseEntity.ok(result.get());
    }

    private static String one(MultiValueMap<String, String> params, String key, String fallback) {
        var values = params.get(key);
        return values == null ? fallback : values.size() == 1 ? values.getFirst() : "";
    }

    private static long number(String value) {
        if (!value.matches("0|[1-9][0-9]{0,18}")) return -1;
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException overflow) {
            return -1;
        }
    }

    private static ResponseEntity<ErrorBody> invalid(String field, String message) {
        return ResponseEntity.badRequest().body(new ErrorBody("INVALID_PARAMETER", message, field));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorBody> failed(Exception error) {
        log.error("배치 이력 조회 실패 type={}", error.getClass().getSimpleName());
        return ResponseEntity.internalServerError().body(
                new ErrorBody("INTERNAL_ERROR", "배치 실행 이력을 불러오지 못했습니다.", null));
    }
}

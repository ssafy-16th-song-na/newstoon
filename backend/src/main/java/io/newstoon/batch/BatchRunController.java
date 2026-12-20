package io.newstoon.batch;

import io.newstoon.ai.GenerationPolicy.Mode;
import io.newstoon.batch.BatchLaunchService.Receipt;
import io.newstoon.batch.NewsToonCreateJob.Provider;
import org.springframework.batch.core.job.JobExecutionException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/batch")
final class BatchRunController {
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    private final BatchLaunchService launches;
    private final NewsToonCreateJob job;

    BatchRunController(BatchLaunchService launches, NewsToonCreateJob job) {
        this.launches = launches;
        this.job = job;
    }

    record ErrorBody(String code, String executionId) { }
    record Options(boolean gmsEnabled) { }

    @GetMapping("/options")
    Options options() {
        return new Options(job.gmsEnabled());
    }

    @PostMapping(value = "/run", consumes = "application/json")
    ResponseEntity<Receipt> run(@RequestBody byte[] json,
                               @RequestHeader(value = "Idempotency-Key", required = false) String key)
            throws JobExecutionException {
        var body = parse(json, Set.of("provider", "mode"));
        var provider = Provider.valueOf(body.path("provider").asString(""));
        return accepted(launches.start(provider, mode(body), LocalDate.now(ZoneId.of("Asia/Seoul")), requestKey(key)));
    }

    @PostMapping(value = "/statistics", consumes = "application/json")
    ResponseEntity<Receipt> aggregate(@RequestBody byte[] json,
                                      @RequestHeader(value = "Idempotency-Key", required = false) String key)
            throws JobExecutionException {
        var value = parse(json, Set.of("date")).path("date").asString("");
        if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}") || value.startsWith("0000")) {
            throw new IllegalArgumentException();
        }
        return accepted(launches.aggregate(LocalDate.parse(value), requestKey(key)));
    }

    private static String requestKey(String key) {
        if (key == null) return null;
        var uuid = UUID.fromString(key);
        if (!uuid.toString().equalsIgnoreCase(key)) throw new IllegalArgumentException();
        return uuid.toString();
    }

    @PostMapping(value = "/executions/{executionId}/retry", consumes = "application/json")
    ResponseEntity<Receipt> retry(@PathVariable String executionId, @RequestBody byte[] json)
            throws JobExecutionException {
        var body = parse(json, Set.of("mode", "confirmNotSent"));
        if (!executionId.matches("[1-9][0-9]{0,18}")
                || body.has("confirmNotSent") && !body.get("confirmNotSent").isBoolean()) {
            throw new IllegalArgumentException();
        }
        return accepted(launches.retry(Long.parseLong(executionId), mode(body), body.path("confirmNotSent").asBoolean(false)));
    }

    private static JsonNode parse(byte[] json, Set<String> fields) {
        var body = JSON.readTree(json);
        if (!body.isObject() || !fields.containsAll(body.propertyNames())) throw new IllegalArgumentException();
        return body;
    }

    private static Mode mode(JsonNode body) {
        if (!body.has("mode")) return Mode.MOCK;
        var mode = Mode.valueOf(body.get("mode").asString(""));
        if (mode == Mode.LOCAL) throw new IllegalArgumentException();
        return mode;
    }

    private static ResponseEntity<Receipt> accepted(Receipt receipt) {
        return ResponseEntity.accepted().location(URI.create("/api/admin/batch/executions/" + receipt.executionId()))
                .body(receipt);
    }

    @ExceptionHandler({IllegalArgumentException.class, DateTimeParseException.class,
            HttpMessageNotReadableException.class, JacksonException.class})
    ResponseEntity<ErrorBody> invalid() {
        return ResponseEntity.badRequest().body(new ErrorBody("INVALID_PARAMETER", null));
    }

    @ExceptionHandler(BatchLaunchService.Rejected.class)
    ResponseEntity<ErrorBody> rejected(BatchLaunchService.Rejected error) {
        return ResponseEntity.status("EXECUTION_NOT_FOUND".equals(error.getMessage()) ? 404 : 409)
                .body(new ErrorBody(error.getMessage(), error.executionId == null ? null : error.executionId.toString()));
    }
}

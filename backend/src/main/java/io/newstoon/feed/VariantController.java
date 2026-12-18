package io.newstoon.feed;

import io.newstoon.feed.FeedController.ErrorBody;
import io.newstoon.image.PanelException;
import io.newstoon.persistence.UserMapper.Profile;
import io.newstoon.storyboard.StoryboardException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Set;

import static io.newstoon.feed.VariantException.invalid;

@RestController
final class VariantController {
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    private static final Set<String> QUERY = Set.of("styleKey", "characterIds");
    private static final Set<String> BODY = Set.of("styleKey", "characterIds", "customPrompt");
    private final VariantService service;
    private final VariantStore store;

    VariantController(VariantService service, VariantStore store) {
        this.service = service;
        this.store = store;
    }

    @GetMapping("/api/styles")
    VariantStyles.Catalog styles() {
        return service.catalog();
    }

    @GetMapping("/api/toons/{toonId}/variants")
    VariantStore.View find(@PathVariable String toonId, HttpServletRequest request,
                           @RequestParam MultiValueMap<String, String> query) {
        if (!QUERY.containsAll(query.keySet()) || query.getOrDefault("styleKey", List.of()).size() != 1) {
            throw invalid("styleKey");
        }
        return service.find(id(toonId, request), query.getFirst("styleKey"), query.get("characterIds"));
    }

    @PostMapping(value = "/api/toons/{toonId}/variants", consumes = "application/json")
    ResponseEntity<VariantStore.View> create(@PathVariable String toonId, HttpServletRequest request,
                                              @AuthenticationPrincipal Profile user, @RequestBody byte[] body) {
        long id = id(toonId, request);
        if (body.length > 4096 || request.getQueryString() != null) throw invalid("body");
        JsonNode input;
        try {
            input = JSON.readTree(body);
        } catch (JacksonException e) {
            throw invalid("body");
        }
        if (!input.isObject() || !BODY.containsAll(input.propertyNames()) || !input.path("styleKey").isString()) {
            throw invalid("styleKey");
        }
        List<String> ids = null;
        if (input.has("characterIds")) {
            var values = input.get("characterIds");
            if (!values.isArray() || !values.valueStream().allMatch(JsonNode::isString)) throw invalid("characterIds");
            ids = values.valueStream().map(JsonNode::asString).toList();
        }
        if (input.has("customPrompt") && !input.get("customPrompt").isString()) throw invalid("customPrompt");
        String prompt = input.has("customPrompt") ? input.get("customPrompt").asString() : null;
        var result = service.create(id, Long.parseLong(user.userId()), input.get("styleKey").asString(), ids, prompt);
        return ResponseEntity.status(result.cached() ? 200 : 201).cacheControl(CacheControl.noStore()).body(result);
    }

    @GetMapping("/images/variants/{generationId:[a-f0-9-]+}/{name:0[1-4][.]jpg}")
    ResponseEntity<byte[]> image(@PathVariable String generationId, @PathVariable String name,
                                 @AuthenticationPrincipal Profile user) {
        var bytes = store.image(generationId, name, user == null ? null : Long.parseLong(user.userId()));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_JPEG).body(bytes);
    }

    private long id(String value, HttpServletRequest request) {
        if (request.getRequestURI().contains(";") || !value.matches("[1-9][0-9]{0,18}")) throw invalid("toonId");
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            throw invalid("toonId");
        }
    }

    @ExceptionHandler(VariantException.class)
    ResponseEntity<ErrorBody> failure(VariantException error) {
        return ResponseEntity.status(error.status).body(new ErrorBody(error.code, error.getMessage(), error.field));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorBody> malformed() {
        return failure(invalid("body"));
    }

    @ExceptionHandler({StoryboardException.class, PanelException.class})
    ResponseEntity<ErrorBody> failedGeneration() {
        return failure(VariantException.failed());
    }
}

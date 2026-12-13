package io.newstoon;

import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SchemaRegistryConfig;
import com.networknt.schema.SpecificationVersion;
import com.networknt.schema.path.NodePath;
import com.networknt.schema.path.PathType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FeedContractTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static Schema contract;

    @BeforeAll
    static void loadContract() throws IOException {
        var config = SchemaRegistryConfig.builder().formatAssertionsEnabled(true).build();
        var registry = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12,
                builder -> builder.schemaRegistryConfig(config));
        contract = registry.getSchema(read("feed.schema"));
    }

    private static ObjectNode read(String file) throws IOException {
        try (InputStream in = FeedContractTest.class.getResourceAsStream("/contracts/" + file + ".json")) {
            return (ObjectNode) JSON.readTree(Objects.requireNonNull(in, file));
        }
    }

    private static Schema responseSchema(String type) {
        return contract.getSubSchema(new NodePath(PathType.JSON_POINTER).append("$defs").append(type));
    }

    @ParameterizedTest
    @CsvSource({
            "page, feed", "page, feed-empty",
            "detail, policy-briefing", "detail, global-voices",
            "error, invalid-parameter", "error, toon-not-found"
    })
    void examplesMatchTheirResponseType(String type, String file) throws IOException {
        ObjectNode example = read("examples/" + file);
        var errors = responseSchema(type).validate(example);
        assertTrue(errors.isEmpty(), errors::toString);
        assertTrue(contract.validate(example).isEmpty(), file);
    }

    @Test
    void cardsMatchPublishedDetails() throws IOException {
        JsonNode cards = read("examples/feed").get("items");
        assertEquals(2, cards.size());
        int index = 0;
        for (String file : new String[]{"policy-briefing", "global-voices"}) {
            ObjectNode detail = read("examples/" + file);
            JsonNode cuts = detail.remove("cuts");
            assertEquals(detail, cards.get(index++));
            assertEquals(detail.get("thumbnailUrl"), cuts.get(0).get("imageUrl"));
        }
    }

    @Test
    void rejectsIncompleteOrOutOfOrderCuts() throws IOException {
        Schema schema = responseSchema("detail");
        ObjectNode detail = read("examples/policy-briefing");
        var cuts = detail.withArray("cuts");
        ObjectNode first = (ObjectNode) cuts.get(0);
        first.put("cutOrder", 2);
        assertFalse(schema.validate(detail).isEmpty());
        first.put("cutOrder", 1);
        cuts.remove(3);
        assertFalse(schema.validate(detail).isEmpty());
    }

    @Test
    void rejectsMissingAuthorOrIncorrectLicenseForGlobalVoices() throws IOException {
        Schema schema = responseSchema("detail");
        ObjectNode detail = read("examples/global-voices");
        ObjectNode source = detail.withObject("source");
        var author = source.remove("author");
        source.putNull("author");
        assertFalse(schema.validate(detail).isEmpty());
        source.set("author", author);
        source.withObject("license").put("code", "KOGL_1");
        assertFalse(schema.validate(detail).isEmpty());
    }
}

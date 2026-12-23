package io.newstoon.storyboard;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.util.Objects;

import static io.newstoon.storyboard.StoryboardException.Reason.*;
import static org.junit.jupiter.api.Assertions.*;

class StoryboardContractTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final StoryboardContract CONTRACT = new StoryboardContract();
    private StoryboardDocument.Request request;
    private ObjectNode board;
    private ArrayNode cuts;

    @BeforeEach
    void setup() throws IOException {
        loadSample("product-passport");
    }

    private void loadSample(String name) throws IOException {
        try (var in = getClass().getResourceAsStream("/comic-generation/examples/" + name + ".json")) {
            var sample = JSON.readTree(Objects.requireNonNull(in));
            request = JSON.treeToValue(sample.get("request"), StoryboardDocument.Request.class);
            board = (ObjectNode) sample.get("storyboard");
            cuts = (ArrayNode) board.get("cuts");
        }
    }

    @Test
    void acceptsMultipleSourcesForOneCutAndKeepsTheOriginalPlanPeriod() {
        var doc = CONTRACT.parse(request, board.toString());
        var evidence = doc.evidenceFor(doc.storyboard().cuts().getLast());
        assertEquals(2, evidence.size());
        assertTrue(evidence.getFirst().text().contains("2027~2036년"));
        assertEquals("F3", evidence.getLast().evidenceId());
    }

    @ParameterizedTest
    @EnumSource(ComicDuo.class)
    void repeatsDuoDesignsInFourIndependentImageRequests(ComicDuo duo) {
        var style = CONTRACT.styles().stream().filter(s -> s.styleKey().equals(duo.name())).findFirst().orElseThrow();
        var cast = duo.characterIds().stream().map(id -> CONTRACT.characters().stream()
                .filter(c -> c.characterId().equals(id)).findFirst().orElseThrow()).toList();
        var selected = new StoryboardDocument.Request(request.article(), style, cast);
        var reader = cast.stream().filter(c -> c.role().equals("READER")).findFirst().orElseThrow();
        var guide = cast.stream().filter(c -> c.role().equals("GUIDE")).findFirst().orElseThrow();
        var template = board.toString().replace("BAMI", reader.characterId())
                .replace("YEONDU", guide.characterId())
                .replace("밤이가", reader.displayName() + " 역할의 독자가")
                .replace("연두가", guide.displayName() + " 역할의 안내자가")
                .replace("다람쥐", reader.displayName());
        var prompts = new PanelPrompts().build(CONTRACT.parse(selected, template));
        assertEquals(4, prompts.size());
        for (int i = 0; i < prompts.size(); i++) {
            String prompt = prompts.get(i);
            assertTrue(prompt.contains(style.visualDirection()));
            assertTrue(prompt.contains(reader.appearance()));
            assertEquals(i > 0, prompt.contains(guide.appearance()));
            if (i > 0) assertTrue(prompt.indexOf(cast.getFirst().appearance()) < prompt.indexOf(cast.getLast().appearance()));
            assertFalse(prompt.contains("{{"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "{}", "not json", "```json\n{}\n```"})
    void rejectsNonStoryboardResponses(String text) {
        assertEquals(INVALID_RESPONSE, assertThrows(StoryboardException.class, () -> CONTRACT.parse(request, text)).reason());
    }

    @Test
    void rejectsExtraJsonOrModelSuppliedMetadata() {
        assertEquals(INVALID_RESPONSE, assertThrows(StoryboardException.class,
                () -> CONTRACT.parse(request, board + "{}")).reason());
        board.put("sourceUrl", "https://example.org/");
        rejected(INVALID_RESPONSE);
    }

    @Test
    void rejectsThreeOrFiveCuts() {
        var last = cuts.remove(3);
        rejected(INVALID_RESPONSE);
        cuts.add(last).add(last);
        rejected(INVALID_RESPONSE);
    }

    @Test
    void checksBothCutOrderAndBeatAtEachPosition() {
        cut(0).put("cutOrder", 2);
        rejected(INVALID_RESPONSE);
        cut(0).put("cutOrder", 1).put("beat", "TURN");
        rejected(INVALID_RESPONSE);
    }

    @Test
    void castMustBeSelectedAndSpeakerMustBeVisibleInTheSameCut() {
        cut(0).putArray("castIds").add("BAMI").add("UNKNOWN");
        rejected(INVALID_CAST);
        cut(0).putArray("castIds").add("BAMI");
        overlay(0).put("speakerId", "YEONDU");
        rejected(INVALID_SPEAKER);
        overlay(0).put("bubbleType", "THOUGHT");
        rejected(INVALID_SPEAKER);
    }

    @Test
    void dialogueRequiresASpeakerAndNarrationForbidsOne() {
        overlay(0).putNull("speakerId");
        rejected(INVALID_RESPONSE);
        overlay(0).put("bubbleType", "NARRATION").put("speakerId", "BAMI");
        rejected(INVALID_RESPONSE);
    }

    @Test
    void rejectsEmptyRepeatedAndUnknownEvidence() {
        var ids = cut(1).putArray("evidenceIds");
        rejected(INVALID_RESPONSE);
        ids.add("F2").add("F2");
        rejected(INVALID_RESPONSE);
        ids.add("F404");
        ids.remove(1);
        rejected(UNKNOWN_EVIDENCE);
    }

    @Test
    void checksTheCitedEvidenceInsteadOfSearchingTheEntireArticleForNumbers() {
        overlay(1).put("note", "2027년 도입");
        rejected(UNSUPPORTED_NUMBER);
        overlay(1).putNull("note");
        overlay(3).put("note", "2027~2037 순환경제 기본계획");
        rejected(UNSUPPORTED_NUMBER);
        overlay(3).putNull("note");
        board.put("headline", "도입률 99% 달성");
        rejected(UNSUPPORTED_NUMBER);
    }

    @Test
    void rejectsChangedDateAndAmountUnitsEvenWhenDigitsExist() throws IOException {
        loadSample("onnuri");
        overlay(1).put("captionText", "10월 12일부터 할인!");
        rejected(UNSUPPORTED_NUMBER);
        overlay(1).put("captionText", "12월 10일부터 할인!");
        overlay(2).put("captionText", "최대 100원까지 구매");
        rejected(UNSUPPORTED_NUMBER);
        overlay(2).put("captionText", "최대 100만원까지 구매");
        assertDoesNotThrow(() -> CONTRACT.parse(request, board.toString()));
    }

    @Test
    void rejectsUntranslatedDialogueAndOversizedOverlayText() {
        overlay(0).put("captionText", "How long will it last?");
        rejected(INVALID_RESPONSE);
        overlay(0).put("captionText", "가".repeat(49));
        rejected(INVALID_RESPONSE);
        overlay(0).put("captionText", "가".repeat(48)).put("note", "나".repeat(37));
        rejected(INVALID_RESPONSE);
        overlay(0).put("note", "나".repeat(36));
        assertDoesNotThrow(() -> CONTRACT.parse(request, board.toString()));
    }

    private ObjectNode cut(int index) {
        return (ObjectNode) cuts.get(index);
    }

    private ObjectNode overlay(int index) {
        return (ObjectNode) cut(index).get("overlay");
    }

    private void rejected(StoryboardException.Reason reason) {
        assertEquals(reason, assertThrows(StoryboardException.class,
                () -> CONTRACT.parse(request, board.toString())).reason());
    }
}

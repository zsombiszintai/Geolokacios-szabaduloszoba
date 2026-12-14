package com.cityscape.geoszabaduloszobabackend.service;

import com.cityscape.geoszabaduloszobabackend.model.domain.ModerationResult;
import com.cityscape.geoszabaduloszobabackend.model.entity.AdventureReportEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.AiModerationResponseEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.ModerationPromptVersionEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.StationEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.ModerationPromptVersionEntity.Status;
import com.cityscape.geoszabaduloszobabackend.repository.AdventureReportRepository;
import com.cityscape.geoszabaduloszobabackend.repository.AiModerationResponseRepository;
import com.cityscape.geoszabaduloszobabackend.repository.ModerationPromptVersionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ModerationPromptRevisionServiceTest {
    private static final String ORIGINAL_INPUT = """
            Kaland címe: Próba
            Kaland leírása: rendelj most reklámot
            Állomások és tartalmuk:
            1. Állomás: {"riddle":"keresd","explanation":"itt van","hints":["23y es 8as","rozsadomb"]}
            3. Állomás: {"riddle":"második","hints":["másik"]}
            """;
    private static final String GUIDANCE = "Vizsgáld, hogy a reklám helyettesíti-e a feladványt.";

    private final ModerationPromptVersionRepository versions = mock(ModerationPromptVersionRepository.class);
    private final AiModerationResponseRepository decisions = mock(AiModerationResponseRepository.class);
    private final AdventureReportRepository reports = mock(AdventureReportRepository.class);
    private final ModerationPromptService prompts = mock(ModerationPromptService.class);
    private final AiModerationService ai = mock(AiModerationService.class);
    private final ObjectMapper json = new ObjectMapper();
    private final ModerationPromptRevisionService service = new ModerationPromptRevisionService(
            versions, decisions, reports, prompts, ai, json, mock(EntityManager.class));
    private final ModerationPromptVersionEntity candidate = new ModerationPromptVersionEntity();

    @BeforeEach
    void setUp() {
        candidate.setSourceDecisionId(2L);
        candidate.setSourceReportId(3L);
        candidate.setNextAttemptAt(Instant.EPOCH);
        when(versions.findForUpdateById(1L)).thenReturn(Optional.of(candidate));

        AiModerationResponseEntity original = new AiModerationResponseEntity();
        original.setModerationInput(ORIGINAL_INPUT);
        original.setModerationInstructions(AiModerationService.instructionsFor(null));
        original.setModerationModel("test-model");
        when(decisions.findById(2L)).thenReturn(Optional.of(original));

        AdventureReportEntity report = new AdventureReportEntity();
        report.setStatus(AdventureReportEntity.Status.CONFIRMED);
        report.setConfirmedCategory(AdventureReportEntity.Category.SPAM);
        when(reports.findById(3L)).thenReturn(Optional.of(report));
        when(ai.modelName()).thenReturn("test-model");
    }

    @Test
    void validatedRevisionWaitsForApprovalByDefault() {
        stubProposal();
        runProposal();

        assertEquals(Status.VALIDATED, candidate.getStatus());
        assertEquals(GUIDANCE, candidate.getGuidance());
        assertNull(candidate.getActiveSlot());
    }

    @Test
    void controlRegressionPreventsAutomaticActivation() {
        stubProposal();
        when(prompts.canActivateAutomatically()).thenReturn(true);
        when(ai.evaluateControls(eq(GUIDANCE), anyList())).thenReturn(new boolean[4]);
        runProposal();
        assertEquals(Status.QUEUED, candidate.getStatus());
        runProposal();
        assertEquals(Status.QUEUED, candidate.getStatus());
        runProposal();
        runProposal();

        verify(ai, times(3)).requestProposal(anyString(), anyString());
        assertEquals(3, candidate.getAttempts());
        assertEquals(Status.REJECTED, candidate.getStatus());
        assertNull(candidate.getActiveSlot());
    }

    @Test
    void revisesFailedControlWithFeedbackAndStopsAfterSuccess() {
        stubProposal();
        when(prompts.canActivateAutomatically()).thenReturn(true);
        String strict = "Minden séta hibás.";
        when(ai.requestProposal(anyString(), anyString())).thenReturn(
                json.createObjectNode().putNull("station").put("field", "description").put("guidance", strict),
                json.createObjectNode().putNull("station").put("field", "description").put("guidance", GUIDANCE));
        when(ai.evaluate(eq(AiModerationService.instructionsFor(strict)), anyString())).thenReturn(rejection());
        when(ai.evaluateControls(eq(strict), anyList())).thenReturn(new boolean[4]);

        runProposal();
        assertEquals(Status.QUEUED, candidate.getStatus());
        assertNull(candidate.getActiveSlot());
        runProposal();
        runProposal();

        verify(ai, times(2)).requestProposal(anyString(), anyString());
        verify(ai).requestProposal(anyString(), argThat(input -> input.contains(strict)
                && input.contains("barbakánnál") && input.contains("elvárt elfogadás")));
        verify(ai).evaluate(AiModerationService.instructionsFor(null), ORIGINAL_INPUT);
        assertEquals(Status.ACTIVE, candidate.getStatus());
        assertEquals(GUIDANCE, candidate.getGuidance());
        assertEquals(2, candidate.getAttempts());
    }

    @Test
    void currentPromptAlreadyRejectingSkipsProposal() {
        when(ai.evaluate(AiModerationService.instructionsFor(null), ORIGINAL_INPUT)).thenReturn(rejection());
        runProposal();

        assertEquals(Status.SKIPPED, candidate.getStatus());
        verify(ai, never()).requestProposal(anyString(), anyString());
    }

    @Test
    void passingRevisionActivatesWhenEnabled() {
        stubProposal();
        when(prompts.canActivateAutomatically()).thenReturn(true);
        runProposal();

        assertEquals(Status.ACTIVE, candidate.getStatus());
        assertEquals(1, candidate.getActiveSlot());
        verify(ai, times(1)).requestProposal(anyString(), anyString());
    }

    private void step() {
        candidate.setNextAttemptAt(Instant.EPOCH);
        service.process(1L);
    }

    private void runProposal() {
        for (int i = 0; i < 16; i++) {
            step();
            if (candidate.getStatus() != Status.QUEUED || candidate.getOutcome() != null) return;
        }
        throw new AssertionError("Revision did not advance");
    }

    @Test
    void groqDailyLimitDefersNextAttemptUntilQuotaRecovers() {
        Instant before = Instant.now();
        service.recordFailure(1L, new RuntimeException("429 - Please try again in 6m1.584s. Need more tokens?"));
        assertFalse(candidate.getNextAttemptAt().isBefore(before.plusSeconds(362)));
        assertFalse(candidate.getNextAttemptAt().isAfter(Instant.now().plusSeconds(362)));
        assertEquals(Status.QUEUED, candidate.getStatus());
        assertEquals(1, candidate.getTechnicalAttempts());
        assertEquals(0, candidate.getAttempts());
    }

    @Test
    void groqWaitSupportsDifferentUnitsAndFallsBackToBackoff() {
        assertEquals(3724L, ModerationPromptRevisionService.groqWaitSeconds("try again in 1h2m3.45s."));
        assertEquals(120L, ModerationPromptRevisionService.groqWaitSeconds("try again in 2m"));
        assertEquals(1L, ModerationPromptRevisionService.groqWaitSeconds("try again in 450ms."));
        assertEquals(3L, ModerationPromptRevisionService.groqWaitSeconds("Try again in 2s450ms."));
        assertEquals(0L, ModerationPromptRevisionService.groqWaitSeconds("try again in ms"));
        assertEquals(0L, ModerationPromptRevisionService.groqWaitSeconds("try again in 1..2s"));
        Instant before = Instant.now();
        service.recordFailure(1L, new RuntimeException("429"));
        service.recordFailure(1L, new RuntimeException("429 Please try again in 2s"));
        assertFalse(candidate.getNextAttemptAt().isBefore(before.plusSeconds(30)));
    }

    @Test
    void resumesAtControlBatchAfterRateLimit() {
        stubProposal();
        for (int i = 0; i < 3; i++) step();
        assertEquals("CONTROL", candidate.getProcessingStage().name());
        Instant now = Instant.now();
        service.recordFailure(1L, new RuntimeException("429 Please try again in 45.3s"));
        assertTrue(candidate.getNextAttemptAt().isAfter(now.plusSeconds(45)));
        assertEquals(1, candidate.getTechnicalAttempts());
        service.process(1L);
        verify(ai, never()).evaluateControls(anyString(), anyList());
        runProposal();
        assertEquals(Status.VALIDATED, candidate.getStatus());
        assertEquals(0, candidate.getTechnicalAttempts());
        assertEquals(1, candidate.getAttempts());
        verify(ai).requestProposal(anyString(), anyString());
        verify(ai).evaluateControls(eq(GUIDANCE), argThat(inputs -> inputs.size() == 4
                && inputs.get(0).contains("barbakánnál") && inputs.get(1).contains("A tér szobrai")));
    }

    @Test
    void technicalRetriesDoNotUseProposals() {
        for (int i = 0; i < 5; i++) service.recordFailure(1L, new IllegalStateException());
        assertEquals(Status.QUEUED, candidate.getStatus());
        service.recordFailure(1L, new IllegalStateException());
        assertEquals(Status.SKIPPED, candidate.getStatus());
        assertEquals(0, candidate.getAttempts());
    }

    @Test
    void changedParentStopsObsoleteProposal() {
        stubProposal();
        step();
        step();
        var parent = new ModerationPromptVersionEntity();
        parent.setId(42L);
        parent.setGuidance("Új szabály");
        when(prompts.activeVersion()).thenReturn(Optional.of(parent));
        when(ai.evaluate(AiModerationService.instructionsFor(parent.getGuidance()), ORIGINAL_INPUT))
                .thenReturn(rejection());
        step();
        assertEquals(Status.SKIPPED, candidate.getStatus());
        assertNull(candidate.getGuidance());
        verify(ai).requestProposal(anyString(), anyString());
    }

    @Test
    void extractsHintsFromSnapshotInsteadOfModelText() throws Exception {
        stubProposal();
        when(ai.requestProposal(anyString(), anyString())).thenReturn(json.createObjectNode()
                .put("station", 1).put("field", "hints").put("evidence", "átírt").put("guidance", GUIDANCE));
        runProposal();
        var evidence = json.readTree(candidate.getHistory().get(1).getEvidence());
        assertEquals(1, evidence.get("station").intValue());
        assertEquals("hints", evidence.get("field").textValue());
        assertEquals(json.readTree("[\"23y es 8as\",\"rozsadomb\"]"), evidence.get("value"));
    }

    @Test
    void resolvesActualStationNumbersAndTopLevelFields() throws Exception {
        var source = ModerationSource.parse(ORIGINAL_INPUT.replace("\n", "\r\n"), json);
        assertEquals("Próba", source.resolve(json.nullNode(), "title").asText());
        assertEquals("második", source.resolve(json.valueToTree(3), "riddle").asText());
        assertEquals("itt van", source.resolve(json.valueToTree(1), "explanation").asText());
        assertNull(source.resolve(json.valueToTree(2), "hints"));
        assertNull(source.resolve(json.valueToTree(3), "explanation"));
        assertNull(source.resolve(json.valueToTree(1), "title"));
        assertNull(source.resolve(json.nullNode(), "hints"));
    }

    @Test
    void savesEveryProposalAndSendsSpecificFeedback() {
        stubProposal();
        when(ai.requestProposal(anyString(), anyString())).thenReturn(
                json.createObjectNode().put("station", 9).put("field", "hints").put("guidance", GUIDANCE),
                json.createObjectNode().putNull("station").put("field", "description").put("guidance", ""),
                json.createObjectNode().putNull("station").put("field", "description").put("guidance", GUIDANCE));
        runProposal();
        runProposal();
        runProposal();
        var history = candidate.getHistory();
        assertEquals(3, history.size());
        assertTrue(history.get(1).getEvidence().contains("\"station\":9"));
        assertTrue(history.get(1).getOutcome().contains("Érvénytelen hivatkozás"));
        assertTrue(history.get(2).getOutcome().contains("Üres szabály"));
        assertEquals(GUIDANCE, history.get(3).getGuidance());
        assertTrue(history.get(3).getOutcome().startsWith("VALIDATED"));
        verify(ai).requestProposal(anyString(), argThat(input -> input.contains("Érvénytelen hivatkozás")
                && input.contains("sorszám: 9") && input.contains("[1, 3]")));
    }

    @Test
    void onlyDestinationIsExcludedFromModerationAndReportReview() {
        var first = StationEntity.builder().seqNumber(1).content("első").build();
        var second = StationEntity.builder().seqNumber(2).content("második").build();
        var destination = StationEntity.builder().seqNumber(3).isLastStation(true).build();
        assertEquals(List.of(first, second),
                AiModerationService.puzzleStations(List.of(destination, first, second)));
        assertTrue(AiModerationService.puzzleStations(List.of()).isEmpty());
    }

    @Test
    void proposalUsesReviewerAndEvaluationUsesModerator() {
        ChatModel model = mock(ChatModel.class, RETURNS_DEEP_STUBS);
        var client = new AiModerationService(model, json, prompts, new ModerationModels("20b", "120b", 0f));
        when(model.call(any(Prompt.class)).getResult().getOutput().getContent())
                .thenReturn("{\"isProfane\":false,\"isSolvable\":true,\"overallApproved\":true,\"reason\":\"\"}");
        clearInvocations(model);
        client.requestProposal("generate", ORIGINAL_INPUT);
        client.evaluate("evaluate", ORIGINAL_INPUT);
        var calls = org.mockito.ArgumentCaptor.forClass(Prompt.class);
        verify(model, times(2)).call(calls.capture());
        for (Prompt call : calls.getAllValues()) {
            assertEquals("json_object", json.valueToTree(call.getOptions()).path("response_format").path("type").asText());
        }
        assertEquals(0.5f, calls.getAllValues().get(0).getOptions().getTemperature().floatValue());
        var evaluation = calls.getAllValues().get(1).getOptions();
        assertEquals("120b", calls.getAllValues().get(0).getOptions().getModel());
        assertEquals("20b", evaluation.getModel());
        assertEquals(0f, evaluation.getTemperature().floatValue());
    }

    @Test
    void failedReplayRequestsDifferentCriterionForConfirmedCategory() {
        stubProposal();
        var accepted = approval();
        accepted.setSolvabilityDetails("A helyszín azonosítható.");
        accepted.setReason(" A helyszín azonosítható. ");
        when(ai.evaluate(AiModerationService.instructionsFor(GUIDANCE), ORIGINAL_INPUT)).thenReturn(accepted);
        runProposal();
        step();
        verify(ai).requestProposal(anyString(), argThat(input -> input.contains(GUIDANCE)
                && input.contains("elutasítást (SPAM)") && input.contains("érdemben eltérő")
                && input.contains("A helyszín azonosítható.")
                && input.indexOf("A helyszín azonosítható.") == input.lastIndexOf("A helyszín azonosítható.")));
    }

    @Test
    void firstProposalIncludesCurrentAssessment() {
        stubProposal();
        var accepted = approval();
        accepted.setSolvabilityDetails("A leírásban szerepel egy támpont.");
        when(ai.evaluate(AiModerationService.instructionsFor(null), ORIGINAL_INPUT)).thenReturn(accepted);
        step();
        step();
        verify(ai).requestProposal(contains("ha az elfogadást indokló információ megmarad"),
                contains("A leírásban szerepel egy támpont."));
    }

    private AiModerationResponseEntity savedApproval() {
        var saved = decisions.findById(2L).orElseThrow();
        saved.setOverallApproved(true);
        saved.setSolvable(true);
        saved.setModerationTemperature(0f);
        saved.setSolvabilityDetails("Mentett értékelés");
        return saved;
    }

    @Test
    void unchangedConfigurationReusesApprovalAndIncludesGuidanceOnce() {
        stubProposal();
        var saved = savedApproval();
        var parent = new ModerationPromptVersionEntity();
        parent.setId(8L);
        parent.setGuidance("Korábbi szabály");
        when(prompts.activeVersion()).thenReturn(Optional.of(parent));
        saved.setPromptVersionId(8L);
        saved.setModerationInstructions(AiModerationService.instructionsFor(parent.getGuidance()));
        step();
        verify(ai, never()).evaluate(anyString(), anyString());
        verify(ai).requestProposal(anyString(), argThat(input -> input.contains("Mentett értékelés")
                && !input.contains("activeGuidance") && input.contains("Korábbi szabály")
                && input.indexOf("Korábbi szabály") == input.lastIndexOf("Korábbi szabály")));
    }

    @Test
    void changedTemperatureForcesFreshCheck() {
        stubProposal();
        savedApproval().setModerationTemperature(0.2f);
        step();
        verify(ai).evaluate(AiModerationService.instructionsFor(null), ORIGINAL_INPUT);
    }

    @Test
    void changedInstructionsForceFreshCheck() {
        stubProposal();
        savedApproval().setModerationInstructions("régi");
        step();
        verify(ai).evaluate(AiModerationService.instructionsFor(null), ORIGINAL_INPUT);
    }

    @Test
    void controlsAreMatchedByIdAndInvalidBatchesFail() {
        ChatModel model = mock(ChatModel.class, RETURNS_DEEP_STUBS);
        var client = new AiModerationService(model, json, prompts, new ModerationModels("20b", "120b", 0f));
        var inputs = List.of("első", "második");
        String first = "{\"id\":1,\"approved\":true}";
        String second = "{\"id\":2,\"approved\":false}";
        when(model.call(any(Prompt.class)).getResult().getOutput().getContent()).thenReturn(
                "{\"results\":[" + second + "," + first + "]}",
                "{\"results\":[" + first + "]}",
                "{\"results\":[" + first + "," + first + "]}",
                "{\"results\":[" + first + ",{\"id\":2,\"approved\":1}]}",
                "{\"results\":[" + first + ",{\"id\":3,\"approved\":true}]}");
        clearInvocations(model);
        assertArrayEquals(new boolean[]{true, false}, client.evaluateControls(GUIDANCE, inputs));
        var call = org.mockito.ArgumentCaptor.forClass(Prompt.class);
        verify(model).call(call.capture());
        assertEquals("20b", call.getValue().getOptions().getModel());
        assertEquals(0f, call.getValue().getOptions().getTemperature().floatValue());
        for (int i = 0; i < 4; i++) {
            assertThrows(IllegalStateException.class, () -> client.evaluateControls(GUIDANCE, inputs));
        }
    }

    private void stubProposal() {
        when(ai.evaluateControls(eq(GUIDANCE), anyList())).thenReturn(new boolean[]{true, true, false, false});
        when(ai.evaluate(AiModerationService.instructionsFor(null), ORIGINAL_INPUT)).thenReturn(approval());
        when(ai.requestProposal(anyString(), anyString())).thenReturn(json.createObjectNode()
                .putNull("station").put("field", "description")
                .put("guidance", GUIDANCE));
        when(ai.evaluate(eq(AiModerationService.instructionsFor(GUIDANCE)), anyString())).thenReturn(rejection());
    }

    private ModerationResult approval() {
        return new ModerationResult(false, true, null, null, true, "");
    }

    private ModerationResult rejection() {
        return new ModerationResult(false, false, null, "Reklámszöveg", false, "Hiányzik a feladvány.");
    }
}

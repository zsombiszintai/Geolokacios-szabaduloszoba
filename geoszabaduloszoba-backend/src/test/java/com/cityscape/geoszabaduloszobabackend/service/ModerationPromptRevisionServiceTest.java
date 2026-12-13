package com.cityscape.geoszabaduloszobabackend.service;

import com.cityscape.geoszabaduloszobabackend.model.domain.ModerationResult;
import com.cityscape.geoszabaduloszobabackend.model.entity.AdventureReportEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.AiModerationResponseEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.ModerationPromptVersionEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.ModerationPromptVersionEntity.Status;
import com.cityscape.geoszabaduloszobabackend.repository.AdventureReportRepository;
import com.cityscape.geoszabaduloszobabackend.repository.AiModerationResponseRepository;
import com.cityscape.geoszabaduloszobabackend.repository.ModerationPromptVersionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ModerationPromptRevisionServiceTest {
    private static final String ORIGINAL_INPUT = "Kaland leírása: rendelj most reklámot";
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
        service.process(1L);

        assertEquals(Status.VALIDATED, candidate.getStatus());
        assertEquals(GUIDANCE, candidate.getGuidance());
        assertNull(candidate.getActiveSlot());
    }

    @Test
    void controlRegressionPreventsAutomaticActivation() {
        stubProposal();
        when(prompts.canActivateAutomatically()).thenReturn(true);
        when(ai.evaluate(eq(AiModerationService.instructionsFor(GUIDANCE)), contains("barbakánnál")))
                .thenReturn(rejection());
        service.process(1L);
        assertEquals(Status.QUEUED, candidate.getStatus());
        service.process(1L);
        assertEquals(Status.QUEUED, candidate.getStatus());
        service.process(1L);
        service.process(1L);

        verify(ai, times(3)).requestJson(anyString(), anyString());
        assertEquals(3, candidate.getAttempts());
        assertEquals(Status.REJECTED, candidate.getStatus());
        assertNull(candidate.getActiveSlot());
    }

    @Test
    void revisesFailedControlWithFeedbackAndStopsAfterSuccess() {
        stubProposal();
        when(prompts.canActivateAutomatically()).thenReturn(true);
        String strict = "Minden séta hibás.";
        when(ai.requestJson(anyString(), anyString())).thenReturn(
                json.createObjectNode().put("evidence", "rendelj most").put("guidance", strict),
                json.createObjectNode().put("evidence", "rendelj most").put("guidance", GUIDANCE));
        when(ai.evaluate(eq(AiModerationService.instructionsFor(strict)), anyString())).thenReturn(rejection());

        service.process(1L);
        assertEquals(Status.QUEUED, candidate.getStatus());
        assertNull(candidate.getActiveSlot());
        service.process(1L);
        service.process(1L);

        verify(ai, times(2)).requestJson(anyString(), anyString());
        verify(ai).requestJson(anyString(), argThat(input -> input.contains(strict)
                && input.contains("barbakánnál") && input.contains("elvárt elfogadás")));
        verify(ai).evaluate(AiModerationService.instructionsFor(null), ORIGINAL_INPUT);
        assertEquals(Status.ACTIVE, candidate.getStatus());
        assertEquals(GUIDANCE, candidate.getGuidance());
        assertEquals(2, candidate.getAttempts());
    }

    @Test
    void originalPromptMustReproduceTheFalseApproval() {
        when(ai.evaluate(AiModerationService.instructionsFor(null), ORIGINAL_INPUT)).thenReturn(rejection());
        service.process(1L);

        assertEquals(Status.SKIPPED, candidate.getStatus());
        verify(ai, never()).requestJson(anyString(), anyString());
    }

    @Test
    void passingRevisionActivatesWhenEnabled() {
        stubProposal();
        when(prompts.canActivateAutomatically()).thenReturn(true);
        service.process(1L);

        assertEquals(Status.ACTIVE, candidate.getStatus());
        assertEquals(1, candidate.getActiveSlot());
        verify(ai, times(1)).requestJson(anyString(), anyString());
    }

    private void stubProposal() {
        when(ai.evaluate(AiModerationService.instructionsFor(null), ORIGINAL_INPUT)).thenReturn(approval());
        when(ai.requestJson(anyString(), anyString())).thenReturn(json.createObjectNode()
                .put("evidence", "rendelj most")
                .put("guidance", GUIDANCE));
        when(ai.evaluate(eq(AiModerationService.instructionsFor(GUIDANCE)), anyString()))
                .thenAnswer(call -> {
                    String input = call.getArgument(1);
                    return input.contains("barbakánnál") || input.contains("A tér szobrai") ? approval() : rejection();
                });
    }

    private ModerationResult approval() {
        return new ModerationResult(false, true, null, null, true, "");
    }

    private ModerationResult rejection() {
        return new ModerationResult(false, false, null, "Reklámszöveg", false, "Hiányzik a feladvány.");
    }
}

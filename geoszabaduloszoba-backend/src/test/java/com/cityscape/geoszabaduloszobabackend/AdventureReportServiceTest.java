package com.cityscape.geoszabaduloszobabackend;

import com.cityscape.geoszabaduloszobabackend.model.entity.AdventureEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.AdventureReportEntity;
import com.cityscape.geoszabaduloszobabackend.repository.AdventureReportRepository;
import com.cityscape.geoszabaduloszobabackend.repository.AdventureRepository;
import com.cityscape.geoszabaduloszobabackend.repository.ModerationResponseRepository;
import com.cityscape.geoszabaduloszobabackend.repository.StationRepository;
import com.cityscape.geoszabaduloszobabackend.service.AdventureReportService;
import com.cityscape.geoszabaduloszobabackend.service.UserService;
import com.cityscape.geoszabaduloszobabackend.service.ModerationPromptService;
import com.cityscape.geoszabaduloszobabackend.service.ModerationModels;
import com.cityscape.geoszabaduloszobabackend.service.NotificationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AdventureReportServiceTest {
    private final AdventureReportRepository reports = mock(AdventureReportRepository.class);
    private final AdventureRepository adventures = mock(AdventureRepository.class);
    private final ModerationResponseRepository reasons = mock(ModerationResponseRepository.class);
    private final ChatModel model = mock(ChatModel.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final AdventureReportService service = new AdventureReportService(reports,
            mock(StationRepository.class), reasons, mock(UserService.class), adventures, model, new ObjectMapper(),
            mock(ModerationPromptService.class), notifications, new ModerationModels("20b", "120b", 0f));
    private final AdventureReportEntity report = new AdventureReportEntity();
    private final AdventureEntity adventure = new AdventureEntity();

    @BeforeEach
    void setUp() {
        adventure.setId(5L);
        adventure.setStatus("PUBLIC");
        report.setCategory(AdventureReportEntity.Category.OTHER);
        report.setNextAttemptAt(Instant.EPOCH);
        when(adventures.findAdventureById(5L)).thenReturn(Optional.of(adventure));
        when(reports.findForUpdateByIdAndAdventureId(1L, 5L)).thenReturn(Optional.of(report));
    }

    @Test
    void confirmedReportRejectsAdventureAndRecordsFixedPromptCategory() {
        reply("""
                {"confirmed":true,"category":"SPAM","reason":"A leiras reklam."}
                """);

        service.review(5L, 1L);

        assertEquals("REJECTED", adventure.getStatus());
        var call = org.mockito.ArgumentCaptor.forClass(Prompt.class);
        verify(model).call(call.capture());
        assertEquals("120b", call.getValue().getOptions().getModel());
        assertEquals(0f, call.getValue().getOptions().getTemperature().floatValue());
        assertEquals(AdventureReportEntity.Status.CONFIRMED, report.getStatus());
        assertEquals(AdventureReportEntity.Category.OTHER, report.getCategory());
        assertEquals(AdventureReportEntity.Category.SPAM, report.getConfirmedCategory());
        assertNull(report.getOpenSlot());
        verify(notifications).notifyReportOutcome(report);
        verify(reasons).save(argThat(reason -> reason.getAdventure() == adventure
                && "A leiras reklam.".equals(reason.getReason())));
    }

    @Test
    void reportForPreviousRevisionDoesNotReachModel() {
        adventure.setContentUpdatedAt(report.getCreatedAt().plusSeconds(1));

        service.review(5L, 1L);

        assertEquals("PUBLIC", adventure.getStatus());
        assertEquals(AdventureReportEntity.Status.OBSOLETE, report.getStatus());
        verify(notifications).notifyReportOutcome(report);
        verifyNoInteractions(model, reasons);
    }

    @Test
    void dismissedReportNotifiesReporterAndLeavesAdventurePublic() {
        reply("""
                {"confirmed":false,"category":"OTHER","reason":""}
                """);

        service.review(5L, 1L);

        assertEquals("PUBLIC", adventure.getStatus());
        assertEquals(AdventureReportEntity.Status.DISMISSED, report.getStatus());
        verify(notifications).notifyReportOutcome(report);
        verifyNoInteractions(reasons);
    }

    @Test
    void malformedModelResponseLeavesAdventurePublicAndReportPending() {
        reply("""
                {"confirmed":true,"category":"SPAM"}
                """);

        assertThrows(IllegalStateException.class, () -> service.review(5L, 1L));

        assertEquals("PUBLIC", adventure.getStatus());
        assertEquals(AdventureReportEntity.Status.PENDING, report.getStatus());
        verifyNoInteractions(notifications);
        verifyNoInteractions(reasons);
    }

    private void reply(String json) {
        when(model.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(json)))));
    }
}

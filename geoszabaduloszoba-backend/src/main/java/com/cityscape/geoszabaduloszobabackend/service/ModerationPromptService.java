package com.cityscape.geoszabaduloszobabackend.service;

import com.cityscape.geoszabaduloszobabackend.model.entity.AdventureEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.AiModerationResponseEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.ModerationPromptVersionEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.ModerationPromptVersionEntity.Status;
import com.cityscape.geoszabaduloszobabackend.repository.AiModerationResponseRepository;
import com.cityscape.geoszabaduloszobabackend.repository.ModerationPromptVersionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.Optional;

@Service
@Slf4j
@RequiredArgsConstructor
public class ModerationPromptService {
    private final ModerationPromptVersionRepository versions;
    private final AiModerationResponseRepository decisions;

    @Value("${cityscape.moderation.approved-prompt-version:0}")
    private long approvedVersionId;

    @Value("${cityscape.moderation.auto-activate-prompt:false}")
    private boolean autoActivate;

    public Optional<ModerationPromptVersionEntity> activeVersion() {
        if (approvedVersionId == -1) {
            return Optional.empty();
        }
        if (approvedVersionId == 0) {
            return versions.findFirstByStatusOrderByIdDesc(Status.ACTIVE);
        }
        ModerationPromptVersionEntity approved = versions.findById(approvedVersionId)
                .filter(version -> version.getStatus() == Status.VALIDATED || version.getStatus() == Status.ACTIVE
                        || version.getStatus() == Status.SUPERSEDED)
                .orElseThrow(() -> new IllegalStateException("A beállított moderálási promptverzió nincs jóváhagyásra kész állapotban"));
        return Optional.of(approved);
    }

    boolean canActivateAutomatically() {
        return autoActivate && approvedVersionId == 0;
    }

    void queueRevision(AdventureEntity adventure, Long reportId, String input) {
        AiModerationResponseEntity decision = decisions.findFirstByAdventureIdOrderByIdDesc(adventure.getId()).orElse(null);
        if (decision == null || !decision.isOverallApproved()
                || decision.getModerationInstructions() == null || decision.getModerationModel() == null
                || !Objects.equals(decision.getContentUpdatedAt(), adventure.getContentUpdatedAt())
                || !input.equals(decision.getModerationInput())
                || versions.existsBySourceDecisionId(decision.getId())) {
            log.info("Promptjavítás nem indult: kalandId={}, jelentésId={}, ok=nincs új, azonos kalandváltozathoz tartozó naplózott jóváhagyás",
                    adventure.getId(), reportId);
            return;
        }

        ModerationPromptVersionEntity version = new ModerationPromptVersionEntity();
        version.setSourceDecisionId(decision.getId());
        version.setSourceReportId(reportId);
        versions.save(version);
        log.info("Promptjavítás sorba állítva: promptVerzió={}, kalandId={}, jelentésId={}, eredetiDöntésId={}",
                version.getId(), adventure.getId(), reportId, decision.getId());
    }
}

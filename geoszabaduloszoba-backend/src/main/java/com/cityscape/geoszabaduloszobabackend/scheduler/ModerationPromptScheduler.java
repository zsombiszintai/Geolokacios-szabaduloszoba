package com.cityscape.geoszabaduloszobabackend.scheduler;

import com.cityscape.geoszabaduloszobabackend.model.entity.ModerationPromptVersionEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.ModerationPromptVersionEntity.Status;
import com.cityscape.geoszabaduloszobabackend.repository.ModerationPromptVersionRepository;
import com.cityscape.geoszabaduloszobabackend.service.ModerationPromptRevisionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Slf4j
@Component
@RequiredArgsConstructor
public class ModerationPromptScheduler {
    private final ModerationPromptVersionRepository versions;
    private final ModerationPromptRevisionService revisions;

    @Scheduled(initialDelayString = "${cityscape.moderation.prompt-initial-delay-ms:10000}",
            fixedDelayString = "${cityscape.moderation.prompt-fixed-delay-ms:60000}")
    public void processNextRevision() {
        ModerationPromptVersionEntity next = versions.findFirstByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(
                Status.QUEUED, Instant.now()).orElse(null);
        if (next == null) {
            return;
        }
        try {
            revisions.process(next.getId());
        } catch (RuntimeException error) {
            log.warn("Ütemezett promptjavítás sikertelen: promptVerzió={}, hibatípus={}",
                    next.getId(), error.getClass().getSimpleName());
            revisions.recordFailure(next.getId());
        }
    }
}

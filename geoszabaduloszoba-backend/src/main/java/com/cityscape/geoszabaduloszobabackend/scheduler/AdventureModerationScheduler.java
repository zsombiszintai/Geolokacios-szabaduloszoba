package com.cityscape.geoszabaduloszobabackend.scheduler;

import com.cityscape.geoszabaduloszobabackend.model.domain.ModerationResult;
import com.cityscape.geoszabaduloszobabackend.model.domain.ModerationEvaluation;
import com.cityscape.geoszabaduloszobabackend.model.entity.AdventureEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.ModerationResponseEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.StationEntity;
import com.cityscape.geoszabaduloszobabackend.repository.AdventureRepository;
import com.cityscape.geoszabaduloszobabackend.repository.ModerationResponseRepository;
import com.cityscape.geoszabaduloszobabackend.repository.StationRepository;
import com.cityscape.geoszabaduloszobabackend.service.AdventureService;
import com.cityscape.geoszabaduloszobabackend.service.AiModerationService;
import com.cityscape.geoszabaduloszobabackend.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class AdventureModerationScheduler {

    private final AdventureRepository adventureRepository;
    private final StationRepository stationRepository;
    private final AiModerationService moderationService;
    private final ModerationResponseRepository moderationResponseRepository;
    private final AdventureService adventureService;
    private final NotificationService notificationService;

    private static final double MAX_STATION_DISTANCE_KM = 5.0;

    @Scheduled(initialDelay = 15000, fixedDelay = 50000)
    @Transactional
    public void processPendingAdventures() {
        List<AdventureEntity> pendingList = adventureRepository.findTop3ByStatusOrderByIdAsc("PENDING");

        if (pendingList.isEmpty()) {
            return;
        }

        log.info("{} db elbírálásra váró kaland feldolgozása kezdődik...", pendingList.size());

        for (AdventureEntity adventure : pendingList) {
            try {
                List<StationEntity> stations = stationRepository
                        .findAllByAdventureIdAndSeqNumberGreaterThanOrderBySeqNumberAsc(adventure.getId(), 0);

                boolean distanceOk = moderationService.checkStationDistances(stations, MAX_STATION_DISTANCE_KM);
                if (!distanceOk) {
                    adventure.setStatus("REJECTED");
                    adventureRepository.save(adventure);
                    log.info("Kaland elbírálva: kalandId={}, döntés=REJECTED, ok=túl nagy állomástávolság", adventure.getId());
                    continue;
                }

                ModerationEvaluation evaluation = moderationService.evaluateTextWithAi(adventure, stations);
                ModerationResult aiResponse = evaluation.result();
                adventureService.saveModeration(adventure.getId(), evaluation);

                if (!aiResponse.isOverallApproved()) {
                    adventure.setStatus("REJECTED");

                    String reason = (aiResponse.getReason() != null && !aiResponse.getReason().isBlank())
                            ? aiResponse.getReason()
                            : "A kaland nem felelt meg a moderációs elveknek.";

                    saveModerationReason(adventure, reason);
                } else {
                    adventure.setStatus("PUBLIC");
                    notificationService.notifyFirstAdventurePublication(adventure);
                }

                adventureRepository.save(adventure);
                log.info("Kaland elbírálva: kalandId={}, döntés={}, modell={}, promptVerzió={}, trágár={}, megfejthető={}",
                        adventure.getId(), adventure.getStatus(), evaluation.model(),
                        evaluation.promptVersionId() == null ? "beépített" : evaluation.promptVersionId(),
                        aiResponse.isProfane(), aiResponse.isSolvable());

                Thread.sleep(1000);

            } catch (Exception e) {
                log.error("Kaland elbírálása sikertelen: kalandId={}, hibatípus={}",
                        adventure.getId(), e.getClass().getSimpleName());
            }
        }
    }

    private void saveModerationReason(AdventureEntity adventure, String reason) {
        ModerationResponseEntity responseEntity = new ModerationResponseEntity();
        responseEntity.setAdventure(adventure);
        responseEntity.setReason(reason);
        responseEntity.setCreatedAt(LocalDateTime.now());
        moderationResponseRepository.save(responseEntity);
    }
}

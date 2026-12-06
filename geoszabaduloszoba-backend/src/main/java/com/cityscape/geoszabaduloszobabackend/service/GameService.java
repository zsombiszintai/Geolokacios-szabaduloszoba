package com.cityscape.geoszabaduloszobabackend.service;

import com.cityscape.geoszabaduloszobabackend.mapper.AbstractMapper;
import com.cityscape.geoszabaduloszobabackend.model.domain.GameUpdate;
import com.cityscape.geoszabaduloszobabackend.model.entity.*;
import com.cityscape.geoszabaduloszobabackend.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.mapstruct.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Slf4j
@Service
@Transactional
@RequiredArgsConstructor
public class GameService {
    private final UserService userService;

    private final AbandonedAdventureRepository abandonedRepository;
    private final CompletedAdventureRepository completedRepository;
    private final StationRepository stationRepository;
    private final UserRepository userRepository;
    private final AdventureRepository adventureRepository;
    private final GameServiceMapper gameServiceMapper;
    private final GameSaveSigner gameSaveSigner;

    public long version(AbandonedAdventureEntity session) {
        return session.getSaveVersion() == null ? 0 : session.getSaveVersion();
    }

    public String sign(AbandonedAdventureEntity session) {
        return gameSaveSigner.sign(String.format("game-save-v1|%s|%s|%s|%s|%s|%s|%s|%s|%s",
                session.getId(), session.getUser().getId(), session.getAdventure().getId(),
                version(session), session.getLastStationId(), session.getElapsedSec(),
                session.getDistanceTravelled(), session.getPoints(), session.isCompleted()));
    }

    @Transactional(readOnly = true)
    public AbandonedAdventureEntity getSession(Long sessionId) {
        String sub = userService.getCurrentUserId();
        var session = abandonedRepository.findById(sessionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "A mentett játékmenet nem található."));
        if (session.getUser() == null || !sub.equals(session.getUser().getKeycloakSub())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Ez a játékmenet nem hozzád tartozik.");
        }
        return session;
    }

    public AbandonedAdventureEntity updateActiveGame(GameUpdate dto) {
        var existing = getLockedSession(dto.sessionId(), userService.getCurrentUserId());
        if (existing.isCompleted()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A játékmenet már befejeződött.");
        }
        if (dto.requestId() != null && dto.requestId().equals(existing.getLastSaveRequestId())) {
            return existing;
        }
        applyProgress(existing, dto);
        return abandonedRepository.save(existing);
    }

    public int elapsedTime(AbandonedAdventureEntity session) {
        int saved = session.getElapsedSec() == null ? 0 : session.getElapsedSec();
        if (session.isCompleted() || Boolean.TRUE.equals(session.getClockPaused())) return saved;
        var origin = session.getClockStartedAt() == null ? session.getStartedAt() : session.getClockStartedAt();
        return (int) Math.min(Integer.MAX_VALUE, Math.max(saved, Duration.between(origin, LocalDateTime.now()).getSeconds()));
    }

    public AbandonedAdventureEntity resumeGame(Long sessionId, boolean fromCheckpoint) {
        var session = getLockedSession(sessionId, userService.getCurrentUserId());
        if (!session.isCompleted() && (fromCheckpoint || Boolean.TRUE.equals(session.getClockPaused()))) {
            int saved = session.getElapsedSec() == null ? 0 : session.getElapsedSec();
            session.setClockStartedAt(LocalDateTime.now().minusSeconds(saved));
            session.setClockPaused(false);
        }
        return session;
    }

    public AbandonedAdventureEntity pauseGame(GameUpdate dto) {
        var session = getLockedSession(dto.sessionId(), userService.getCurrentUserId());
        if (session.isCompleted() || (Boolean.TRUE.equals(session.getClockPaused())
                && dto.requestId() != null && dto.requestId().equals(session.getLastSaveRequestId()))) {
            return session;
        }
        applyProgress(session, dto);
        session.setClockPaused(true);
        return session;
    }

    public void finishGame(GameUpdate dto) {
        String keycloakSub = userService.getCurrentUserId();
        var existing = getLockedSession(dto.sessionId(), keycloakSub);

        if (existing.isCompleted()) {
            return;
        }

        var station = applyProgress(existing, dto);

        if (!station.isLastStation()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "A kaland csak az utolsó állomásnál fejezhető be."
            );
        }

        int earnedPoints = existing.getPoints() == null
                ? 0
                : existing.getPoints();

        if (earnedPoints < 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "A pontszám nem lehet negatív."
            );
        }

        completedRepository.save(
                gameServiceMapper.toCompleted(existing)
        );

        userRepository.addPoints(
                existing.getUser().getId(),
                earnedPoints
        );

        existing.setCompleted(true);
        abandonedRepository.save(existing);
    }

    private StationEntity applyProgress(AbandonedAdventureEntity session, GameUpdate update) {
        if (update.version() == null || update.signature() == null || update.requestId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Hiányos mentési adatok.");
        }
        if (update.version() != version(session) || !MessageDigest.isEqual(
                sign(session).getBytes(StandardCharsets.UTF_8),
                update.signature().getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A mentés alapjául szolgáló verzió megváltozott.");
        }

        int elapsed = elapsedTime(session);
        if (update.distanceInMeters() == null || !Double.isFinite(update.distanceInMeters())
                || update.distanceInMeters() < 0 || update.advances() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Érvénytelen játékállapot.");
        }

        var station = validateStation(session, session.getLastStationId());
        int points = session.getPoints() == null ? 0 : session.getPoints();
        for (var advance : update.advances()) {
            if (advance == null || !station.getId().equals(advance.stationId()) || station.isLastStation()
                    || advance.hintsUsed() < 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Érvénytelen állomáslépés.");
            }
            points += advance.compassUsed() ? 0 : Math.max(1, 4 - advance.hintsUsed());
            station = stationRepository.findByAdventureIdAndSeqNumber(
                    session.getAdventure().getId(), station.getSeqNumber() + 1
            ).orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "A következő állomás hiányzik."));
        }

        session.setLastStationId(station.getId());
        session.setPoints(points);
        session.setElapsedSec(elapsed);
        session.setDistanceTravelled(update.distanceInMeters());
        session.setSaveVersion(version(session) + 1);
        session.setLastSaveRequestId(update.requestId());
        return station;
    }

    private AbandonedAdventureEntity getLockedSession(
            Long sessionId,
            String keycloakSub
    ) {
        if (sessionId == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Hiányzó sessionazonosító."
            );
        }

        abandonedRepository.lockSession(sessionId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Session nem található."
                ));

        var existing = abandonedRepository.findById(sessionId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Session nem található."
                ));

        if (existing.getUser() == null
                || !keycloakSub.equals(existing.getUser().getKeycloakSub())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Ez a játékmenet nem hozzád tartozik."
            );
        }

        return existing;
    }

    private StationEntity validateStation(
            AbandonedAdventureEntity session,
            Long stationId
    ) {
        if (stationId == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Hiányzó állomásazonosító."
            );
        }

        var station = stationRepository.findById(stationId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Állomás nem található."
                ));

        if (station.getSeqNumber() < 1 || !station.getAdventure().getId()
                .equals(session.getAdventure().getId())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Az állomás nem ehhez a kalandhoz tartozik."
            );
        }

        return station;
    }

    public Long startGame(Long adventureId) {
        String keycloakSub = userService.getCurrentUserId();
        var user = userRepository.findByKeycloakSub(keycloakSub)
                .orElseThrow(() -> new RuntimeException("Felhasználó nem található"));

        var adventure = adventureRepository.findById(adventureId)
                .orElseThrow(() -> new RuntimeException("Kaland nem található"));

        var firstStation = stationRepository.findByAdventureIdAndSeqNumber(adventureId, 1)
                .orElseThrow(() -> new RuntimeException("Nincsenek állomások"));

        var abandoned = gameServiceMapper.buildAbandoned(user, adventure, firstStation.getId());
        return abandonedRepository.save(abandoned).getId();
    }

    @Mapper(config = AbstractMapper.class, imports = {LocalDateTime.class, LocalDate.class})
    public interface GameServiceMapper {

        @Mappings({
                @Mapping(target = "id", ignore = true),
                @Mapping(target = "user", source = "user"),
                @Mapping(target = "adventure", source = "adventure"),
                @Mapping(target = "lastStationId", source = "firstStationId"),
                @Mapping(target = "startedAt", expression = "java(LocalDateTime.now())"),
                @Mapping(target = "clockStartedAt", ignore = true),
                @Mapping(target = "clockPaused", ignore = true),
                @Mapping(target = "distanceTravelled", constant = "0.0"),
                @Mapping(target = "elapsedSec", constant = "0"),
                @Mapping(target = "points", constant = "0"),
                @Mapping(target = "saveVersion", ignore = true),
                @Mapping(target = "lastSaveRequestId", ignore = true),
                @Mapping(target = "completed", constant = "false")
        })
        AbandonedAdventureEntity buildAbandoned(UserEntity user, AdventureEntity adventure, Long firstStationId);

        @Mappings({
                @Mapping(target = "id", ignore = true),
                @Mapping(target = "durationSec", source = "elapsedSec"),
                @Mapping(target = "points", source = "points"),
                @Mapping(target = "completedAt", expression = "java(LocalDate.now())")
        })
        CompletedAdventureEntity toCompleted(AbandonedAdventureEntity abandoned);
    }
}

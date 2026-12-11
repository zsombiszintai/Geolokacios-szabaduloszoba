package com.cityscape.geoszabaduloszobabackend.service;

import com.cityscape.geoszabaduloszobabackend.model.domain.*;
import com.cityscape.geoszabaduloszobabackend.model.entity.AdventureEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.AiModerationResponseEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.StationEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.UserEntity;
import com.cityscape.geoszabaduloszobabackend.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AdventureService{

    private final AdventureRepository adventureRepository;
    private final AdventurePageStatisticsRepository adventurePageStatisticsRepository;
    private final StationRepository stationRepository;
    private final UserService userService;
    private final StationService stationService;
    private final AbandonedAdventureRepository abandonedRepository;
    private final ReviewRepository reviewRepository;
    private final KeycloakAdminService keycloakAdminService;
    private final AvatarStorageService avatarStorageService;
    private final AiModerationResponseRepository moderationRepository;
    private final NotificationService notificationService;


    @Transactional
    public void saveModeration(
            Long adventureId,
            ModerationEvaluation evaluation
    ) {
        AdventureEntity adventure = adventureRepository.findById(adventureId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Kaland nem található."
                ));

        AiModerationResponseEntity entity =
                new AiModerationResponseEntity();
        ModerationResult result = evaluation.result();

        entity.setAdventure(adventure);
        entity.setProfane(result.isProfane());
        entity.setSolvable(result.isSolvable());
        entity.setProfanityDetails(result.getProfanityDetails());
        entity.setSolvabilityDetails(result.getSolvabilityDetails());
        entity.setOverallApproved(result.isOverallApproved());
        entity.setReason(result.getReason());
        entity.setPromptVersionId(evaluation.promptVersionId());
        entity.setContentUpdatedAt(adventure.getContentUpdatedAt());
        entity.setModerationModel(evaluation.model());
        entity.setModerationInstructions(evaluation.instructions());
        entity.setModerationInput(evaluation.input());

        moderationRepository.save(entity);
    }

    public List<AbandonedAdventure> getAllAbandonedByUser() {
        String sub = userService.getCurrentUserId();
        return abandonedRepository.findAllByUserKeycloakSub(sub).stream()
                .filter(session -> !session.isCompleted())
                .map(session -> new AbandonedAdventure(session,
                        stationRepository.findById(session.getLastStationId())
                                .map(StationEntity::getSeqNumber).filter(sequence -> sequence > 0).orElse(1)))
                .toList();
    }

    @Transactional
    public List<CreatedAdventure> getMyAdventures() {
        UserEntity creator = userService.getOrCreateCurrentUser();
        List<AdventureEntity> adventures = adventureRepository.findAllByCreator(creator);
        if (adventures.isEmpty()) return List.of();
        List<Long> ids = adventures.stream().map(AdventureEntity::getId).toList();
        Map<Long, AiModerationResponseEntity> moderationByAdventure = moderationRepository
                .findLatestByAdventureIds(ids).stream()
                .collect(Collectors.toMap(value -> value.getAdventure().getId(), value -> value));
        return adventures.stream()
                .map(adventure -> new CreatedAdventure(adventure, moderationByAdventure.get(adventure.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<NearbyAdventureResult> searchNearby(
            String query,
            Double uLat,
            Double uLon
    ) {
        final String PUBLIC_STATUS = "PUBLIC";
        final boolean hasUserLocation = uLat != null && uLon != null;

        List<AdventureEntity> adventures;

        if (query == null || query.isBlank()) {
            adventures = adventureRepository.findByStatus(PUBLIC_STATUS);
        } else {
            adventures = adventureRepository
                    .findByTitleContainingIgnoreCase(query.trim());
        }

        return adventures.stream()
                .filter(adv -> PUBLIC_STATUS.equals(adv.getStatus()))
                .map(adv -> {
                    Optional<StationEntity> startStation =
                            stationRepository.findByAdventureIdAndSeqNumber(
                                    adv.getId(), 1
                            );

                    if (startStation.isEmpty()) {
                        return null;
                    }

                    StationEntity station = startStation.get();
                    Double advLat = station.getLatitude();
                    Double advLon = station.getLongitude();

                    if (advLat == null || advLon == null) {
                        return null;
                    }

                    Integer distanceInMeters = null;

                    if (hasUserLocation) {
                        distanceInMeters = calculateDistance(
                                uLat, uLon, advLat, advLon
                        );
                    }

                    return new NearbyAdventureResult(
                            adv.getId(),
                            adv.getTitle(),
                            distanceInMeters,
                            adv.getAverageTimeInSeconds(),
                            advLon,
                            advLat,
                            adv.getAverageRating(),
                            adv.getTotalDistance()
                    );
                })
                .filter(Objects::nonNull)
                .toList();
    }


    public AdventureDetails getDetails(Long id, boolean includeStations) {
        var adventure = adventurePageStatisticsRepository.findByIdAndStatus(id, "PUBLIC")
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Kaland nem található"));
        List<StationEntity> stations = includeStations
                ? stationRepository.findAllByAdventureIdAndSeqNumberGreaterThanOrderBySeqNumberAsc(id, 0)
                : List.of();
        return new AdventureDetails(adventure, stations,
                reviewRepository.findByAdventureId(id), resolveCreatorName(adventure.getCreatorSubject()),
                formatAvatarUrl(adventure.getCreatorPicture()));
    }

    @Transactional
    public AdventureEntity createAdventureWithStations(
            AdventureEntity adventure,
            List<StationEntity> stations
    ) {
        boolean draft = "DRAFT".equals(adventure.getStatus());

        List<StationEntity> preparedStations =
                prepareStations(stations, draft);

        UserEntity user = userService.getOrCreateCurrentUser();

        adventure.setCreator(user);
        adventure.setTotalDistance(
                calculateTotalDistance(preparedStations)
        );

        AdventureEntity savedAdventure =
                adventureRepository.save(adventure);

        if (!preparedStations.isEmpty()) {
            stationService.saveStations(preparedStations, savedAdventure);
        }

        notificationService.notifyFirstAdventurePublication(savedAdventure);
        return savedAdventure;
    }

    @Transactional
    public void deleteAdventure(Long id) {
        var adventure = adventureRepository.findAdventureById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "A kaland nem található."));
        if (!userService.getCurrentUserId().equals(adventure.getCreator().getKeycloakSub())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Nincs jogosultságod a kaland törléséhez.");
        }

        adventureRepository.deleteAdventure(id);
    }

    public AdventureEdit getAdventureForEdit(Long id) {
        UserEntity currentUser = userService.getOrCreateCurrentUser();
        AdventureEntity adventure = adventureRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Kaland nem található"));
        if (!adventure.getCreator().getId().equals(currentUser.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Nincs jogosultságod a kaland szerkesztéséhez!");
        }
        return new AdventureEdit(adventure,
                stationRepository.findAllByAdventureIdAndSeqNumberGreaterThanOrderBySeqNumberAsc(id, 0));
    }

    @Transactional
    public AdventureEntity updateAdventureWithStations(
            Long id,
            AdventureEntity updatedAdventure,
            List<StationEntity> newStations
    ) {
        UserEntity currentUser = userService.getOrCreateCurrentUser();

        AdventureEntity existing = adventureRepository.findAdventureById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Kaland nem található."
                ));

        if (!existing.getCreator().getId().equals(currentUser.getId())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Nincs jogosultságod a kaland módosításához!"
            );
        }

        String status = updatedAdventure.getStatus() != null
                ? updatedAdventure.getStatus()
                : existing.getStatus();

        List<StationEntity> preparedStations =
                prepareStations(newStations, "DRAFT".equals(status));

        existing.setTitle(updatedAdventure.getTitle());
        existing.setDescription(updatedAdventure.getDescription());
        existing.setDifficulty(updatedAdventure.getDifficulty());
        existing.setContentUpdatedAt(Instant.now());
        if ("PUBLIC".equals(existing.getStatus())) {
            existing.setPreviouslyPublished(true);
        }
        existing.setStatus(status);

        existing.setTotalDistance(
                calculateTotalDistance(preparedStations)
        );

        stationRepository.deleteByAdventureId(id);
        stationRepository.flush();

        AdventureEntity savedAdventure =
                adventureRepository.save(existing);

        if (!preparedStations.isEmpty()) {
            stationService.saveStations(preparedStations, savedAdventure);
        }

        notificationService.notifyFirstAdventurePublication(savedAdventure);
        return savedAdventure;
    }


    @Transactional(readOnly = true)
    public Page<NearbyAdventureResult> searchNearbyPage(String query, Double lat, Double lon,
                                                        int page, int size, AdventureSearchFilters filters, String order) {
        var pageable = SearchPagination.request(page, size);
        var sort = switch (order) {
            case "rating" -> Sort.by(Sort.Order.desc("ratingOrder"));
            case "route-distance" -> Sort.by("missingDistance", "totalDistance");
            default -> SearchPagination.alphabetical(order, "title");
        };
        pageable = pageable.withSort(sort.and(pageable.getSort()));
        String term = query == null ? "" : query.trim();
        // Match Spring Data's literal substring semantics for '%' and '_'.
        term = term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return adventureRepository.searchPublicWithLocation(term, filters.difficulty(), filters.minRating(),
                filters.maxDistanceMeters(), filters.maxDurationSeconds(), pageable).map(match -> {
            var adventure = match.getAdventure();
            StationEntity station = stationRepository.findByAdventureIdAndSeqNumber(adventure.getId(), 1)
                    .orElseThrow();
            Integer distance = lat != null && lon != null
                    ? calculateDistance(lat, lon, station.getLatitude(), station.getLongitude()) : null;
            Double averageDuration = match.getAverageDuration();
            Integer averageTime = averageDuration == null ? null : (int) Math.ceil(averageDuration);
            return new NearbyAdventureResult(adventure.getId(), adventure.getTitle(), distance,
                    averageTime, station.getLongitude(), station.getLatitude(),
                    adventure.getAverageRating(), adventure.getTotalDistance());
        });
    }

    /// SEGÉD METÓDUSOK

    private List<StationEntity> prepareStations(
            List<StationEntity> stations,
            boolean draft
    ) {
        if (!draft && (stations == null || stations.size() < 2)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "A kalandhoz kiindulópont és célállomás szükséges."
            );
        }
        if (stations == null || stations.isEmpty()) {
            return List.of();
        }

        for (StationEntity station : stations) {
            if (station == null
                    || station.getSeqNumber() == null
                    || station.getSeqNumber() < 1) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Hiányzó vagy hibás állomássorszám."
                );
            }
        }

        List<StationEntity> sorted = stations.stream()
                .sorted(Comparator.comparingInt(StationEntity::getSeqNumber))
                .toList();

        for (int i = 0; i < sorted.size(); i++) {
            StationEntity station = sorted.get(i);

            if (station.getSeqNumber() != i + 1) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Az állomások sorszámai legyenek folytonosak és egyediek."
                );
            }

            Double latitude = station.getLatitude();
            Double longitude = station.getLongitude();

            if (latitude == null || longitude == null) {
                if (!draft
                        || latitude != null
                        || longitude != null) {
                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Az állomás mindkét koordinátáját meg kell adni."
                    );
                }
            } else if (!Double.isFinite(latitude)
                    || !Double.isFinite(longitude)
                    || latitude < -90 || latitude > 90
                    || longitude < -180 || longitude > 180) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Érvénytelen állomáskoordináták."
                );
            }

            station.setLastStation(false);
        }

        StationEntity last = sorted.get(sorted.size() - 1);

        last.setLastStation(true);
        last.setContent(null);

        return sorted;
    }

    private double calculateTotalDistance(List<StationEntity> stations) {
        double totalDistance = 0.0;

        for (int i = 0; i < stations.size() - 1; i++) {
            StationEntity current = stations.get(i);
            StationEntity next = stations.get(i + 1);

            if (current.getLatitude() == null
                    || current.getLongitude() == null
                    || next.getLatitude() == null
                    || next.getLongitude() == null) {
                continue;
            }

            totalDistance += calculateDistance(
                    current.getLatitude(),
                    current.getLongitude(),
                    next.getLatitude(),
                    next.getLongitude()
            );
        }

        return totalDistance;
    }

    private String resolveCreatorName(String creatorSubject) {
        if (UserEntity.DELETED_SUBJECT.equals(creatorSubject)) {
            return UserEntity.DELETED_NAME;
        }
        if (creatorSubject == null || creatorSubject.isBlank()) {
            return "Ismeretlen";
        }

        try {
            String username = keycloakAdminService.getUsername(creatorSubject);

            return username == null || username.isBlank()
                    ? "Ismeretlen"
                    : username;

        } catch (ResponseStatusException exception) {
            if (exception.getStatusCode().value() == 404) {
                return "Ismeretlen";
            }

            throw exception;
        }
    }

    private Integer calculateDistance(double lat1, double lon1, double lat2, double lon2) {

        double R = 6371e3;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);

        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
                        Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));

        return (int) (R * c);
    }

    private String formatAvatarUrl(String urlOrKey) {
        if (urlOrKey == null
                || urlOrKey.isBlank()
                || "/images/default-avatar.png".equals(urlOrKey)
                || "images/default-avatar.png".equals(urlOrKey)) {
            return null;
        }

        if (urlOrKey.startsWith("https://")
                || urlOrKey.startsWith("http://")) {
            return urlOrKey;
        }

        return avatarStorageService.publicUrl(urlOrKey);
    }

}

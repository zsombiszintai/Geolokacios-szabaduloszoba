package com.cityscape.geoszabaduloszobabackend.api.mapper;

import com.cityscape.geoszabaduloszobabackend.model.dto.*;
import com.cityscape.geoszabaduloszobabackend.model.domain.*;
import com.cityscape.geoszabaduloszobabackend.model.entity.*;
import com.cityscape.geoszabaduloszobabackend.model.enums.Difficulty;
import com.cityscape.geoszabaduloszobabackend.service.KeycloakAdminService;
import com.cityscape.geoszabaduloszobabackend.service.AvatarStorageService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

@Component
@RequiredArgsConstructor
public class ApiMapper {
    private static final ObjectReader STATION_CONTENT_READER = new ObjectMapper().readerFor(StationContent.class);
    private final ObjectMapper objectMapper;
    private final KeycloakAdminService keycloakAdminService;
    private final AvatarStorageService avatarStorageService;

    public AdventureEntity toEntity(AdventureCreateDTO dto) {
        if (dto == null) {
            return null;
        }
        AdventureEntity adventure = new AdventureEntity();
        adventure.setTitle(dto.getTitle());
        adventure.setDescription(dto.getDescription());
        if (dto.getDifficulty() != null) {
            adventure.setDifficulty(Difficulty.valueOf(dto.getDifficulty()));
        }
        adventure.setStatus(dto.getStatus());
        return adventure;
    }

    public List<StationEntity> toStationEntities(List<StationCreateDTO> dtos) {
        if (dtos == null) {
            return null;
        }
        List<StationEntity> stations = new ArrayList<>(dtos.size());
        for (StationCreateDTO dto : dtos) {
            stations.add(toStationEntity(dto));
        }
        return stations;
    }

    private StationEntity toStationEntity(StationCreateDTO dto) {
        if (dto == null) {
            return null;
        }
        return StationEntity.builder()
                .seqNumber(dto.seqNumber())
                .latitude(dto.latitude())
                .longitude(dto.longitude())
                .isLastStation(Boolean.TRUE.equals(dto.isLastStation()))
                .content(writeStationContent(dto.content()))
                .build();
    }

    private String writeStationContent(StationContent content) {
        if (content == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(content);
        } catch (JsonProcessingException e) {
            return null;
        }
    }


    public NearbyAdventureDTO toDto(NearbyAdventureResult source) {
        return new NearbyAdventureDTO(source.id(), source.title(), source.distanceInMeters(),
                source.averageTime(), source.advLon(), source.advLat(), source.averageRating(), source.routeDistanceMeters());
    }

    public SearchDTO toDto(SearchResult source) {
        return SearchDTO.builder().id(source.getId()).title(source.getTitle())
                .creator(source.getCreator()).type(source.getType()).lat(source.getLat()).lon(source.getLon()).build();
    }

    public AdventureListDTO toDto(AdventureEntity adventure) {
        return new AdventureListDTO(adventure.getId(), adventure.getTitle(), adventure.getDescription(), adventure.getDifficulty());
    }

    public AdventureListDTO toDto(ReviewedAdventure source) {
        var adventure = source.adventure();
        return new AdventureListDTO(adventure.getId(), adventure.getTitle(), source.reviewText(), adventure.getDifficulty());
    }

    public UserListDTO toDto(UserSummary source) {
        return new UserListDTO(source.id(), source.username(), source.description(), source.profilePictureUrl());
    }

    public ReviewDTO toDto(ReviewEntity review) {
        UserEntity author = review.getUser();
        String authorName = resolveReviewAuthorName(author);
        String avatar = authorName == null || UserEntity.DELETED_SUBJECT.equals(author.getKeycloakSub())
                ? null : avatarStorageService.formatAvatarUrl(author.getProfilePictureUrl());
        return new ReviewDTO(review.getId(), review.getAdventure().getId(), review.getAdventure().getTitle(),
                review.getRating(), review.getReviewText(), review.getReviewedAt(),
                authorName, avatar);
    }

    private String resolveReviewAuthorName(UserEntity author) {
        if (author == null || author.getKeycloakSub() == null || author.getKeycloakSub().isBlank()) {
            return null;
        }
        try {
            return keycloakAdminService.getUsername(author.getKeycloakSub());
        } catch (ResponseStatusException exception) {
            return null;
        }
    }

    public ReviewEntity toReviewEntity(ReviewDTO source) {
        var review = new ReviewEntity();
        review.setRating(source.rating());
        review.setReviewText(source.reviewText());
        return review;
    }

    public GameUpdate toGameUpdate(ActiveGameDTO source) {
        return new GameUpdate(source.sessionId(), source.version(), source.signature(), source.requestId(),
                source.elapsedSec(), source.distanceInMeters(), source.advances());
    }

    public GameSessionDTO toDto(AbandonedAdventureEntity session, long version, String signature, int clockElapsedSec) {
        return new GameSessionDTO(session.getId(), session.getAdventure().getId(), session.getLastStationId(),
                session.getElapsedSec(), session.getDistanceTravelled(), session.getPoints(), session.isCompleted(),
                version, signature, session.getLastSaveRequestId(), clockElapsedSec);
    }

    public AbandonedAdventureDTO toDto(AbandonedAdventure source) {
        var session = source.session();
        return new AbandonedAdventureDTO(session.getId(), session.getAdventure().getId(), session.getAdventure().getTitle(),
                session.getLastStationId(), source.lastStationSequence(), session.getElapsedSec(),
                session.getDistanceTravelled(), session.getPoints(), session.getLastSavedAt());
    }

    public CompletedAdventureDTO toDto(CompletedAdventure source) {
        var completed = source.completed();
        return new CompletedAdventureDTO(completed.getId(), completed.getAdventure().getId(), completed.getAdventure().getTitle(),
                completed.getCompletedAt(), completed.getDistanceTravelled(), completed.getDurationSec(),
                source.review() == null ? null : source.review().getRating(), completed.getPoints());
    }

    public AdventureCreatedDTO toDto(CreatedAdventure source) {
        var adventure = source.adventure();
        return new AdventureCreatedDTO(adventure.getId(), adventure.getTitle(), adventure.getCreatedAt(),
                adventure.getStatus(), toDto(source.moderation()));
    }

    private AiModerationResponse toDto(AiModerationResponseEntity source) {
        if (source == null) return null;
        return new AiModerationResponse(source.isProfane(), source.isSolvable(), source.getProfanityDetails(),
                source.isSolvable() ? null : source.getSolvabilityDetails(), source.isOverallApproved(), source.getReason());
    }

    public AdventureCollectionDTO toDto(ListEntity list) {
        return new AdventureCollectionDTO(list.getId(), list.getTitle(), list.getDescription(),
                list.getAdventures().stream().map(AdventureEntity::getId).toList());
    }

    public ListDetailsDTO toListDetailsDto(ListEntity list) {
        return new ListDetailsDTO(list.getId(), list.getTitle(), list.getDescription(),
                list.getAdventures().stream().map(this::toDto).toList());
    }

    public AdventureProfileDTO toDto(AdventureDetails source) {
        var adventure = source.adventure();
        var dto = new AdventureProfileDTO();
        dto.setId(adventure.getId());
        dto.setTitle(adventure.getTitle());
        dto.setDescription(adventure.getDescription());
        dto.setAverageTime(formatTime(adventure.getAverageTimeInSeconds()));
        dto.setDistanceInMeters(adventure.getTotalDistance());
        dto.setLikeCount(adventure.getLikeCount());
        dto.setHasStartingStation(adventure.isHasStartingStation());
        dto.setDifficulty(adventure.getDifficulty() == null ? "UNKNOWN" : adventure.getDifficulty().name());
        dto.setCreatorName(source.creatorName());
        dto.setCreatorProfilePictureUrl(source.creatorAvatarUrl());
        dto.setAverageRating(adventure.getAverageRating() == null ? 0.0 : adventure.getAverageRating());
        dto.setReviews(source.reviews().stream().map(this::toDto).toList());
        var stations = source.stations();
        dto.setStations(IntStream.range(0, stations.size())
                .mapToObj(i -> toStationDto(stations.get(i), i == stations.size() - 1)).toList());
        return dto;
    }

    public AdventureCreateDTO toDto(AdventureEdit source) {
        var adventure = source.adventure();
        var dto = new AdventureCreateDTO();
        dto.setTitle(adventure.getTitle());
        dto.setDescription(adventure.getDescription());
        dto.setDifficulty(adventure.getDifficulty() == null ? "EASY" : adventure.getDifficulty().name());
        dto.setStatus(adventure.getStatus());
        var stations = source.stations();
        dto.setStations(IntStream.range(0, stations.size()).mapToObj(i -> {
            var station = stations.get(i);
            boolean last = i == stations.size() - 1;
            return new StationCreateDTO(station.getSeqNumber(), last ? null : readContentForEdit(station.getContent()),
                    station.getLatitude(), station.getLongitude(), last);
        }).toList());
        return dto;
    }

    private StationContent readContentForEdit(String json) {
        if (json == null || json.isBlank()) return null;
        try { return objectMapper.readValue(json, StationContent.class); }
        catch (Exception exception) { throw new RuntimeException("Hiba a StationContent JSON-nal"); }
    }

    private StationDTO toStationDto(StationEntity station, boolean last) {
        StationContent content = null;
        try {
            if (!last && station.getContent() != null) content = STATION_CONTENT_READER.readValue(station.getContent());
        } catch (Exception exception) {
            content = new StationContent("Hiba a tartalom betöltésekor", "", List.of());
        }
        return new StationDTO(station.getId(), station.getLatitude(), station.getLongitude(), content, station.getSeqNumber());
    }

    private String formatTime(Integer totalSeconds) {
        if (totalSeconds == null || totalSeconds == 0) return "0:00";
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        return hours > 0
                ? "%d:%02d:%02d".formatted(hours, minutes, seconds)
                : "%d:%02d".formatted(minutes, seconds);
    }
}

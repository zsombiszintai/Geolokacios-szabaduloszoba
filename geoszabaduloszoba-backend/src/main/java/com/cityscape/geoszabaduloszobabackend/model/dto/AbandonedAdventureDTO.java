package com.cityscape.geoszabaduloszobabackend.model.dto;

import java.time.Instant;

public record AbandonedAdventureDTO(
        Long sessionId,
        Long adventureId,
        String title,
        Long lastStationId,
        Integer lastStationSeq,
        Integer elapsedSec,
        Double distanceTravelled,
        Integer points,
        Instant lastSavedAt
) {}

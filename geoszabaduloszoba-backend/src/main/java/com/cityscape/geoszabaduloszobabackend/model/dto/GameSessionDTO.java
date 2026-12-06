package com.cityscape.geoszabaduloszobabackend.model.dto;

import java.util.UUID;

public record GameSessionDTO(
        Long sessionId,
        Long adventureId,
        Long lastStationId,
        Integer elapsedSec,
        Double distanceInMeters,
        Integer points,
        boolean completed,
        long version,
        String signature,
        UUID lastRequestId,
        int clockElapsedSec
) {}

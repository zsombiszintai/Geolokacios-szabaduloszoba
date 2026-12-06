package com.cityscape.geoszabaduloszobabackend.model.domain;

import java.util.List;
import java.util.UUID;

public record GameUpdate(
        Long sessionId,
        Long version,
        String signature,
        UUID requestId,
        Integer elapsedSec,
        Double distanceInMeters,
        List<StationAdvance> advances
) {
    public record StationAdvance(Long stationId, int hintsUsed, boolean compassUsed) {}
}

package com.cityscape.geoszabaduloszobabackend.model.dto;

import com.cityscape.geoszabaduloszobabackend.model.domain.GameUpdate.StationAdvance;
import java.util.List;
import java.util.UUID;

public record ActiveGameDTO(
        Long sessionId,
        Long version,
        String signature,
        UUID requestId,
        Integer elapsedSec,
        Double distanceInMeters,
        List<StationAdvance> advances
) {}

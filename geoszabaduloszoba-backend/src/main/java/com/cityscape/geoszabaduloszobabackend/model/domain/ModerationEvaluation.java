package com.cityscape.geoszabaduloszobabackend.model.domain;

public record ModerationEvaluation(
        ModerationResult result, Long promptVersionId, String model, String instructions, String input, float temperature
) {}

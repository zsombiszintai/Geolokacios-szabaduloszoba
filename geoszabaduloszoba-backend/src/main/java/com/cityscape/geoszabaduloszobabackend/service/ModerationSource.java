package com.cityscape.geoszabaduloszobabackend.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.TextNode;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/** Snapshot produced by AiModerationService.moderationInput, including the original station numbers. */
record ModerationSource(String title, String description, Map<Integer, JsonNode> stations) {
    private static final Pattern HEADER = Pattern.compile(
            "\\AKaland címe: (.*?)\\RKaland leírása: (.*?)\\RÁllomások és tartalmuk:(?:\\R|\\z)", Pattern.DOTALL);
    private static final Pattern STATION = Pattern.compile("(?m)^(\\d+)\\. Állomás: ");

    static ModerationSource parse(String input, ObjectMapper mapper) throws JsonProcessingException {
        var header = HEADER.matcher(input);
        if (!header.find() || input.indexOf("\nÁllomások és tartalmuk:", header.end()) >= 0) {
            throw new IllegalArgumentException("Nem egyértelmű moderációs bemenet");
        }
        Map<Integer, JsonNode> stations = new LinkedHashMap<>();
        var marker = STATION.matcher(input).region(header.end(), input.length());
        var reader = mapper.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        int start = header.end();
        Integer number = null;
        while (marker.find()) {
            if (number != null) {
                stations.put(number, reader.readTree(input.substring(start, marker.start())));
            } else if (!input.substring(start, marker.start()).isBlank()) {
                throw new IllegalArgumentException("Ismeretlen állomásformátum");
            }
            number = Integer.valueOf(marker.group(1));
            if (stations.containsKey(number)) throw new IllegalArgumentException("Ismétlődő állomásszám");
            start = marker.end();
        }
        if (number != null) stations.put(number, reader.readTree(input.substring(start)));
        return new ModerationSource(header.group(1), header.group(2), stations);
    }

    String referenceFeedback(JsonNode station) {
        String number = station.isIntegralNumber() && station.canConvertToInt()
                ? " A megadott sorszám: " + station.intValue() + "." : "";
        String choices = stations.isEmpty() ? "Nincs választható állomás."
                : "Választható sorszámok: " + stations.keySet() + ". Csak létező riddle, explanation vagy hints mezőt válassz.";
        String feedback = "Érvénytelen hivatkozás." + number + " Címnél és leírásnál station=null. " + choices;
        return feedback.length() <= 500 ? feedback
                : "Érvénytelen hivatkozás." + number + " Csak az adventure.stations kulcsai közül válassz. Címnél és leírásnál station=null.";
    }

    JsonNode resolve(JsonNode station, String field) {
        if (station.isNull()) {
            return switch (field) {
                case "title" -> TextNode.valueOf(title);
                case "description" -> TextNode.valueOf(description);
                default -> null;
            };
        }
        if (!station.isIntegralNumber() || !station.canConvertToInt()) return null;
        JsonNode content = stations.get(station.intValue());
        if (content == null) return null;
        JsonNode value = content.path(field);
        return switch (field) {
            case "riddle", "explanation" -> value.isTextual() ? value : null;
            case "hints" -> value.isArray() ? value : null;
            default -> null;
        };
    }
}

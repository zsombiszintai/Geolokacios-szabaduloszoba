package com.cityscape.geoszabaduloszobabackend.api;

import com.cityscape.geoszabaduloszobabackend.model.enums.Difficulty;
import com.cityscape.geoszabaduloszobabackend.model.domain.AdventureSearchFilters;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.cityscape.geoszabaduloszobabackend.model.dto.AbandonedAdventureDTO;
import com.cityscape.geoszabaduloszobabackend.model.dto.AdventureProfileDTO;
import com.cityscape.geoszabaduloszobabackend.model.dto.NearbyAdventureDTO;
import com.cityscape.geoszabaduloszobabackend.service.AdventureService;
import com.cityscape.geoszabaduloszobabackend.model.dto.PageDTO;
import com.cityscape.geoszabaduloszobabackend.api.mapper.ApiMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@RestController
@RequestMapping("/api/adventures")
@RequiredArgsConstructor
public class AdventureAPI {

    private final ApiMapper apiMapper;

    private final AdventureService adventureService;

    @GetMapping("/map")
    public List<NearbyAdventureDTO> getMapData(
            @RequestParam Double lat,
            @RequestParam Double lon) {
        return adventureService.searchNearby(null, lat, lon).stream().map(apiMapper::toDto).toList();
    }

    @GetMapping("/search")
    public List<NearbyAdventureDTO> search(
            @RequestParam String query,
            @RequestParam Double lat,
            @RequestParam Double lon) {
        return adventureService.searchNearby(query, lat, lon).stream().map(apiMapper::toDto).toList();
    }

    @GetMapping("/{id}")
    public AdventureProfileDTO getAdventureDetails(
            @PathVariable("id") Long id,
            @RequestParam(defaultValue = "true") boolean includeStations) {
        return apiMapper.toDto(adventureService.getDetails(id, includeStations));
    }

    @GetMapping("/abandoned-all")
    public List<AbandonedAdventureDTO> getAllAbandoned() {
        return adventureService.getAllAbandonedByUser().stream().map(apiMapper::toDto).toList();
    }

    @GetMapping("/search/page")
    public PageDTO<NearbyAdventureDTO> searchPage(
            @RequestParam String query,
            @RequestParam(required = false) Double lat,
            @RequestParam(required = false) Double lon,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) Difficulty difficulty,
            @RequestParam(required = false) Double minRating,
            @RequestParam(required = false) Double maxDistanceMeters,
            @RequestParam(required = false) Integer maxDurationSeconds,
            @RequestParam(defaultValue = "default") String order) {
        if ((minRating != null && (!Double.isFinite(minRating) || minRating < 1 || minRating > 5))
                || (maxDistanceMeters != null && (!Double.isFinite(maxDistanceMeters) || maxDistanceMeters <= 0))
                || (maxDurationSeconds != null && maxDurationSeconds <= 0)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Érvénytelen keresési szűrő.");
        }
        var filters = new AdventureSearchFilters(difficulty, minRating, maxDistanceMeters, maxDurationSeconds);
        return PageDTO.from(adventureService.searchNearbyPage(query, lat, lon, page, size, filters, order)
                .map(apiMapper::toDto));
    }
}

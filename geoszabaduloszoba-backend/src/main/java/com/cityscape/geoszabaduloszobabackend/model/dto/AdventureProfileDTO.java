package com.cityscape.geoszabaduloszobabackend.model.dto;

import lombok.Data;
import java.util.List;

@Data
public class AdventureProfileDTO {
    private Long id;
    private String title;
    private String description;

    private String averageTime;
    private Double distanceInMeters;
    private String difficulty;
    private String creatorName;
    private String creatorProfilePictureUrl;

    private Double averageRating;
    private long likeCount;
    private boolean hasStartingStation;
    private List<Integer> ratingDistribution;
    private List<StationDTO> stations;
    private List<ReviewDTO> reviews;


}

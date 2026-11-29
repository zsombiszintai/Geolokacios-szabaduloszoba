package com.cityscape.geoszabaduloszobabackend.model.view;

import com.cityscape.geoszabaduloszobabackend.model.enums.Difficulty;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.Subselect;

@Entity
@Immutable
@Getter
@Setter
@Subselect("""
        SELECT adventure_id, like_count, title, description, difficulty, average_time_in_seconds,
               average_rating, total_distance, creator_subject, creator_picture, has_starting_station
        FROM public.adventure_page_statistics
        """)
public class AdventurePageStatistics {
    @Id
    @Column(name = "adventure_id")
    private Long id;

    @Column(name = "like_count")
    private long likeCount;

    private String title;
    private String description;
    @Enumerated(EnumType.STRING)
    private Difficulty difficulty;
    private Integer averageTimeInSeconds;
    private Double averageRating;
    private Double totalDistance;
    private String creatorSubject;
    private String creatorPicture;
    private boolean hasStartingStation;
}

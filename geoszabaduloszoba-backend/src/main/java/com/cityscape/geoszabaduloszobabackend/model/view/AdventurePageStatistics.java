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
        SELECT statistics.adventure_id, statistics.like_count, statistics.title, statistics.description,
               statistics.difficulty, statistics.average_time_in_seconds, statistics.average_rating,
               statistics.total_distance, statistics.creator_subject, statistics.creator_picture,
               statistics.has_starting_station, adventure.status
        FROM public.adventure_page_statistics statistics
        JOIN public.adventure adventure ON adventure.id = statistics.adventure_id
        """)
public class AdventurePageStatistics {
    @Id
    @Column(name = "adventure_id")
    private Long id;

    private String status;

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
//asdddd
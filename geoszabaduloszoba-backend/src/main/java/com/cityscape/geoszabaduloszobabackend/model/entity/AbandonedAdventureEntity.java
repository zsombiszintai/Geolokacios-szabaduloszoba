package com.cityscape.geoszabaduloszobabackend.model.entity;

import jakarta.persistence.*;
import lombok.Data;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "abandoned_adventure")
@Data
public class AbandonedAdventureEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private UserEntity user;

    @ManyToOne
    @JoinColumn(name = "adventure_id", nullable = false)
    private AdventureEntity adventure;

    private LocalDateTime startedAt = LocalDateTime.now();
    private Instant lastSavedAt;
    private LocalDateTime clockStartedAt;
    private Boolean clockPaused;

    private Long lastStationId;

    private Double distanceTravelled = 0.0;
    private Integer elapsedSec = 0;

    private Integer points;

    private Long saveVersion;
    private UUID lastSaveRequestId;

    private boolean isCompleted = false;
}


package com.cityscape.geoszabaduloszobabackend.model.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "moderation_prompt_version",
        indexes = @Index(columnList = "status, next_attempt_at, id"))
@Getter
@Setter
public class ModerationPromptVersionEntity {
    public enum Status { QUEUED, ACTIVE, SUPERSEDED, VALIDATED, REJECTED, SKIPPED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private Long sourceDecisionId;

    @Column(nullable = false)
    private Long sourceReportId;

    private Long parentVersionId;

    @Column(unique = true)
    private Integer activeSlot;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status = Status.QUEUED;

    @Column(columnDefinition = "TEXT")
    private String guidance;

    @Column(length = 500)
    private String outcome;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    @Column(nullable = false)
    private Instant nextAttemptAt = Instant.now();

    @Column(nullable = false)
    private int attempts;

    private Instant reviewedAt;
}

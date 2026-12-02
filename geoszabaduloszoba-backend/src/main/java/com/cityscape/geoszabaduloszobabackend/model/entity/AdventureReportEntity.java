package com.cityscape.geoszabaduloszobabackend.model.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;

@Entity
@Table(name = "adventure_report",
        uniqueConstraints = @UniqueConstraint(columnNames = {"adventure_id", "reporter_id", "category", "open_slot"}),
        indexes = @Index(columnList = "status, next_attempt_at, id"))
@Getter
@Setter
public class AdventureReportEntity {
    public enum Category { PROFANITY, SPAM, UNCLEAR, OTHER }
    public enum Status { PENDING, CONFIRMED, DISMISSED, OBSOLETE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "adventure_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private AdventureEntity adventure;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reporter_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private UserEntity reporter;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Category category;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Category confirmedCategory;

    @Column(length = 1000)
    private String details;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status = Status.PENDING;

    // Closed reports release the unique slot so a revised adventure can be reported again.
    private Integer openSlot = 1;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    @Column(nullable = false)
    private Instant nextAttemptAt = Instant.now();

    private Instant reviewedAt;

    @Column(length = 500)
    private String reviewReason;
}

package com.cityscape.geoszabaduloszobabackend.model.entity;

import com.cityscape.geoszabaduloszobabackend.model.enums.NotificationType;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;

@Entity
@Table(name = "notification",
        uniqueConstraints = @UniqueConstraint(name = "notification_event_unique",
                columnNames = {"recipient_id", "actor_id", "type", "target_id"}),
        indexes = @Index(name = "notification_recipient_read_idx", columnList = "recipient_id, read_at"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NotificationEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "recipient_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private UserEntity recipient;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private UserEntity actor;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private NotificationType type;

    @Column(name = "target_id", nullable = false)
    private Long targetId;

    @Column(length = 50)
    private String subjectTitle;

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    private Instant readAt;

    private Instant dismissedAt;

    public NotificationEntity(UserEntity recipient, UserEntity actor, NotificationType type, Long targetId) {
        this.recipient = recipient;
        this.actor = actor;
        this.type = type;
        this.targetId = targetId;
    }

    public static NotificationEntity reportOutcome(UserEntity recipient, NotificationType type, Long reportId, String title) {
        // System outcomes have no external actor. The recipient fills the existing non-null actor key.
        NotificationEntity notification = new NotificationEntity(recipient, recipient, type, reportId);
        notification.subjectTitle = title;
        return notification;
    }
}

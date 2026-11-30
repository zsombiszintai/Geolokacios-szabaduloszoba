package com.cityscape.geoszabaduloszobabackend.repository;

import com.cityscape.geoszabaduloszobabackend.model.entity.NotificationEntity;
import com.cityscape.geoszabaduloszobabackend.model.enums.NotificationType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;

public interface NotificationRepository extends JpaRepository<NotificationEntity, Long> {
    boolean existsByRecipient_IdAndActor_IdAndTypeAndTargetId(
            Long recipientId, Long actorId, NotificationType type, Long targetId);

    long countByRecipient_IdAndReadAtIsNullAndDismissedAtIsNull(Long recipientId);

    @EntityGraph(attributePaths = "actor")
    Slice<NotificationEntity> findByRecipient_IdAndDismissedAtIsNullAndIdLessThanOrderByIdDesc(
            Long recipientId, Long before, Pageable pageable);

    @Modifying
    @Query("""
            update NotificationEntity n set n.readAt = :now
            where n.recipient.id = :recipientId and n.id = :id and n.readAt is null and n.dismissedAt is null
            """)
    int markRead(@Param("recipientId") Long recipientId, @Param("id") Long id, @Param("now") Instant now);

    @Modifying
    @Query("""
            update NotificationEntity n set n.dismissedAt = :now
            where n.recipient.id = :recipientId and n.id = :id and n.dismissedAt is null
            """)
    int dismiss(@Param("recipientId") Long recipientId, @Param("id") Long id, @Param("now") Instant now);
}

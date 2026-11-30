package com.cityscape.geoszabaduloszobabackend.repository;

import com.cityscape.geoszabaduloszobabackend.model.entity.NotificationEntity;
import com.cityscape.geoszabaduloszobabackend.model.enums.NotificationType;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationRepository extends JpaRepository<NotificationEntity, Long> {
    boolean existsByRecipient_IdAndActor_IdAndTypeAndTargetId(
            Long recipientId, Long actorId, NotificationType type, Long targetId);

    long countByRecipient_IdAndReadAtIsNull(Long recipientId);
}

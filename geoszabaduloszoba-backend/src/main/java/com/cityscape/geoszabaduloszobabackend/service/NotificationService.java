package com.cityscape.geoszabaduloszobabackend.service;

import com.cityscape.geoszabaduloszobabackend.model.entity.AdventureEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.AdventureReportEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.NotificationEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.UserEntity;
import com.cityscape.geoszabaduloszobabackend.model.enums.NotificationType;
import com.cityscape.geoszabaduloszobabackend.repository.FollowRepository;
import com.cityscape.geoszabaduloszobabackend.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class NotificationService {
    private final NotificationRepository notifications;
    private final FollowRepository follows;

    public void notifyUser(UserEntity recipient, UserEntity actor, NotificationType type, Long targetId) {
        if (recipient.getId().equals(actor.getId())
                || UserEntity.DELETED_SUBJECT.equals(recipient.getKeycloakSub())) {
            return;
        }

        if (!notifications.existsByRecipient_IdAndActor_IdAndTypeAndTargetId(
                recipient.getId(), actor.getId(), type, targetId)) {
            notifications.save(new NotificationEntity(recipient, actor, type, targetId));
        }
    }

    public void notifyFollowers(UserEntity actor, NotificationType type, Long targetId) {
        for (var follow : follows.findAllByFollowedKeycloakSub(actor.getKeycloakSub())) {
            notifyUser(follow.getFollower(), actor, type, targetId);
        }
    }

    public void notifyReportOutcome(AdventureReportEntity report) {
        NotificationType type = switch (report.getStatus()) {
            case CONFIRMED -> NotificationType.REPORT_CONFIRMED;
            case DISMISSED -> NotificationType.REPORT_DISMISSED;
            case OBSOLETE -> NotificationType.REPORT_OBSOLETE;
            case PENDING -> throw new IllegalArgumentException("Only a closed report has an outcome");
        };
        UserEntity recipient = report.getReporter();
        if (!UserEntity.DELETED_SUBJECT.equals(recipient.getKeycloakSub())) {
            notifications.save(NotificationEntity.reportOutcome(
                    recipient, type, report.getId(), report.getAdventure().getTitle()));
        }
    }

    public void notifyFirstAdventurePublication(AdventureEntity adventure) {
        if ("PUBLIC".equals(adventure.getStatus()) && !Boolean.TRUE.equals(adventure.getPreviouslyPublished())) {
            adventure.setPreviouslyPublished(true);
            notifyFollowers(adventure.getCreator(), NotificationType.ADVENTURE_PUBLISHED, adventure.getId());
        }
    }
}

package com.cityscape.geoszabaduloszobabackend;

import com.cityscape.geoszabaduloszobabackend.api.mapper.ApiMapper;
import com.cityscape.geoszabaduloszobabackend.service.KeycloakAdminService;
import com.cityscape.geoszabaduloszobabackend.service.AvatarStorageService;
import com.cityscape.geoszabaduloszobabackend.model.domain.AdventureDetails;
import com.cityscape.geoszabaduloszobabackend.model.entity.*;
import com.cityscape.geoszabaduloszobabackend.model.enums.NotificationType;
import com.cityscape.geoszabaduloszobabackend.model.view.AdventurePageStatistics;
import com.cityscape.geoszabaduloszobabackend.repository.*;
import com.cityscape.geoszabaduloszobabackend.service.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@DataJpaTest(properties = {
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.datasource.password=", "spring.jpa.show-sql=false"
})
class ReviewServiceTest {
    @Autowired TestEntityManager entities;
    @Autowired ReviewRepository reviews;
    @Autowired UserRepository users;
    @Autowired AdventureRepository adventures;
    @Autowired NotificationRepository notifications;
    @Autowired FollowRepository follows;

    @Test
    void createsThenUpdatesTheSameRatingWithoutCalculatingAverage() {
        var user = user("active");
        var deleted = user(UserEntity.DELETED_SUBJECT);
        var adventure = new AdventureEntity();
        var creator = user("creator");
        adventure.setCreator(creator);
        adventure.setTitle("Rated adventure");
        entities.persist(adventure);
        var anonymousReview = rating(1);
        anonymousReview.setUser(deleted);
        anonymousReview.setAdventure(adventure);
        entities.persist(anonymousReview);
        entities.flush();
        var current = mock(UserService.class);
        when(current.getCurrentUserId()).thenReturn("active");
        var service = new ReviewService(reviews, users, adventures, current, new NotificationService(notifications, follows));
        service.saveReview(adventure.getId(), rating(5));
        assertThat(adventure.getAverageRating()).isNull();
        Long reviewId = reviews.findByAdventureIdAndUserIdOrderByIdDesc(adventure.getId(), user.getId()).get(0).getId();
        service.saveReview(adventure.getId(), rating(3));
        assertThat(adventure.getAverageRating()).isNull();
        assertThat(reviews.findByAdventureId(adventure.getId())).hasSize(2);
        assertThat(notifications.countByRecipient_IdAndReadAtIsNullAndDismissedAtIsNull(creator.getId())).isEqualTo(1);
        assertThat(notifications.countByRecipient_IdAndReadAtIsNullAndDismissedAtIsNull(user.getId())).isZero();
        assertThat(reviews.findByAdventureIdAndUserIdOrderByIdDesc(adventure.getId(), user.getId()).get(0).getId()).isEqualTo(reviewId);

        var keycloak = mock(KeycloakAdminService.class);
        when(keycloak.getUsername("active")).thenReturn("active-reviewer");
        when(keycloak.getUsername(UserEntity.DELETED_SUBJECT)).thenCallRealMethod();
        var avatars = mock(AvatarStorageService.class);
        when(avatars.formatAvatarUrl(org.mockito.ArgumentMatchers.any())).thenReturn("https://example.com/avatar.png");
        var mapper = new ApiMapper(new ObjectMapper(), keycloak, avatars);
        var statistics = new AdventurePageStatistics();
        statistics.setAverageRating(4.5);
        var dto = mapper.toDto(new AdventureDetails(statistics, List.of(),
                reviews.findByAdventureId(adventure.getId()), UserEntity.DELETED_NAME, null));
        assertThat(dto.getAverageRating()).isEqualTo(4.5);
        assertThat(dto.getReviews()).extracting(review -> review.authorProfilePictureUrl())
                .containsExactlyInAnyOrder("https://example.com/avatar.png", null);
        assertThat(dto.getReviews()).extracting(review -> review.authorName())
                .containsExactlyInAnyOrder("active-reviewer", UserEntity.DELETED_NAME);
        assertThatThrownBy(() -> service.saveReview(adventure.getId(), rating(6)))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void repairsOldDuplicateRatingsWhenTheUserUpdatesTheirReview() {
        var user = user("active");
        var adventure = new AdventureEntity();
        adventure.setCreator(user);
        adventure.setTitle("Duplicates");
        entities.persist(adventure);
        for (int value : new int[]{1, 5}) {
            var review = rating(value);
            review.setUser(user);
            review.setAdventure(adventure);
            entities.persist(review);
        }
        entities.flush();
        var current = mock(UserService.class);
        when(current.getCurrentUserId()).thenReturn("active");
        new ReviewService(reviews, users, adventures, current, new NotificationService(notifications, follows)).saveReview(adventure.getId(), rating(4));
        assertThat(reviews.findByAdventureId(adventure.getId())).hasSize(1);
        assertThat(adventure.getAverageRating()).isNull();
    }

    @Test
    void publicationNotifiesCurrentFollowersOnceAcrossStatusChanges() {
        var creator = user("creator");
        var follower = user("follower");
        var lateFollower = user("late-follower");
        follows.save(FollowEntity.builder().follower(follower).followed(creator)
                .createdAt(LocalDateTime.now()).build());

        var adventure = new AdventureEntity();
        adventure.setCreator(creator);
        adventure.setTitle("First publication");
        entities.persist(adventure);

        var service = new NotificationService(notifications, follows);
        service.notifyFirstAdventurePublication(adventure);
        assertThat(notifications.count()).isZero();

        adventure.setStatus("PUBLIC");
        service.notifyFirstAdventurePublication(adventure);
        entities.flush();
        entities.clear();
        adventure = adventures.findById(adventure.getId()).orElseThrow();
        assertThat(notifications.countByRecipient_IdAndReadAtIsNullAndDismissedAtIsNull(follower.getId())).isEqualTo(1);

        follows.save(FollowEntity.builder().follower(lateFollower).followed(creator)
                .createdAt(LocalDateTime.now()).build());
        adventure.setStatus("DRAFT");
        service.notifyFirstAdventurePublication(adventure);
        adventure.setStatus("PUBLIC");
        service.notifyFirstAdventurePublication(adventure);

        assertThat(notifications.count()).isEqualTo(1);
        assertThat(notifications.countByRecipient_IdAndReadAtIsNullAndDismissedAtIsNull(lateFollower.getId())).isZero();
    }

    @Test
    void dismissingPreservesHistoryAndOnlyTheRecipientCanUpdateIt() {
        var recipient = user("recipient");
        var actor = user("actor");
        var type = NotificationType.USER_FOLLOWED;
        var item = notifications.save(new NotificationEntity(recipient, actor, type, recipient.getId()));
        var now = Instant.now();

        assertThat(notifications.markRead(actor.getId(), item.getId(), now)).isZero();
        assertThat(notifications.dismiss(actor.getId(), item.getId(), now)).isZero();
        assertThat(notifications.countByRecipient_IdAndReadAtIsNullAndDismissedAtIsNull(recipient.getId())).isEqualTo(1);
        assertThat(notifications.dismiss(recipient.getId(), item.getId(), now)).isEqualTo(1);
        assertThat(notifications.countByRecipient_IdAndReadAtIsNullAndDismissedAtIsNull(recipient.getId())).isZero();
        assertThat(notifications.existsById(item.getId())).isTrue();

        var second = notifications.save(new NotificationEntity(recipient, actor, type, item.getId() + 100));
        assertThat(notifications.markRead(recipient.getId(), second.getId(), now)).isEqualTo(1);
        assertThat(notifications.markRead(recipient.getId(), second.getId(), now)).isZero();
        var page = PageRequest.of(0, 20);
        assertThat(notifications.findByRecipient_IdAndDismissedAtIsNullAndIdLessThanOrderByIdDesc(
                recipient.getId(), Long.MAX_VALUE, page).getContent()).extracting(NotificationEntity::getId)
                .containsExactly(second.getId());
    }

    private UserEntity user(String sub) {
        var user = new UserEntity();
        user.setKeycloakSub(sub);
        return entities.persist(user);
    }

    private ReviewEntity rating(int value) {
        var review = new ReviewEntity();
        review.setRating(value);
        return review;
    }
}

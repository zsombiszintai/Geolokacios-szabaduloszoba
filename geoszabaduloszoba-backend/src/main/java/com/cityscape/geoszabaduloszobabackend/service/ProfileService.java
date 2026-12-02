package com.cityscape.geoszabaduloszobabackend.service;

import com.cityscape.geoszabaduloszobabackend.model.entity.AdventureEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.AbandonedAdventureEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.CompletedAdventureEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.ReviewEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.UserEntity;
import com.cityscape.geoszabaduloszobabackend.model.view.UserAdventureStatistics;
import com.cityscape.geoszabaduloszobabackend.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.BeanUtils;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.cityscape.geoszabaduloszobabackend.model.domain.UserSummary;
import com.cityscape.geoszabaduloszobabackend.model.domain.ReviewedAdventure;
import java.util.Collections;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProfileService {
    private static final String PUBLIC = "PUBLIC";

    private final UserAdventureStatisticsRepository statsRepository;
    private final AdventureRepository adventureRepository;
    private final ListRepository listRepository;
    private final CompletedAdventureRepository completedRepository;
    private final AbandonedAdventureRepository abandonedRepository;
    private final ReviewRepository reviewRepository;
    private final FollowRepository followRepository;
    private final AvatarStorageService avatarStorageService;
    private final UserService userService;
    private final KeycloakAdminService keycloakAdminService;
    private final NotificationRepository notificationRepository;

    @Transactional
    public UserAdventureStatistics getMyStats() {
        UserEntity currentUser = userService.getOrCreateCurrentUser();

        var profile = buildProfile(currentUser.getKeycloakSub(), userService.getCurrentUsername());
        profile.setNotificationCount(notificationRepository.countByRecipient_IdAndReadAtIsNullAndDismissedAtIsNull(currentUser.getId()));
        return profile;
    }

    @Transactional(readOnly = true)
    public UserAdventureStatistics getUserStats(String username) {
        var keycloakUser = keycloakAdminService.getByUsername(username);

        UserAdventureStatistics profile = buildProfile(
                keycloakUser.getId(),
                keycloakUser.getUsername()
        );
        String sub = keycloakUser.getId();
        if (!sub.equals(userService.getCurrentUserId())) {
            profile.setOwnedCount(adventureRepository.countByCreatorKeycloakSubAndStatus(sub, PUBLIC));
            profile.setCompletedCount(completedRepository.countByUserKeycloakSubAndAdventureStatus(sub, PUBLIC));
            profile.setAbandonedCount(abandonedRepository.countByUserKeycloakSubAndAdventureStatus(sub, PUBLIC));
            profile.setRatedCount(reviewRepository.countByUserKeycloakSubAndAdventureStatusAndRatingIsNotNull(sub, PUBLIC));
            profile.setReviewsCount(reviewRepository.countByUserKeycloakSubAndAdventureStatus(sub, PUBLIC));
        }
        return profile;
    }

    private UserAdventureStatistics buildProfile(
            String keycloakSub,
            String username
    ) {
        UserAdventureStatistics storedStats =
                statsRepository.findByKeycloakSub(keycloakSub)
                        .orElseThrow(() -> new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Ehhez a felhasználóhoz nincs helyi profilstatisztika."
                        ));

        UserAdventureStatistics response = new UserAdventureStatistics();
        BeanUtils.copyProperties(storedStats, response);

        response.setUsername(username);
        response.setProfilePictureUrl(
                formatAvatarUrl(storedStats.getProfilePictureUrl())
        );

        return response;
    }

    @Transactional(readOnly = true)
    public List<?> getListByType(
            String username,
            String type
    ) {
        String currentSub = userService.getCurrentUserId();
        String targetSub = currentSub;

        if (username != null && !username.isBlank()) {
            targetSub = keycloakAdminService
                    .getByUsername(username)
                    .getId();
        }

        boolean ownProfile = currentSub.equals(targetSub);
        return switch (type) {
            case "lists" -> listRepository.findAllByCreatorKeycloakSub(targetSub);

            case "completed-adventure" -> (ownProfile
                    ? completedRepository.findAllByUserKeycloakSub(targetSub)
                    : completedRepository.findAllByUserKeycloakSubAndAdventureStatus(targetSub, PUBLIC)).stream()
                    .map(CompletedAdventureEntity::getAdventure)
                    .toList();

            case "abandoned-adventure" -> (ownProfile
                    ? abandonedRepository.findAllByUserKeycloakSub(targetSub)
                    : abandonedRepository.findAllByUserKeycloakSubAndAdventureStatus(targetSub, PUBLIC)).stream()
                    .map(AbandonedAdventureEntity::getAdventure)
                    .toList();

            case "created" -> ownProfile
                    ? adventureRepository.findAllByCreatorKeycloakSub(targetSub)
                    : adventureRepository.findAllByCreatorKeycloakSubAndStatus(targetSub, PUBLIC);

            case "rated" -> ownProfile
                    ? reviewRepository.findAllByUserKeycloakSubAndRatingIsNotNull(targetSub)
                    : reviewRepository.findAllByUserKeycloakSubAndAdventureStatusAndRatingIsNotNull(targetSub, PUBLIC);

            case "reviewed" -> (ownProfile
                    ? reviewRepository.findAllByUserKeycloakSub(targetSub)
                    : reviewRepository.findAllByUserKeycloakSubAndAdventureStatus(targetSub, PUBLIC)).stream()
                    .map(review -> new ReviewedAdventure(review.getAdventure(), review.getReviewText())).toList();

            case "followers" -> followRepository.findAllByFollowedKeycloakSub(targetSub).stream()
                    .map(follow -> toUserResult(follow.getFollower()))
                    .toList();

            case "following" -> followRepository.findAllByFollowerKeycloakSub(targetSub).stream()
                    .map(follow -> toUserResult(follow.getFollowed()))
                    .toList();
            default -> Collections.emptyList();
        };
    }


    private UserSummary toUserResult(UserEntity user) {
        return new UserSummary(
                user.getId(),
                resolveUsername(user),
                user.getProfileDescription(),
                formatAvatarUrl(user.getProfilePictureUrl())
        );
    }

    private String formatAvatarUrl(String urlOrKey) {
        if (urlOrKey == null
                || urlOrKey.isBlank()
                || "/images/default-avatar.png".equals(urlOrKey)
                || "images/default-avatar.png".equals(urlOrKey)) {
            return null;
        }
        if (urlOrKey.startsWith("http")) {
            return urlOrKey;
        }
        return avatarStorageService.publicUrl(urlOrKey);
    }

    private String resolveUsername(UserEntity user) {
        String sub = user.getKeycloakSub();

        if (sub == null || sub.isBlank()) {
            log.warn(
                    "Hiányzó Keycloak-azonosító a követési listában. userId={}",
                    user.getId()
            );
            return "Nem elérhető felhasználó";
        }

        try {
            return keycloakAdminService.getUsername(sub);
        } catch (ResponseStatusException exception) {
            if (exception.getStatusCode().value() != 404) {
                throw exception;
            }

            log.warn(
                    "Keycloak-felhasználó lekérdezése 404-et adott. userId={}, sub={}",
                    user.getId(),
                    sub
            );

            return "Nem elérhető felhasználó";
        }
    }
}

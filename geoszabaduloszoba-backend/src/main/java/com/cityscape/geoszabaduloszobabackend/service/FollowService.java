package com.cityscape.geoszabaduloszobabackend.service;

import com.cityscape.geoszabaduloszobabackend.model.entity.FollowEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.UserEntity;
import com.cityscape.geoszabaduloszobabackend.model.enums.NotificationType;
import com.cityscape.geoszabaduloszobabackend.repository.FollowRepository;
import com.cityscape.geoszabaduloszobabackend.repository.UserRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class FollowService {
    private final UserService userService;

    private final FollowRepository followRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;

    @Transactional
    public void followUser(Long followedId) {
        String followerSub = userService.getCurrentUserId();
        UserEntity follower = userRepository.findByKeycloakSub(followerSub)
                .orElseThrow(() -> new RuntimeException("Follower not found"));
        UserEntity followed = userRepository.findById(followedId)
                .orElseThrow(() -> new RuntimeException("Followed user not found"));

        if (follower.getId().equals(followedId)) {
            throw new RuntimeException("Nem követheted saját magadat!");
        }

        if (!followRepository.existsByFollowerAndFollowed(follower, followed)) {
            FollowEntity follow = FollowEntity.builder()
                    .follower(follower)
                    .followed(followed)
                    .createdAt(LocalDateTime.now())
                    .build();
            followRepository.save(follow);
            notificationService.notifyUser(followed, follower, NotificationType.USER_FOLLOWED, followedId);
        }
    }

    @Transactional
    public void unfollowUser(Long followedId) {
        String followerSub = userService.getCurrentUserId();
        UserEntity follower = userRepository.findByKeycloakSub(followerSub)
                .orElseThrow(() -> new RuntimeException("Follower not found"));
        UserEntity followed = userRepository.findById(followedId)
                .orElseThrow(() -> new RuntimeException("Followed user not found"));

        followRepository.deleteByFollowerAndFollowed(follower, followed);
    }

    public boolean isFollowing(Long followedId) {
        String followerSub = userService.getCurrentUserId();
        return userRepository.findByKeycloakSub(followerSub)
                .map(follower -> {
                    UserEntity followed = userRepository.findById(followedId).orElse(null);
                    return followed != null && followRepository.existsByFollowerAndFollowed(follower, followed);
                }).orElse(false);
    }
}

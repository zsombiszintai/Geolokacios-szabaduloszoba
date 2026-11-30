package com.cityscape.geoszabaduloszobabackend.model.view;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Immutable;

@Entity
@Immutable
@Getter
@Setter
@Table(name = "user_adventure_statistics")
public class UserAdventureStatistics {
    @Id
    @Column(name = "user_id")
    private Long id;

    private String keycloakSub;
    private String username;

    @Column(name = "points")
    private Integer points;

    @Column(name = "profile_picture_url")
    private String profilePictureUrl;

    @Column(name = "profile_description")
    private String profileDescription;

    private Long completedCount;
    private Long abandonedCount;
    private Long ownedCount;
    private Long ratedCount;
    private Long reviewsCount;
    private Long followerCount;
    private Long followingCount;
    private Long listCount;

    @Transient
    @JsonProperty("notification_count")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Long notificationCount;
}

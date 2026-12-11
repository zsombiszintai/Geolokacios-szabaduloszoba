package com.cityscape.geoszabaduloszobabackend;

import com.cityscape.geoszabaduloszobabackend.model.entity.AdventureEntity;
import com.cityscape.geoszabaduloszobabackend.repository.*;
import com.cityscape.geoszabaduloszobabackend.service.AvatarStorageService;
import com.cityscape.geoszabaduloszobabackend.service.KeycloakAdminService;
import com.cityscape.geoszabaduloszobabackend.service.ProfileService;
import com.cityscape.geoszabaduloszobabackend.service.UserService;
import org.junit.jupiter.api.Test;
import org.keycloak.representations.idm.UserRepresentation;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class ProfileServiceTest {
    @Test
    void profilesUsePublicQueriesForCreatedAdventures() {
        UserService users = mock(UserService.class);
        KeycloakAdminService keycloak = mock(KeycloakAdminService.class);
        AdventureRepository adventures = mock(AdventureRepository.class);
        CompletedAdventureRepository completed = mock(CompletedAdventureRepository.class);
        ReviewRepository reviews = mock(ReviewRepository.class);
        ProfileService profiles = new ProfileService(mock(UserAdventureStatisticsRepository.class), adventures,
                mock(ListRepository.class), completed, reviews, mock(FollowRepository.class),
                mock(AvatarStorageService.class), users, keycloak, mock(NotificationRepository.class));

        UserRepresentation creator = new UserRepresentation();
        creator.setId("creator-sub");
        when(keycloak.getByUsername("creator")).thenReturn(creator);
        when(users.getCurrentUserId()).thenReturn("viewer-sub");

        AdventureEntity published = new AdventureEntity();
        published.setStatus("PUBLIC");
        when(adventures.findAllByCreatorKeycloakSubAndStatus("creator-sub", "PUBLIC")).thenReturn(List.of(published));

        assertEquals(List.of(published), profiles.getListByType("creator", "created"));
        profiles.getListByType("creator", "completed-adventure");
        profiles.getListByType("creator", "rated");
        profiles.getListByType("creator", "reviewed");


        when(users.getCurrentUserId()).thenReturn("creator-sub");

        assertEquals(List.of(published), profiles.getListByType(null, "created"));
        profiles.getListByType(null, "completed-adventure");
        profiles.getListByType(null, "rated");
        profiles.getListByType(null, "reviewed");
        verify(reviews, times(2)).findAllByUserKeycloakSubAndAdventureStatusAndRatingIsNotNull("creator-sub", "PUBLIC");
        verify(reviews, times(2)).findAllByUserKeycloakSubAndAdventureStatus("creator-sub", "PUBLIC");
        verify(completed, org.mockito.Mockito.times(2))
                .findAllByUserKeycloakSubAndAdventureStatus("creator-sub", "PUBLIC");
    }
}

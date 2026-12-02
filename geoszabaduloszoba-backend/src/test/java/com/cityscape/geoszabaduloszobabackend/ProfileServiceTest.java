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
    void anotherUsersProfileUsesPublicAdventureQueries() {
        UserService users = mock(UserService.class);
        KeycloakAdminService keycloak = mock(KeycloakAdminService.class);
        AdventureRepository adventures = mock(AdventureRepository.class);
        CompletedAdventureRepository completed = mock(CompletedAdventureRepository.class);
        AbandonedAdventureRepository abandoned = mock(AbandonedAdventureRepository.class);
        ReviewRepository reviews = mock(ReviewRepository.class);
        ProfileService profiles = new ProfileService(mock(UserAdventureStatisticsRepository.class), adventures,
                mock(ListRepository.class), completed, abandoned, reviews, mock(FollowRepository.class),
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
        profiles.getListByType("creator", "abandoned-adventure");
        profiles.getListByType("creator", "rated");
        profiles.getListByType("creator", "reviewed");

        verify(completed).findAllByUserKeycloakSubAndAdventureStatus("creator-sub", "PUBLIC");
        verify(abandoned).findAllByUserKeycloakSubAndAdventureStatus("creator-sub", "PUBLIC");
        verify(reviews).findAllByUserKeycloakSubAndAdventureStatusAndRatingIsNotNull("creator-sub", "PUBLIC");
        verify(reviews).findAllByUserKeycloakSubAndAdventureStatus("creator-sub", "PUBLIC");
        verify(adventures, never()).findAllByCreatorKeycloakSub("creator-sub");

        AdventureEntity draft = new AdventureEntity();
        draft.setStatus("DRAFT");
        when(adventures.findAllByCreatorKeycloakSub("creator-sub")).thenReturn(List.of(published, draft));
        when(users.getCurrentUserId()).thenReturn("creator-sub");

        assertEquals(List.of(published, draft), profiles.getListByType(null, "created"));
    }
}

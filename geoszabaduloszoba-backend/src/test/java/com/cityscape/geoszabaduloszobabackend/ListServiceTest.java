package com.cityscape.geoszabaduloszobabackend;

import com.cityscape.geoszabaduloszobabackend.model.entity.*;
import com.cityscape.geoszabaduloszobabackend.repository.*;
import com.cityscape.geoszabaduloszobabackend.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mock;

@DataJpaTest(properties = {
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.datasource.password=", "spring.jpa.show-sql=false"
})
class ListServiceTest {
    @Autowired jakarta.persistence.EntityManager entityManager;
    @Autowired ListRepository lists;
    @Autowired AdventureRepository adventures;
    @Autowired UserRepository users;
    @Autowired NotificationRepository notifications;
    @Autowired FollowRepository follows;

    @Test
    void editKeepsIdAndReplacesAdventuresOnlyForOwner() {
        var owner = new UserEntity();
        owner.setKeycloakSub("owner");
        users.save(owner);
        var current = mock(UserService.class);
        org.mockito.Mockito.when(current.getOrCreateCurrentUser()).thenReturn(owner);
        org.mockito.Mockito.when(current.getCurrentUserId()).thenReturn("owner");
        var service = new ListService(current, lists, adventures, new NotificationService(notifications, follows));
        var first = new AdventureEntity();
        first.setCreator(owner);
        first.setTitle("First");
        var second = new AdventureEntity();
        second.setCreator(owner);
        second.setTitle("Second");
        var oldIds = List.of(adventures.save(first).getId());
        var newIds = List.of(adventures.save(second).getId());
        var id = service.createList("Trips", "", oldIds).getId();
        lists.flush();
        entityManager.clear();
        service.updateList(id, "Trips", "Edited", newIds);
        lists.flush();
        entityManager.clear();
        var edited = service.getListForEditing(id);
        assertThat(edited.getDescription()).isEqualTo("Edited");
        assertThat(edited.getAdventures()).extracting(AdventureEntity::getId).containsExactlyElementsOf(newIds);
        assertThat(service.updateList(id, "Renamed", "", newIds).getId()).isEqualTo(id);
        assertThat(lists.count()).isOne();
        org.mockito.Mockito.when(current.getCurrentUserId()).thenReturn("stranger");
        assertThatThrownBy(() -> service.updateList(id, "Other", "", oldIds))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void firstSaveCreatesLocalUserAndRejectsDuplicateTitle() {
        var owner = new UserEntity();
        owner.setKeycloakSub("owner");
        var adventure = new AdventureEntity();
        adventure.setCreator(users.save(owner));
        adventure.setTitle("Walk");
        var ids = List.of(adventures.save(adventure).getId());
        var service = new ListService(new UserService(users, mock(KeycloakAdminService.class)),
                lists, adventures, new NotificationService(notifications, follows));
        var jwt = Jwt.withTokenValue("test").header("alg", "none").subject("new-user").build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
        try {
            var saved = service.createList(" Trips ", "", ids);
            lists.flush();
            assertThat(saved.getCreator().getKeycloakSub()).isEqualTo("new-user");
            assertThat(saved.getAdventures()).containsExactly(adventure);
            assertThatThrownBy(() -> service.createList("Trips", "", ids))
                    .isInstanceOfSatisfying(ResponseStatusException.class,
                            e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
            assertThat(lists.count()).isOne();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}

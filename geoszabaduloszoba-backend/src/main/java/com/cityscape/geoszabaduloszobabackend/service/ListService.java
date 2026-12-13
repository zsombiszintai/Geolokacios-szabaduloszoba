package com.cityscape.geoszabaduloszobabackend.service;


import com.cityscape.geoszabaduloszobabackend.model.entity.AdventureEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.ListEntity;
import com.cityscape.geoszabaduloszobabackend.model.entity.UserEntity;
import com.cityscape.geoszabaduloszobabackend.model.enums.NotificationType;
import com.cityscape.geoszabaduloszobabackend.repository.AdventureRepository;
import com.cityscape.geoszabaduloszobabackend.repository.ListRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ListService {
    private final UserService userService;
    private final ListRepository listRepository;
    private final AdventureRepository adventureRepository;
    private final NotificationService notificationService;

    @Transactional
    public ListEntity createList(String title, String description, List<Long> adventureIds) {
        ListEntity list = new ListEntity();
        applyChanges(list, title, description, adventureIds);
        UserEntity creator = userService.getOrCreateCurrentUser();
        list.setCreator(creator);
        ListEntity saved = listRepository.save(list);
        notificationService.notifyFollowers(creator, NotificationType.LIST_CREATED, saved.getId());
        return saved;
    }

    @Transactional
    public ListEntity updateList(Long listId, String title, String description, List<Long> adventureIds) {
        ListEntity list = getListForEditing(listId);
        applyChanges(list, title, description, adventureIds);
        return list;
    }

    private void applyChanges(ListEntity list, String title, String description, List<Long> adventureIds) {
        if (title == null || title.isBlank() || title.strip().length() > 50
                || (description != null && description.length() > 500)
                || adventureIds == null || adventureIds.isEmpty()
                || adventureIds.stream().anyMatch(id -> id == null || id <= 0)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Érvénytelen listaadatok.");
        }
        title = title.strip();
        if (!title.equals(list.getTitle()) && listRepository.existsByTitle(title)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ez a listanév már foglalt.");
        }
        var ids = adventureIds.stream().distinct().toList();
        List<AdventureEntity> adventures = adventureRepository.findAllById(ids);
        if (adventures.size() != ids.size()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "A kiválasztott kaland nem található.");
        }
        list.setTitle(title);
        list.setDescription(description);
        list.getAdventures().clear();
        list.getAdventures().addAll(adventures);
    }

    @Transactional
    public void addAdventureToList(Long listId, Long adventureId) {
        String keycloakSub = userService.getCurrentUserId();
        ListEntity list = listRepository.findById(listId)
                .orElseThrow(() -> new RuntimeException("A lista nem található"));

        if (!list.getCreator().getKeycloakSub().equals(keycloakSub)) {
            throw new RuntimeException("Nincs jogosultságod módosítani ezt a listát");
        }

        AdventureEntity adventure = adventureRepository.findById(adventureId)
                .orElseThrow(() -> new RuntimeException("A kaland nem található"));

        if (!list.getAdventures().contains(adventure)) {
            list.getAdventures().add(adventure);
            listRepository.save(list);
        }
    }

    @Transactional
    public List<ListEntity> getMyLists() {
        return listRepository.findAllByCreatorKeycloakSub(userService.getCurrentUserId());
    }

    @Transactional
    public void removeAdventureFromList(Long listId, Long adventureId) {
        String keycloakSub = userService.getCurrentUserId();
        ListEntity list = listRepository.findById(listId)
                .orElseThrow(() -> new RuntimeException("A lista nem található"));

        if (!list.getCreator().getKeycloakSub().equals(keycloakSub)) {
            throw new RuntimeException("Nincs jogosultságod módosítani ezt a listát");
        }

        AdventureEntity adventure = adventureRepository.findById(adventureId)
                .orElseThrow(() -> new RuntimeException("A kaland nem található"));

        if (list.getAdventures().contains(adventure)) {
            list.getAdventures().remove(adventure);
            listRepository.save(list);
        }
    }

    @Transactional
    public ListEntity getListForEditing(Long listId) {
        String sub = userService.getCurrentUserId();
        ListEntity list = getListDetails(listId);
        if (!list.getCreator().getKeycloakSub().equals(sub)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Nincs jogosultságod a lista szerkesztéséhez!");
        }
        return list;
    }

    @Transactional
    public ListEntity getListDetails(Long listId) {
        return listRepository.findById(listId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "A lista nem található."));
    }
}

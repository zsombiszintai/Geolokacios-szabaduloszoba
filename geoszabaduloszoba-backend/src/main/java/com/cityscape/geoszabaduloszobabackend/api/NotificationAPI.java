package com.cityscape.geoszabaduloszobabackend.api;

import com.cityscape.geoszabaduloszobabackend.model.enums.NotificationType;
import com.cityscape.geoszabaduloszobabackend.repository.NotificationRepository;
import com.cityscape.geoszabaduloszobabackend.service.KeycloakAdminService;
import com.cityscape.geoszabaduloszobabackend.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;

@RestController
@RequestMapping("/notifications")
@RequiredArgsConstructor
public class NotificationAPI {
    private final NotificationRepository notifications;
    private final UserService users;
    private final KeycloakAdminService keycloak;

    public record NotificationItem(Long id, NotificationType type, String actorUsername,
                                   Instant createdAt, Instant readAt, String subjectTitle) {}
    public record Inbox(List<NotificationItem> items, Long nextBefore, long unreadCount) {}
    public record UnreadCount(long unreadCount) {}

    @GetMapping
    public Inbox list(@RequestParam(required = false) Long before) {
        var recipient = users.getOrCreateCurrentUser();
        var page = notifications.findByRecipient_IdAndDismissedAtIsNullAndIdLessThanOrderByIdDesc(
                recipient.getId(), before == null ? Long.MAX_VALUE : before, PageRequest.of(0, 20));
        var count = notifications.countByRecipient_IdAndReadAtIsNullAndDismissedAtIsNull(recipient.getId());
        var actorNames = new HashMap<String, String>();
        var items = page.getContent().stream()
                .map(row -> new NotificationItem(row.getId(), row.getType(),
                        row.getType().isReportOutcome() ? null
                                : actorNames.computeIfAbsent(row.getActor().getKeycloakSub(), this::actorName),
                        row.getCreatedAt(), row.getReadAt(), row.getSubjectTitle()))
                .toList();
        Long nextBefore = page.hasNext() ? items.get(items.size() - 1).id() : null;
        return new Inbox(items, nextBefore, count);
    }

    @PutMapping("/{id}/read")
    @Transactional
    public UnreadCount read(@PathVariable Long id) {
        var recipientId = users.getOrCreateCurrentUser().getId();
        notifications.markRead(recipientId, id, Instant.now());
        return unreadCount(recipientId);
    }

    @DeleteMapping("/{id}")
    @Transactional
    public UnreadCount dismiss(@PathVariable Long id) {
        var recipientId = users.getOrCreateCurrentUser().getId();
        notifications.dismiss(recipientId, id, Instant.now());
        return unreadCount(recipientId);
    }

    private UnreadCount unreadCount(Long recipientId) {
        return new UnreadCount(notifications.countByRecipient_IdAndReadAtIsNullAndDismissedAtIsNull(recipientId));
    }

    private String actorName(String subject) {
        try {
            return keycloak.getUsername(subject);
        } catch (ResponseStatusException exception) {
            return "";
        }
    }
}

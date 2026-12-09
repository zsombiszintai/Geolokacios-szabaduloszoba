package com.cityscape.geoszabaduloszobabackend.service;

import com.cityscape.geoszabaduloszobabackend.model.domain.GameUpdate;
import com.cityscape.geoszabaduloszobabackend.model.domain.GameUpdate.StationAdvance;
import com.cityscape.geoszabaduloszobabackend.model.entity.*;
import com.cityscape.geoszabaduloszobabackend.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class GameSaveTest {
    private final AbandonedAdventureRepository sessions = mock(AbandonedAdventureRepository.class);
    private final StationRepository stations = mock(StationRepository.class);
    private final AbandonedAdventureEntity session = new AbandonedAdventureEntity();
    private GameService games;

    @BeforeEach
    void setUp() {
        var user = new UserEntity();
        user.setId(7L);
        user.setKeycloakSub("player");

        var adventure = new AdventureEntity();
        adventure.setId(3L);

        session.setId(1L);
        session.setUser(user);
        session.setAdventure(adventure);
        session.setLastStationId(10L);

        var first = StationEntity.builder().id(10L).adventure(adventure).seqNumber(1).build();
        var last = StationEntity.builder().id(11L).adventure(adventure).seqNumber(2).isLastStation(true).build();

        var users = mock(UserService.class);
        when(users.getCurrentUserId()).thenReturn("player");
        when(sessions.lockSession(1L)).thenReturn(Optional.of(1L));
        when(sessions.findById(1L)).thenReturn(Optional.of(session));
        when(sessions.save(session)).thenReturn(session);
        when(stations.findById(10L)).thenReturn(Optional.of(first));
        when(stations.findByAdventureIdAndSeqNumber(3L, 2)).thenReturn(Optional.of(last));
        games = new GameService(users, sessions, mock(CompletedAdventureRepository.class),
                stations, mock(UserRepository.class), mock(AdventureRepository.class),
                new GameSaveSigner(""));
    }

    @Test
    void deletesThePlayersUnfinishedSave() {
        games.deleteAbandonedGame(1L);
        verify(sessions).delete(session);
    }

    @Test
    void rejectsDeletingAnotherPlayersSave() {
        session.getUser().setKeycloakSub("other-player");
        assertThatThrownBy(() -> games.deleteAbandonedGame(1L))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
        verify(sessions, never()).delete(session);
    }

    @Test
    void rejectsDeletingACompletedSave() {
        session.setCompleted(true);
        assertThatThrownBy(() -> games.deleteAbandonedGame(1L))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        verify(sessions, never()).delete(session);
    }

    @Test
    void appliesAnOfflineAdvanceAndAcknowledgesAnIdenticalRetryOnce() {
        var advance = new StationAdvance(10L, 1, false);
        var request = new GameUpdate(1L, 0L, games.sign(session), UUID.randomUUID(), 0, 5.0, List.of(advance));

        var saved = games.updateActiveGame(request);
        assertThat(saved.getLastStationId()).isEqualTo(11L);
        assertThat(saved.getPoints()).isEqualTo(3);
        assertThat(games.version(saved)).isEqualTo(1);
        assertThat(games.sign(saved)).isNotEqualTo(request.signature());

        assertThat(games.updateActiveGame(request)).isSameAs(saved);
        verify(sessions, times(1)).save(session);
    }

    @Test
    void rejectsTamperedAndStaleCheckpoints() {
        String original = games.sign(session);
        var tampered = new GameUpdate(1L, 0L, original + "x", UUID.randomUUID(), 0, 5.0, List.of());
        assertThatThrownBy(() -> games.updateActiveGame(tampered))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        verify(sessions, never()).save(session);

        games.updateActiveGame(new GameUpdate(1L, 0L, original, UUID.randomUUID(), 0, 5.0, List.of()));
        var stale = new GameUpdate(1L, 0L, original, UUID.randomUUID(), 0, 7.0, List.of());
        assertThatThrownBy(() -> games.updateActiveGame(stale))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void rejectsAnAdvanceOutOfOrderEvenWithAValidSignature() {
        var request = new GameUpdate(1L, 0L, games.sign(session), UUID.randomUUID(), 0, 5.0,
                List.of(new StationAdvance(11L, 0, false)));
        assertThatThrownBy(() -> games.updateActiveGame(request))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        verify(sessions, never()).save(session);
    }

    @Test
    void pauseUsesServerTimeAndResumeExcludesThePausedPeriod() {
        session.setStartedAt(LocalDateTime.now().minusMinutes(5));
        var request = new GameUpdate(1L, 0L, games.sign(session), UUID.randomUUID(), 0, 5.0, List.of());

        assertThat(games.elapsedTime(session)).isGreaterThanOrEqualTo(300);
        games.pauseGame(request);
        int elapsedAtExit = session.getElapsedSec();
        assertThat(elapsedAtExit).isGreaterThanOrEqualTo(300);

        session.setStartedAt(LocalDateTime.now().minusMinutes(10));
        assertThat(games.elapsedTime(session)).isEqualTo(elapsedAtExit);
        assertThat(games.pauseGame(request).getSaveVersion()).isEqualTo(1L);

        games.resumeGame(1L, false);
        assertThat(games.elapsedTime(session)).isBetween(elapsedAtExit, elapsedAtExit + 5);
    }

    @Test
    void continueFromSavedGamesUsesTheCheckpointEvenWhenTheOldClockWasRunning() {
        session.setStartedAt(LocalDateTime.now().minusMinutes(15));
        session.setElapsedSec(75);

        assertThat(games.elapsedTime(games.resumeGame(1L, false))).isGreaterThanOrEqualTo(900);
        assertThat(games.elapsedTime(games.resumeGame(1L, true))).isBetween(75, 80);
    }
}

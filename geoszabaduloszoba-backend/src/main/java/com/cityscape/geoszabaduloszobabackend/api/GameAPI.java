package com.cityscape.geoszabaduloszobabackend.api;

import org.springframework.http.HttpStatus;

import com.cityscape.geoszabaduloszobabackend.model.dto.ActiveGameDTO;
import com.cityscape.geoszabaduloszobabackend.model.dto.GameSessionDTO;
import com.cityscape.geoszabaduloszobabackend.model.entity.AbandonedAdventureEntity;
import com.cityscape.geoszabaduloszobabackend.service.GameService;
import com.cityscape.geoszabaduloszobabackend.api.mapper.ApiMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/game")
@RequiredArgsConstructor
public class GameAPI {
    private final GameService gameService;
    private final ApiMapper apiMapper;

    @PostMapping("/update")
    public GameSessionDTO updateStatus(
            @RequestBody ActiveGameDTO dto) {
        var session = gameService.updateActiveGame(apiMapper.toGameUpdate(dto));
        return checkpoint(session);
    }

    @PostMapping("/finish")
    public void finish(
            @RequestBody ActiveGameDTO dto) {
        gameService.finishGame(apiMapper.toGameUpdate(dto));
    }

    @PostMapping("/start/{adventureId}")
    public Long start(@PathVariable Long adventureId) {
        return gameService.startGame(adventureId);
    }

    @GetMapping("/session/{sessionId}")
    public GameSessionDTO getSession(
            @PathVariable("sessionId") Long sessionId) {
        var session = gameService.getSession(sessionId);
        return checkpoint(session);
    }

    @DeleteMapping("/session/{sessionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAbandonedGame(@PathVariable("sessionId") Long sessionId) {
        gameService.deleteAbandonedGame(sessionId);
    }

    @PostMapping("/session/{sessionId}/resume")
    public GameSessionDTO resume(@PathVariable Long sessionId,
                                 @RequestParam(defaultValue = "false") boolean fromCheckpoint) {
        return checkpoint(gameService.resumeGame(sessionId, fromCheckpoint));
    }

    @PostMapping("/pause")
    public GameSessionDTO pause(@RequestBody ActiveGameDTO dto) {
        return checkpoint(gameService.pauseGame(apiMapper.toGameUpdate(dto)));
    }

    private GameSessionDTO checkpoint(AbandonedAdventureEntity session) {
        return apiMapper.toDto(session, gameService.version(session), gameService.sign(session),
                gameService.elapsedTime(session));
    }
}

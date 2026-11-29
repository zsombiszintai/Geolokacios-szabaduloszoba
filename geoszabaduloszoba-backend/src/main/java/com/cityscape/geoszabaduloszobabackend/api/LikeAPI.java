package com.cityscape.geoszabaduloszobabackend.api;

import com.cityscape.geoszabaduloszobabackend.model.dto.LikedItemDTO;
import com.cityscape.geoszabaduloszobabackend.model.enums.LikeType;
import com.cityscape.geoszabaduloszobabackend.service.LikeService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/likes")
@RequiredArgsConstructor
public class LikeAPI {
    private final LikeService likeService;

    @GetMapping("/mine/{type}")
    public List<LikedItemDTO> getMyLikes(@PathVariable LikeType type) {
        return likeService.getMyLikes(type);
    }

    @GetMapping("/{type}/{likedId}")
    public boolean isLiked(@PathVariable LikeType type, @PathVariable Long likedId) {
        return likeService.isLiked(type, likedId);
    }

    @PutMapping("/{type}/{likedId}")
    public ResponseEntity<Long> like(@PathVariable LikeType type, @PathVariable Long likedId,
                                     @RequestParam(defaultValue = "false") boolean includeCount) {
        likeService.like(type, likedId);
        return mutationResponse(type, likedId, includeCount);
    }

    @DeleteMapping("/{type}/{likedId}")
    public ResponseEntity<Long> unlike(@PathVariable LikeType type, @PathVariable Long likedId,
                                       @RequestParam(defaultValue = "false") boolean includeCount) {
        likeService.unlike(type, likedId);
        return mutationResponse(type, likedId, includeCount);
    }

    private ResponseEntity<Long> mutationResponse(LikeType type, Long likedId, boolean includeCount) {
        if (includeCount && type == LikeType.ADVENTURE) {
            return ResponseEntity.ok(likeService.getAdventureLikeCount(likedId));
        }
        return ResponseEntity.noContent().build();
    }
}

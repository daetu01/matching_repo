package com.sample.hobby.player.controller;

import com.sample.hobby.player.domain.Player;
import com.sample.hobby.player.repository.PlayerRepository;
import com.sample.hobby.player.service.MatchService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/match")
@RequiredArgsConstructor
public class MatchingController {

    private final PlayerRepository playerRepository;
    private final MatchService matchService;

    // 1. 매칭 대기열 등록 (유저가 버튼 누를 때)
    @PostMapping("/join")
    public ResponseEntity<String> joinQueue(@RequestBody Player player) {
        matchService.reqQueue(player);
        return ResponseEntity.ok(player.getName() + "님, 대기열 등록 완료!");
    }

    // 2. 매칭 엔진 실행 (관리자가 누르거나 스케줄러가 호출)
    @PostMapping("/run")
    public ResponseEntity<String> runMatching() {
        try {
            matchService.executeMatching();
            return ResponseEntity.ok("매칭 엔진이 성공적으로 실행되었습니다.");
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("엔진 실행 중 오류: " + e.getMessage());
        }
    }

    // 3. 현재 매칭된 공격대 명단 조회
    @GetMapping("/groups")
    public List<Player> getMatchedGroups() {
        return playerRepository.findByIsMatchedTrue();
    }

}
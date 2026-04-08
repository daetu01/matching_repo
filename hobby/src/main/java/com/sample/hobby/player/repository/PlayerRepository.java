package com.sample.hobby.player.repository;

import com.sample.hobby.player.domain.Player;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PlayerRepository extends JpaRepository<Player, Long> {
    // 1. 아직 매칭되지 않은 유저 전체 조회 (C++ 엔진에 던질 데이터)
    List<Player> findByIsMatchedFalse();

    // 2. 특정 역할별로 아직 매칭 안 된 유저를 템렙 높은 순으로 조회
    List<Player> findByRoleAndIsMatchedFalseOrderByItemLevelDesc(String role);

    // 3. 매칭된 유저들만 초기화할 때 사용
    List<Player> findByIsMatchedTrue();

    Optional<Player> findByName(String name);
}

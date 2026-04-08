package com.sample.hobby.player.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import lombok.Getter;
import lombok.Setter;

@Entity
@Getter
@Setter
public class Player {
    @Id
    @GeneratedValue
    private Long id;
    private String name;
    private int itemLevel;
    private String role; // "Tank", "Healer", "Dealer"
    // 매칭 여부 (기본값 false)
    private boolean Matched = false;

    // 매칭된 그룹 번호 (나중에 결과 표시용)
    private Integer raidGroupId;
}

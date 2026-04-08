package com.sample.hobby.player.service;

import com.sample.hobby.player.domain.Player;
import com.sample.hobby.player.repository.PlayerRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.io.*;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class MatchService {
    private final RedisTemplate<String, String> redisTemplate;
    private final PlayerRepository playerRepository;

    /**
     * name을 받으면 name 기준으로 Player를 찾고
     * queue(redis)에 해당 유저를 넣으라고 req하는 함수
     * @param player
     */
    public void reqQueue(Player player) {

        // 이제 player 객체를 바로 사용 가능
        enrollPlayer(player);
    }

    /**
     * Player를 받으면 {Key(waiting_players), value (Id, Name, ItemLevel, Role)}로 redis에 저장.
     * @param player
     */
    public void enrollPlayer(Player player) {
        // Redis에 저장할 문자열 형태 생성
        String value = String.format("%d:%s:%d:%s",
                player.getId(),
                player.getName(),
                player.getItemLevel(),
                player.getRole());

        // "waiting_players"라는 Key의 리스트 맨 오른쪽에 추가
        redisTemplate.opsForList().rightPush("waiting_players", value);
    }

    /**
     *  redis에 있는 wating_players를 기반으로 queue.txt를 만든다.
     */
    public void createQueueFile() {
        // 2. Redis에서 "waiting_players" 리스트의 모든 데이터를 가져옴 (0부터 -1까지)
        List<String> players = redisTemplate.opsForList().range("waiting_players", 0, -1);

        if (players == null || players.isEmpty()) {
            System.out.println("대기열이 비어있어 파일을 생성하지 않습니다.");
            return;
        }

        // 3. 파일 쓰기 (try-with-resources 구문으로 안전하게 close)
        try (PrintWriter writer = new PrintWriter(new FileWriter("queue.txt"))) {
            for (String playerData : players) {
                // Redis 데이터 형식 -> "name:level:role"
                String[] data = playerData.split(":");

                if (data.length == 4) {
                    // C++ 엔진이 읽기 편하도록 공백으로 구분하여 저장: "Name Level Role"
                    writer.println(data[0] + " " + data[1] + " " + data[2] + " " + data[3]);
                }
            }
            System.out.println("queue.txt 생성 완료! 총 인원: " + players.size());
        } catch (IOException e) {
            System.err.println("파일 생성 중 오류 발생: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * 매칭된 유저를 redis에서 지우는 함수
     * @param id
     * @param name
     */
    public void removeFromRedis(String id, String name) {
        // 우리가 Redis에 저장한 포맷과 일치해야 합니다. (예: "123:Arthas:450:Tank")
        // 하지만 정확한 전체 문자열을 알기 어렵다면, 리스트 전체를 뒤져서 ID가 포함된 놈을 지워야 합니다.
        // 가장 속편한 방법은 C++이 results.txt에 Redis에 저장했던 원본 문자열을 그대로 써주는 것입니다.

        List<String> waitingPlayers = redisTemplate.opsForList().range("waiting_players", 0, -1);
        if (waitingPlayers != null) {
            for (String playerStr : waitingPlayers) {
                if (playerStr.startsWith(id + ":")) { // ID로 시작하는 문자열 찾기
                    redisTemplate.opsForList().remove("waiting_players", 1, playerStr);
                    break;
                }
            }
        }
    }

    public void updatePlayerInDb(String name, int currentGroupId) {
        // DB에 최종으로 저장하는 코드

    }


    /**
     * results 파일을 읽어서, 매칭 유저는 Redis에서 삭제, 최종 결과는 DB에 저장.
     */
    public void processResultsFile() {
        try (BufferedReader reader = new BufferedReader(new FileReader("results.txt"))) {
            String line;
            Integer currentGroupId = 0;

            while ((line = reader.readLine()) != null) {
                if (line.startsWith("RAID_GROUP_")) {
                    currentGroupId = Integer.parseInt(line.split("_")[2]);
                } else if (line.equals("END_GROUP") || line.equals("REMAINING_PLAYERS")) {
                    continue;
                } else {
                    // "Role Name Level" 파싱
                    String[] parts = line.split(" ");
                    String id = parts[0];
                    String name = parts[1];

                    // 매칭됐다고 상태 업데이트 코드.
                    updateMatchResults(name, currentGroupId);

                    // 1. 매칭된 유저는 Redis 대기열에서 삭제 (LREM 등 활용)
                    // 5. Redis에서 삭제 (가장 중요한 부분!)
                    // 한 줄씩 읽는 이유: 매칭된 사람만 골라서 정확히 지우기 위해
                    removeFromRedis(id, name);


                    // 2. 최종 결과는 DB(JPA)에 업데이트 (영구 보관용)
                    updatePlayerInDb(name, currentGroupId);
                }
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /**
     * C++ 파일을 실행하고 기다려준다.
     */
    public void executeMatching() {
        try {
            // 1. (선택) DB에서 유저 정보를 가져와 queue.txt를 먼저 작성합니다.
            // 이 로직을 별도 메서드로 분리하면 깔끔해요.
            createQueueFile();

            // 2. C++ 실행 파일(.exe) 위치 지정
            // 프로젝트 루트 폴더에 MatchEngine.exe가 있다고 가정합니다.
            ProcessBuilder pb = new ProcessBuilder("./MatchEngine.exe");

            // 3. 엔진 실행
            Process process = pb.start();

            // 4. 엔진이 일을 다 끝낼 때까지 자바가 기다려줍니다 (중요!)
            int exitCode = process.waitFor();

            if (exitCode == 0) {
                System.out.println("C++ 엔진이 성공적으로 매칭을 마쳤습니다.");
                // 5. 엔진이 만든 results.txt를 읽어서 DB를 업데이트합니다.
                processResultsFile();
            } else {
                System.err.println("엔진 실행 중 오류 발생. Exit Code: " + exitCode);
            }

        } catch (IOException | InterruptedException e) {
            e.printStackTrace();
            Thread.currentThread().interrupt();
        }
    }

    public void prepareQueueFile() {
        // 아직 매칭 안 된 유저들을 모두 가져옴
        List<Player> waitingList = playerRepository.findByIsMatchedFalse();

        // 이 데이터를 파일로 쓰면 됩니다 (이전 단계에서 만든 로직 활용)
        // 예: String line = p.getName() + " " + p.getItemLevel() + " " + p.getRole();
    }

    @Transactional
    public void updateMatchResults(String name, int groupId) {
        // 이름으로 유저를 찾아 매칭 상태 업데이트
        // 실제로는 ID로 찾는 것이 안전하지만, 예제상 이름으로 구현
        playerRepository.findByName(name).ifPresent(player -> {
            player.setMatched(true);
            player.setRaidGroupId(groupId);
        });
    }
}

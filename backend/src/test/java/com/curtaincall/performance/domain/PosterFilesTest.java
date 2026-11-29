package com.curtaincall.performance.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 공연 주기 생성의 작품 포스터 파일이 프론트엔드에 있는지 본다(Issue #96). 포스터 경로는 백엔드가 작품 데이터로 주고(spec 5),
 * 파일은 프론트엔드의 {@code public/posters/}에 있어 웹 서버가 같은 출처의 {@code /posters/...}로 준다(결정 0286).
 * 작품을 넣는 쪽이 파일도 함께 넣어야 병합한 뒤 그림이 없는 작품이 생기지 않는다. 파일이 없으면 화면은 기본 이미지로 바꾸므로 다른 테스트로는 드러나지 않는다.
 *
 * <p>테스트는 {@code backend/}에서 돈다. 저장소의 프론트엔드 폴더를 읽고, Gradle 입력으로 선언해 파일만 바뀌어도 다시 돈다({@code build.gradle}, 결정 0014와 같은 방식).
 */
class PosterFilesTest {

    private static final Path PUBLIC_DIR = Path.of("..", "frontend", "public");

    @Test
    @DisplayName("공연 주기 생성의 모든 작품 포스터(posterUrl)는 frontend/public 아래에 같은 경로의 파일이 있다")
    void everyProductionPosterFileExists() {
        assertThat(PerformanceSchedule.productions()).isNotEmpty().allSatisfy(production -> {
            Path file = PUBLIC_DIR.resolve(production.posterUrl().substring(1));
            assertThat(Files.isRegularFile(file)).as("%s의 포스터 %s", production.title(), file.toAbsolutePath().normalize()).isTrue();
        });
    }
}

package com.curtaincall.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Redis(대기열 저장소)는 모든 환경이 같은 판이다(결정 0612): 운영·스테이징 Compose, 로컬 compose.yaml, 통합 테스트({@link TestRedis}), E2E·k6 실행기(E2eRedis).
 * 판을 올릴 때 한 곳만 바꾸면 이 테스트가 실패한다. 판은 다이제스트로 고정한다.
 */
class RedisImageTest {

    private static final Pattern IMAGE = Pattern.compile("redis:[0-9][^\"\\s@]*@sha256:[0-9a-f]{64}");

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"../deploy/compose.prod.yaml", "../compose.yaml", "src/e2eRun/java/com/curtaincall/e2e/E2eRedis.java"})
    @DisplayName("Redis 이미지는 모든 환경에서 통합 테스트와 같은 판·다이제스트다")
    void sameImageEverywhere(String file) throws IOException {
        List<String> images = imagesIn(Path.of(file));
        assertThat(images).as(file).isNotEmpty().containsOnly(TestRedis.IMAGE);
    }

    private static List<String> imagesIn(Path file) throws IOException {
        Matcher matcher = IMAGE.matcher(Files.readString(file));
        return matcher.results().map(result -> result.group()).toList();
    }
}

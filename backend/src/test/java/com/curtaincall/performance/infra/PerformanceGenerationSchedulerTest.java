package com.curtaincall.performance.infra;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;

import com.curtaincall.performance.application.PerformanceGenerator;

/**
 * 공연 주기 생성 스케줄러(Issue #73)의 등록 조건과 실행 시점을 DB 없이 확인한다. 생성기는 부른 횟수만 세는 가짜로 바꾼다.
 *
 * <p>통합 테스트(test 프로필)는 테스트마다 데이터를 직접 만들므로 스케줄러가 없어야 하고, local·e2e·prod와 프로필이 없는 경우(local로 뜬다)에는
 * 따로 설정하지 않아도 켜져야 한다(운영 Compose에 환경변수를 더하지 않는다). prod에서 실제로 공연이 생기는 것은 {@code ProdProfileTest}가 본다.
 */
class PerformanceGenerationSchedulerTest {

    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

    private final CountingGenerator generator = new CountingGenerator();

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(PerformanceGenerator.class, () -> generator)
            .withUserConfiguration(PerformanceGenerationScheduler.class);

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"local", "e2e", "prod"})
    @DisplayName("test가 아닌 프로필에서는 스케줄러를 등록하고, 컨텍스트가 뜰 때 공연을 한 번 만든다")
    void registeredAndRunsOnceAtStartup(String profile) {
        runner.withPropertyValues("spring.profiles.active=" + profile).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(PerformanceGenerationScheduler.class);
            assertThat(generator.calls).hasValue(1);
        });
    }

    @Test
    @DisplayName("프로필을 주지 않아도(local로 뜬다) 스케줄러를 등록하고 시작할 때 공연을 만든다")
    void registeredWithoutProfile() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(PerformanceGenerationScheduler.class);
            assertThat(generator.calls).hasValue(1);
        });
    }

    @Test
    @DisplayName("test 프로필(통합 테스트)에서는 스케줄러를 등록하지 않고 공연을 만들지 않는다")
    void notRegisteredInTestProfile() {
        runner.withPropertyValues("spring.profiles.active=test").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(PerformanceGenerationScheduler.class);
            assertThat(generator.calls).hasValue(0);
        });
    }

    @Test
    @DisplayName("매일 한국 시간 00:05에 다시 돈다(날짜가 바뀐 뒤 새로 들어온 마지막 날을 채운다)")
    void runsDailyShortlyAfterKoreanMidnight() throws NoSuchMethodException {
        Method daily = PerformanceGenerationScheduler.class.getMethod("generateDaily");
        Scheduled scheduled = daily.getAnnotation(Scheduled.class);
        assertThat(scheduled).isNotNull();
        assertThat(scheduled.zone()).isEqualTo(KOREA.getId());
        CronExpression cron = CronExpression.parse(scheduled.cron());

        ZonedDateTime justBefore = ZonedDateTime.of(2026, 12, 2, 0, 4, 59, 0, KOREA);
        ZonedDateTime first = cron.next(justBefore);
        assertThat(first).isEqualTo(ZonedDateTime.of(2026, 12, 2, 0, 5, 0, 0, KOREA));
        assertThat(cron.next(first)).isEqualTo(ZonedDateTime.of(2026, 12, 3, 0, 5, 0, 0, KOREA));
    }

    @Test
    @DisplayName("매일 실행은 생성기를 한 번 부른다")
    void dailyRunCallsGenerator() {
        new PerformanceGenerationScheduler(generator).generateDaily();

        assertThat(generator.calls).hasValue(1);
    }

    /** 부른 횟수만 센다. DB를 쓰지 않는다. */
    private static final class CountingGenerator extends PerformanceGenerator {

        private final AtomicInteger calls = new AtomicInteger();

        CountingGenerator() {
            super(Clock.systemUTC(), null);
        }

        @Override
        public int generateUpcoming() {
            calls.incrementAndGet();
            return 0;
        }
    }
}

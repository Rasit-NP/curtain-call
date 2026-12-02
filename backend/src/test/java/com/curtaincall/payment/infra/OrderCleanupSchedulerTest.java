package com.curtaincall.payment.infra;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.time.Clock;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.annotation.Scheduled;

import com.curtaincall.payment.application.OrderCleanup;

/**
 * 주문 정리 스케줄러(spec 6.7.4)의 등록 조건과 주기를 DB 없이 확인한다. test가 아닌 프로필에서는 따로 설정하지 않아도 1분마다 돌고, 통합 테스트(test)에서는 돌지 않는다
 * (테스트가 {@link OrderCleanup#run}을 직접 부른다). 정리 자체는 {@code OrderCleanupTest}가 본다. 정리는 부른 횟수만 세는 가짜로 바꾼다.
 */
class OrderCleanupSchedulerTest {

    private final CountingCleanup cleanup = new CountingCleanup();

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(OrderCleanup.class, () -> cleanup)
            .withUserConfiguration(OrderCleanupScheduler.class);

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"local", "e2e", "prod"})
    @DisplayName("test가 아닌 프로필에서는 스케줄러를 등록한다")
    void registeredOutsideTestProfile(String profile) {
        runner.withPropertyValues("spring.profiles.active=" + profile).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(OrderCleanupScheduler.class);
        });
    }

    @Test
    @DisplayName("test 프로필(통합 테스트)에서는 스케줄러를 등록하지 않는다")
    void notRegisteredInTestProfile() {
        runner.withPropertyValues("spring.profiles.active=test").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(OrderCleanupScheduler.class);
        });
        assertThat(cleanup.calls).hasValue(0);
    }

    @Test
    @DisplayName("1분마다(앞 정리가 끝난 뒤 1분, 시작 1분 뒤부터) 주문 정리를 한 번 부른다")
    void runsEveryMinute() throws Exception {
        Method method = OrderCleanupScheduler.class.getMethod("cleanUp");
        Scheduled scheduled = method.getAnnotation(Scheduled.class);

        assertThat(scheduled.fixedDelayString()).isEqualTo("PT1M");
        assertThat(scheduled.initialDelayString()).isEqualTo("PT1M");

        new OrderCleanupScheduler(cleanup).cleanUp();
        assertThat(cleanup.calls).hasValue(1);
    }

    /** 부른 횟수만 세는 주문 정리(DB·토스 없이). */
    private static final class CountingCleanup extends OrderCleanup {

        private final AtomicInteger calls = new AtomicInteger();

        CountingCleanup() {
            super(Clock.systemUTC(), null, null, null);
        }

        @Override
        public int run() {
            calls.incrementAndGet();
            return 0;
        }
    }
}

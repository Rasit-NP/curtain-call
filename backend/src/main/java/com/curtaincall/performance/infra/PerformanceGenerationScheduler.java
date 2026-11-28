package com.curtaincall.performance.infra;

import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import com.curtaincall.performance.application.PerformanceGenerator;
import com.curtaincall.performance.domain.PerformanceSchedule;

/**
 * 공연 주기 생성을 언제 돌릴지 정한다(Issue #73, 결정 0234). test가 아닌 프로필(local, e2e, prod, 프로필 없음)에서 따로 설정하지 않아도 켜진다.
 * 통합 테스트(test)는 테스트마다 데이터를 직접 만들므로 끈다.
 *
 * <ul>
 *   <li>시작할 때 한 번: 모든 싱글턴 빈을 만든 뒤, 웹 서버가 요청을 받기 전에 돈다({@link SmartInitializingSingleton}).
 *       그래서 상태 확인이 UP이 되기 전에 공연이 채워지고, 시작 직후의 요청(E2E 초기화 등)과 겹치지 않는다. 실패하면 앱이 뜨지 않는다.</li>
 *   <li>매일 한국 시간 00:05: 날짜가 바뀌어 새로 들어온 마지막 날의 공연을 만든다.</li>
 * </ul>
 *
 * <p>선점 만료에는 스케줄러를 두지 않는다(R3, 지연 만료). 이 스케줄러는 공연 데이터만 채운다.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@Profile("!test")
public class PerformanceGenerationScheduler implements SmartInitializingSingleton {

    /** 매일 00:05(초 분 시 일 월 요일), 공연 날짜를 세는 시간대(한국 시간)로. */
    static final String DAILY_CRON = "0 5 0 * * *";

    private final PerformanceGenerator generator;

    public PerformanceGenerationScheduler(PerformanceGenerator generator) {
        this.generator = generator;
    }

    @Override
    public void afterSingletonsInstantiated() {
        generator.generateUpcoming();
    }

    @Scheduled(cron = DAILY_CRON, zone = PerformanceSchedule.ZONE_ID)
    public void generateDaily() {
        generator.generateUpcoming();
    }
}

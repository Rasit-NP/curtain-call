package com.curtaincall.payment.infra;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import com.curtaincall.payment.application.OrderCleanup;

/**
 * 주문 정리를 1분마다 돌린다(spec 6.7.4, 결정 0572의 5번). test가 아닌 프로필(local, e2e, prod)에서 따로 설정하지 않아도 켜진다.
 * 통합 테스트(test)는 끄고 {@link OrderCleanup#run}을 직접 부른다.
 *
 * <p>앞 정리가 끝난 뒤 1분을 기다린다(fixedDelay). 토스가 늦어 정리가 길어져도 겹쳐 돌지 않는다. 서버가 뜬 직후에는 1분 뒤에 처음 돈다.
 * 선점 만료로 상태를 바꾸는 스케줄러가 아니다(R3): 선점·좌석은 바꾸지 않고 READY인 결제(주문)만 닫는다.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@Profile("!test")
public class OrderCleanupScheduler {

    private final OrderCleanup cleanup;

    public OrderCleanupScheduler(OrderCleanup cleanup) {
        this.cleanup = cleanup;
    }

    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT1M")
    public void cleanUp() {
        cleanup.run();
    }
}

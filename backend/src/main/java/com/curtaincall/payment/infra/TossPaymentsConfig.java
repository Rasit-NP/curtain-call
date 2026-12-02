package com.curtaincall.payment.infra;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import com.curtaincall.payment.domain.TossPayments;

import tools.jackson.databind.json.JsonMapper;

/**
 * prod 프로필(운영·스테이징 서버)의 토스 연동: 토스 테스트 모드만 쓴다(spec 6.7.2, 6.7.5, 결정 0571의 7번). 그 밖의 프로필은 가짜 토스({@link FakeTossPayments})다.
 * 바꾸는 설정은 두지 않는다.
 *
 * <p>키는 application.yml prod 문서의 {@code curtaincall.toss.*}(환경변수 TOSS_CLIENT_KEY, TOSS_SECRET_KEY)다. 환경변수가 없으면 값을 정할 수 없고,
 * 비었거나 테스트 키가 아니면 {@link TossKeys}가 실패해 애플리케이션이 시작되지 않는다.
 */
@Configuration(proxyBeanMethods = false)
@Profile("prod")
public class TossPaymentsConfig {

    @Bean
    TossPayments tossPayments(@Value("${curtaincall.toss.client-key}") String clientKey,
            @Value("${curtaincall.toss.secret-key}") String secretKey, JsonMapper jsonMapper) {
        return TossPaymentsClient.production(TossKeys.of(clientKey, secretKey), jsonMapper);
    }
}

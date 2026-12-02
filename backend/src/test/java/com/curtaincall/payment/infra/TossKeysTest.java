package com.curtaincall.payment.infra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.curtaincall.payment.domain.TossPayments;
import com.curtaincall.payment.domain.TossPayments.Checkout;
import com.curtaincall.payment.domain.TossPayments.Gateway;

import tools.jackson.databind.json.JsonMapper;

/**
 * 토스 키(spec 6.7.5, 결정 0571의 7번). prod 프로필은 두 값이 없거나 비었거나 test_ck_·test_sk_로 시작하지 않으면 뜨지 않는다. 운영 키(live_)로 실제 돈이 오가는
 * 결제가 되지 않게 하려는 것이다. 키가 잘못됐다는 메시지에 값은 남기지 않는다. 스프링 컨텍스트 없이 만든다(빈 생성 메서드도 직접 부른다, 결정 0204).
 */
class TossKeysTest {

    private static final String CLIENT = "test_ck_D5GePWvyJnrK0W0k6q8gLzN97Eoq";
    private static final String SECRET = "test_sk_zXLkKEypNArWmo50nX3lmeaxYG5R";

    @Test
    @DisplayName("API 개별 연동 테스트 키 한 쌍(test_ck_, test_sk_)은 받는다")
    void acceptsTestKeys() {
        TossKeys keys = TossKeys.of(CLIENT, SECRET);

        assertThat(keys.clientKey()).isEqualTo(CLIENT);
        assertThat(keys.secretKey()).isEqualTo(SECRET);
    }

    @ParameterizedTest(name = "화면용 키 [{0}], 서버용 키 [{1}]")
    @CsvSource(nullValues = "NULL", value = {
            "NULL, test_sk_x",
            "test_ck_x, NULL",
            "'', test_sk_x",
            "test_ck_x, ''",
            "'   ', test_sk_x",
            "live_ck_x, test_sk_x",
            "test_ck_x, live_sk_x",
            "test_gck_x, test_sk_x",
            "test_ck_x, test_gsk_x",
            "test_sk_x, test_ck_x",
            "test_ck_, test_sk_x",
            "test_ck_x, test_sk_",
            "'test_ck_x ', test_sk_x",
            "test_ck_x, 'test_sk_x\t'",
            "TEST_CK_x, test_sk_x"})
    @DisplayName("prod: 키가 없거나, 비었거나, 공백이 있거나, 테스트 키 접두사로 시작하지 않으면(live_, 결제위젯 키, 바뀐 쌍 포함) 시작하지 않는다")
    void rejectsMissingOrNonTestKeys(String clientKey, String secretKey) {
        assertThatThrownBy(() -> TossKeys.of(clientKey, secretKey)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("잘못된 키의 메시지와 키 쌍의 문자열에는 서버용 키 값이 없고, 환경변수 이름만 있다")
    void messagesNeverContainSecret() {
        String live = "live_sk_zXLkKEypNArWmo50nX3lmeaxYG5R";

        assertThatThrownBy(() -> TossKeys.of(CLIENT, live))
                .hasMessageContaining("TOSS_SECRET_KEY")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain(live).doesNotContain("zXLkKEyp"));
        assertThat(TossKeys.of(CLIENT, SECRET).toString()).doesNotContain(SECRET).contains(CLIENT);
    }

    @Test
    @DisplayName("prod 설정의 빈 생성 메서드는 키를 확인해 토스 구현(결제창 TOSS, 화면용 키)을 만들고, 키가 틀리면 실패한다")
    void configBuildsTossClient() {
        TossPaymentsConfig config = new TossPaymentsConfig();
        JsonMapper json = JsonMapper.builder().build();

        TossPayments toss = config.tossPayments(CLIENT, SECRET, json);

        assertThat(toss).isInstanceOf(TossPaymentsClient.class);
        assertThat(toss.checkout()).isEqualTo(new Checkout(Gateway.TOSS, CLIENT));
        assertThatThrownBy(() -> config.tossPayments(CLIENT, "live_sk_x", json)).isInstanceOf(IllegalStateException.class);
    }
}

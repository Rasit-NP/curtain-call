package com.curtaincall.payment.infra;

import org.jspecify.annotations.Nullable;

/**
 * 토스페이먼츠 API 개별 연동 테스트 키 한 쌍(spec 6.7.5, 결정 0571의 7번): 화면용 키({@code test_ck_…})와 서버용 시크릿 키({@code test_sk_…}).
 * prod 프로필은 환경변수 TOSS_CLIENT_KEY·TOSS_SECRET_KEY로만 받고, 값이 없거나 테스트 키가 아니면(운영 키 {@code live_…}, 결제위젯 키 포함) 시작하지 않는다.
 * 실제 돈이 오가는 결제가 되지 않게 하려는 것이다(spec 8장).
 *
 * <p>시크릿 키는 로그·예외 메시지·{@link #toString()}에 남기지 않는다. 키가 잘못됐다는 메시지에도 값은 넣지 않고 환경변수 이름만 쓴다.
 */
public record TossKeys(String clientKey, String secretKey) {

    static final String CLIENT_KEY_PREFIX = "test_ck_";
    static final String SECRET_KEY_PREFIX = "test_sk_";

    public TossKeys {
        require(clientKey, CLIENT_KEY_PREFIX, "TOSS_CLIENT_KEY");
        require(secretKey, SECRET_KEY_PREFIX, "TOSS_SECRET_KEY");
    }

    /**
     * 키 한 쌍을 확인해 만든다.
     *
     * @throws IllegalStateException 값이 없거나 비었거나 공백이 있거나, 테스트 키 접두사로 시작하지 않으면. 메시지에 값은 넣지 않는다
     */
    public static TossKeys of(@Nullable String clientKey, @Nullable String secretKey) {
        return new TossKeys(clientKey == null ? "" : clientKey, secretKey == null ? "" : secretKey);
    }

    private static void require(String value, String prefix, String name) {
        if (value.isBlank()) {
            throw new IllegalStateException(name + "가 없다. 토스페이먼츠 테스트 키를 서버 .env에 넣는다(docs/deploy.md '토스페이먼츠 테스트 키').");
        }
        if (!value.startsWith(prefix) || value.length() == prefix.length() || !value.chars().allMatch(c -> c >= 0x21 && c <= 0x7E)) {
            throw new IllegalStateException(name + "가 토스페이먼츠 API 개별 연동 테스트 키(" + prefix + "로 시작)가 아니다. "
                    + "운영 키(live_)와 결제위젯 키는 받지 않는다(spec 6.7.5).");
        }
    }

    /** 화면용 키는 공개 값이지만 시크릿 키는 감춘다. */
    @Override
    public String toString() {
        return "TossKeys[clientKey=" + clientKey + ", secretKey=(감춤)]";
    }
}

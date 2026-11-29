package com.curtaincall.payment.domain;

/**
 * 예매 취소(R9, spec 6.13)의 환불을 맡는 외부 연동(spec 6.7.3). 실제 PG는 부르지 않고, 구현은 모의 환불({@code payment.infra.FakeRefundGateway}) 하나다.
 * 결제({@link PaymentGateway})와 인터페이스를 나눈다(결정 0372). 테스트가 결제와 환불을 따로 지정할 수 있어야 하기 때문이다.
 *
 * <p>취소 서비스는 예매 행·좌석을 잠그고 마감 판정을 통과한 뒤 이것을 부른다(spec 2.4, 결정 0361). 응답이 늦어도 잠금을 쥔 채 기다렸다가 결과대로 취소를 마친다.
 */
public interface RefundGateway {

    /** 환불을 요청하고 승인·거절 결과를 돌려준다. */
    Result refund(Request request);

    /**
     * @param amount 환불 금액. 예매의 결제 금액(amount) 전액이다(수수료 없음, spec 6.7.3)
     */
    record Request(long userId, long reservationId, long amount) {
    }

    enum Result {
        APPROVED,
        DECLINED
    }
}

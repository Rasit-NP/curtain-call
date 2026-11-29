package com.curtaincall.payment.infra;

import org.springframework.stereotype.Component;

import com.curtaincall.payment.domain.PaymentGateway;

/**
 * 모의 결제(spec 6.7.2). 실제 PG를 부르지 않고 승인과 거절을 흉내 낸다. 모든 프로필에서 이 구현 하나를 쓴다.
 *
 * <p>아무것도 지정하지 않으면 늘 승인한다. 테스트 조작(다음 호출 거절·실패, 호출 횟수, 멈추기, 초기화)은 {@link FakeGateway}에 있다.
 * R4의 "만료면 모의 결제를 부르지 않는다"는 호출 횟수로, R5의 "500은 저장하지 않는다"(spec 6.7.1)는 다음 호출 실패로 검증한다.
 * 모의 환불({@link FakeRefundGateway})과 지정·호출 횟수를 나눈다.
 */
@Component
public class FakePaymentGateway extends FakeGateway implements PaymentGateway {

    public FakePaymentGateway() {
        super("모의 결제");
    }

    @Override
    public Result pay(Request request) {
        return approves() ? Result.APPROVED : Result.DECLINED;
    }
}

package com.curtaincall.payment.infra;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.stereotype.Component;

import com.curtaincall.payment.domain.RefundGateway;

/**
 * 모의 환불(spec 6.7.3). 실제 PG를 부르지 않고 승인과 거절을 흉내 낸다. 모든 프로필에서 이 구현 하나를 쓴다.
 *
 * <p>아무것도 지정하지 않으면 늘 승인한다(테스트가 아닌 프로필에서는 화면으로 환불 거절을 일으킬 방법이 없다, spec 8). 테스트 조작은 {@link FakeGateway}에 있고,
 * 환불 금액을 확인하도록 받은 요청({@link #requests})도 남긴다. "모의 환불을 부르지 않는다"(spec 6.13 오류 표 4~6번)와 R9의 "환불은 한 번만"을 호출 횟수로 검증한다.
 * 모의 결제({@link FakePaymentGateway})와 지정·호출 횟수를 나눈다.
 */
@Component
public class FakeRefundGateway extends FakeGateway implements RefundGateway {

    private final List<Request> requests = new CopyOnWriteArrayList<>();

    public FakeRefundGateway() {
        super("모의 환불");
    }

    @Override
    public Result refund(Request request) {
        requests.add(request);
        return approves() ? Result.APPROVED : Result.DECLINED;
    }

    /** 테스트: 마지막 초기화 뒤 받은 요청(부른 순서). 환불 금액이 예매의 결제 금액 전액인지 이것으로 본다. */
    public List<Request> requests() {
        return List.copyOf(requests);
    }

    @Override
    public void reset() {
        super.reset();
        requests.clear();
    }
}

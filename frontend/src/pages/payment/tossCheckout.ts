/**
 * 토스 결제창(토스 테스트 모드, spec 7.3, 결정 0571의 1번). 결제 준비 응답의 gateway가 TOSS일 때만 부른다.
 * SDK(npm @tosspayments/tosspayments-sdk)는 이때 처음 불러온다(동적 import). 가짜 결제창을 쓰는 개발 서버·E2E·화면 테스트는
 * 토스 스크립트를 내려받지 않는다(결정 0573). SDK는 토스의 스크립트(js.tosspayments.com)를 불러오는 작은 로더다.
 */

/**
 * SDK(동적 import와 토스 스크립트)를 불러오는 최대 시간. 넘으면 결제창을 열지 못한 것으로 본다. API 요청의 10초 제한(spec 7.5)과 같다.
 * 제한이 없으면 스크립트가 응답 없이 걸려 있을 때 화면이 '결제를 처리하는 중입니다.'에 멈추고 떠나는 것도 막힌다.
 * 결제창이 열린 뒤(requestPayment)는 구매자가 결제하는 시간이라 제한하지 않는다.
 */
export const TOSS_LOAD_TIMEOUT_MS = 10_000;

export interface TossCheckoutRequest {
  /** 화면용 키(결제 준비 응답의 clientKey, test_ck_…) */
  clientKey: string;
  orderId: string;
  orderName: string;
  amount: number;
  successUrl: string;
  failUrl: string;
}

/**
 * 카드 결제창(카드·간편결제 통합결제창)을 비회원으로 연다. 결과는 돌아올 주소로 온다(Redirect 방식).
 * PC는 이 화면 위에 결제창이 뜨고, 휴대폰은 결제창 페이지로 이동한다(windowTarget을 정하지 않은 토스 기본값).
 * SDK를 불러오지 못하거나 결제창을 여는 호출이 오류로 끝나면 그 오류로 끝난다.
 */
export async function openTossCheckout(request: TossCheckoutRequest): Promise<void> {
  // 제한 시간을 넘긴 뒤 늦게 불러와도 결제창을 열지 않는다(화면은 이미 열지 못했다고 보여 줬다).
  const payment = await withTimeout(
    (async () => {
      const { ANONYMOUS, loadTossPayments } = await import('@tosspayments/tosspayments-sdk');
      const tossPayments = await loadTossPayments(request.clientKey);
      return tossPayments.payment({ customerKey: ANONYMOUS });
    })(),
    TOSS_LOAD_TIMEOUT_MS,
  );
  await payment.requestPayment({
    method: 'CARD',
    amount: { currency: 'KRW', value: request.amount },
    orderId: request.orderId,
    orderName: request.orderName,
    successUrl: request.successUrl,
    failUrl: request.failUrl,
    card: { flowMode: 'DEFAULT' },
  });
}

/** 토스 SDK가 '구매자가 결제창을 닫거나 취소함'으로 끝낼 때의 코드. 실패 주소의 code(PAY_PROCESS_CANCELED)와 Promise 방식의 USER_CANCEL이다. */
const CANCELED_CODES: ReadonlySet<string> = new Set(['PAY_PROCESS_CANCELED', 'USER_CANCEL']);

/** 결제창을 여는 호출의 오류가 구매자의 취소인지. 취소는 열지 못한 것이 아니라 결제창에서 취소한 것과 같게 보여 준다(spec 7.3). */
export function isCheckoutCanceled(error: unknown): boolean {
  if (typeof error !== 'object' || error === null) return false;
  const code = (error as { code?: unknown }).code;
  return typeof code === 'string' && CANCELED_CODES.has(code);
}

/** promise가 ms 안에 끝나지 않으면 오류로 끝낸다. */
function withTimeout<T>(promise: Promise<T>, ms: number): Promise<T> {
  return new Promise<T>((resolve, reject) => {
    const timer = setTimeout(() => reject(new Error(`토스 결제창 SDK를 ${ms}ms 안에 불러오지 못했습니다.`)), ms);
    promise.then(
      (value) => {
        clearTimeout(timer);
        resolve(value);
      },
      (error: unknown) => {
        clearTimeout(timer);
        reject(error);
      },
    );
  });
}

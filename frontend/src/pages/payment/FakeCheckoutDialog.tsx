import type { PaymentPreparation } from '../../api/types';
import { Button } from '../../components/Button';
import { Dialog } from '../../components/Dialog';
import { formatPrice } from '../../format';
import { CHECKOUT_CANCELED_CODE, returnPathWith } from './checkoutReturn';
import styles from './FakeCheckoutDialog.module.css';

/** 가짜 결제창의 '카드 거절'이 실패 주소에 붙이는 code. 토스의 카드사 거절 코드다(결정 0573). */
export const FAKE_DECLINE_CODE = 'REJECT_CARD_COMPANY';

export interface FakeCheckoutDialogProps {
  preparation: PaymentPreparation;
  successUrl: string;
  failUrl: string;
  /** 결제창이 돌려보내는 앱 안의 경로(경로 + 쿼리)로 옮긴다. 토스 결제창이 돌아올 주소로 옮기는 것과 같다. */
  onReturn: (path: string) => void;
}

/**
 * 가짜 결제창(spec 7.3, 결정 0573·0574의 C). 결제 준비 응답의 gateway가 FAKE일 때(개발자 컴퓨터, E2E)만 결제 화면 위에 띄운다.
 * 토스를 부르지 않고 토스 결제창과 같은 돌아올 주소로 결과를 붙여 돌려보내, 그 뒤의 처리는 토스와 같은 코드를 지난다.
 * - '승인': 성공 주소에 paymentKey(fake_<UUID>), orderId, amount
 * - '카드 거절': 실패 주소에 code(REJECT_CARD_COMPANY), message, orderId
 * - '결제 취소'·Esc: 실패 주소에 code(PAY_PROCESS_CANCELED), message(토스처럼 orderId 없음)
 * 열면 누르면 아무 일도 일어나지 않는 쪽('결제 취소')에 초점을 둔다(결정 0380).
 */
export function FakeCheckoutDialog({ preparation, successUrl, failUrl, onReturn }: FakeCheckoutDialogProps) {
  function approve() {
    onReturn(
      returnPathWith(successUrl, {
        paymentKey: `fake_${crypto.randomUUID()}`,
        orderId: preparation.orderId,
        amount: String(preparation.amount),
      }),
    );
  }

  function decline() {
    onReturn(
      returnPathWith(failUrl, {
        code: FAKE_DECLINE_CODE,
        message: '카드사에서 결제를 거절했습니다.',
        orderId: preparation.orderId,
      }),
    );
  }

  function cancel() {
    onReturn(returnPathWith(failUrl, { code: CHECKOUT_CANCELED_CODE, message: '결제를 취소했습니다.' }));
  }

  return (
    <Dialog title="가짜 결제창" onClose={cancel}>
      <p className={styles.guide}>개발·자동 검증용 결제창입니다. 토스를 부르지 않습니다.</p>
      <div className={styles.order}>
        <p className={styles.orderName}>{preparation.orderName}</p>
        <p className={styles.amount}>{formatPrice(preparation.amount)}</p>
      </div>
      <div className={styles.actions}>
        <Button variant="primary" size="lg" onClick={approve}>
          승인
        </Button>
        <Button size="lg" onClick={decline}>
          카드 거절
        </Button>
        <Button size="lg" onClick={cancel} data-autofocus>
          결제 취소
        </Button>
      </div>
    </Dialog>
  );
}

import { useEffect, useId, useRef, type ReactNode } from 'react';
import { createPortal } from 'react-dom';
import styles from './Dialog.module.css';

export interface DialogProps {
  /** 창 제목. 창의 접근성 이름이다. */
  title: string;
  /** Esc를 누르면 부른다(창의 '닫기'와 같다). busy인 동안은 부르지 않는다. */
  onClose: () => void;
  /** 요청 중. Esc로 닫지 않고, 창 안의 버튼이 모두 막혀도 초점을 창에 붙잡아 둔다. */
  busy?: boolean;
  /** 넓은 창(배치도처럼 폭이 필요한 내용) */
  wide?: boolean;
  /**
   * 창이 닫힐 때 열기 전에 초점이 있던 요소(여는 버튼)를 누를 수 없게 됐거나 없어졌으면 초점을 줄 곳.
   * 없거나 null을 돌려주면 초점을 옮기지 않는다.
   */
  returnFocusFallback?: () => HTMLElement | null;
  children: ReactNode;
}

/** 창 안에서 Tab으로 오갈 수 있는 요소 */
const TABBABLE = 'a[href], button:not(:disabled), input:not(:disabled), select:not(:disabled), textarea:not(:disabled), [tabindex]:not([tabindex="-1"])';

/**
 * 앱 안의 창(role="dialog", aria-modal). 브라우저 기본 창(confirm)이 아니다(spec 7.12). 본문(main) 밖, body 끝에 그린다.
 * 접근성 세부(결정 0380):
 * - 열면 data-autofocus가 붙은 요소(없으면 창)에 초점을 둔다. 닫히면 열기 전에 초점이 있던 요소로 돌려주고,
 *   그 요소를 누를 수 없게 됐으면 returnFocusFallback이 준 곳으로 옮긴다.
 * - Esc는 onClose를 부른다. Tab·Shift+Tab은 창 안에서 돈다(창 밖으로 나가지 않는다).
 * - 열려 있는 동안 뒤 화면은 스크롤하지 않는다.
 * <dialog>.showModal()을 쓰지 않는 것은 테스트 환경(jsdom)에 없어서다. 화면 테스트가 실제 동작을 그대로 검증하게 직접 만든다.
 */
export function Dialog({ title, onClose, busy = false, wide = false, returnFocusFallback, children }: DialogProps) {
  const titleId = useId();
  const dialogRef = useRef<HTMLDivElement>(null);
  // 문서에 붙인 이벤트 처리기와 닫힐 때의 정리에서 최신 값을 읽는다.
  const latest = useRef({ onClose, busy, returnFocusFallback });
  useEffect(() => {
    latest.current = { onClose, busy, returnFocusFallback };
  });

  // 열 때 초점을 옮기고, 닫힐 때(이 컴포넌트가 사라질 때) 돌려준다. 뒤 화면 스크롤도 막았다가 되돌린다.
  useEffect(() => {
    const dialog = dialogRef.current;
    const previous = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    (dialog?.querySelector<HTMLElement>('[data-autofocus]') ?? dialog)?.focus();
    const overflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    return () => {
      document.body.style.overflow = overflow;
      // 닫힌 뒤의 화면이 그려진 다음에 실행된다. 여는 버튼이 막혔으면(예: 409 뒤 '예매 취소') 대신 줄 곳을 찾는다.
      const target = isFocusable(previous) ? previous : latest.current.returnFocusFallback?.();
      if (isFocusable(target)) target.focus();
    };
  }, []);

  // 요청 중에는 창의 버튼이 모두 막혀 초점이 문서 처음으로 빠지므로 창 자체에 둔다.
  useEffect(() => {
    if (busy) dialogRef.current?.focus();
  }, [busy]);

  useEffect(() => {
    function onKeyDown(event: KeyboardEvent) {
      const dialog = dialogRef.current;
      if (dialog === null) return;
      if (event.key === 'Escape') {
        event.preventDefault();
        if (!latest.current.busy) latest.current.onClose();
      } else if (event.key === 'Tab') {
        keepTabInside(event, dialog);
      }
    }
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  }, []);

  return createPortal(
    <div className={styles.backdrop}>
      <div
        ref={dialogRef}
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        aria-busy={busy}
        tabIndex={-1}
        className={[styles.dialog, wide ? styles.wide : null].filter(Boolean).join(' ')}
      >
        <h2 id={titleId} className={styles.title}>
          {title}
        </h2>
        {children}
      </div>
    </div>,
    document.body,
  );
}

/** Tab이 창의 처음·끝을 넘거나 창 밖에서 시작하면 반대쪽 끝으로 돌린다. 누를 요소가 없으면 창에 머문다. */
function keepTabInside(event: KeyboardEvent, dialog: HTMLElement): void {
  const tabbable = [...dialog.querySelectorAll<HTMLElement>(TABBABLE)];
  const active = document.activeElement;
  if (tabbable.length === 0) {
    event.preventDefault();
    dialog.focus();
    return;
  }
  const first = tabbable[0];
  const last = tabbable[tabbable.length - 1];
  const inside = active instanceof Node && dialog.contains(active) && active !== dialog;
  if (event.shiftKey && (!inside || active === first)) {
    event.preventDefault();
    last.focus();
  } else if (!event.shiftKey && (!inside || active === last)) {
    event.preventDefault();
    first.focus();
  }
}

function isFocusable(element: HTMLElement | null | undefined): element is HTMLElement {
  if (element === null || element === undefined || !element.isConnected) return false;
  return !(element instanceof HTMLButtonElement && element.disabled);
}

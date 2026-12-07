import { useId, type ReactNode } from 'react';
import { useStaff } from '../../auth/useAccessToken';
import styles from './staff.module.css';

/**
 * 직원 화면의 틀: 제목 '입장 처리'와 본문(spec 7.14, R6). 저장한 staff가 true가 아니면 본문을 그리지 않아 요청도 보내지 않고,
 * 직원만 쓸 수 있다는 문구만 보인다.
 */
export function StaffScreen({ children }: { children: ReactNode }) {
  const titleId = useId();
  const staff = useStaff();
  return (
    <section className={styles.page} aria-labelledby={titleId}>
      <h1 id={titleId}>입장 처리</h1>
      {staff ? children : <StaffOnlyNotice />}
    </section>
  );
}

/**
 * '직원만 쓸 수 있는 화면입니다.'(role="alert"). 직원이 아니거나, 직원으로 저장했어도 요청이 403 FORBIDDEN이면(다른 탭에서 계정을 바꿈) 본문 대신 보인다.
 * 본문이 사라지므로 입장 처리 화면의 카메라도 꺼진다.
 */
export function StaffOnlyNotice() {
  return (
    <p role="alert" className={styles.alert}>
      직원만 쓸 수 있는 화면입니다.
    </p>
  );
}

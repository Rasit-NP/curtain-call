import styles from './DemoBanner.module.css';

/**
 * 시연 안내 배너(spec 7.5). 실제 결제가 일어나지 않는다는 것을 모든 화면 맨 위에 한 줄로, 모든 환경에서 알린다(결정 0220).
 * 알림(alert, status)이 아니라 이름 붙은 영역이다. 화면마다 다시 읽히지 않고, 화면 읽기 프로그램의 영역 목록으로 찾을 수 있다.
 */
export function DemoBanner() {
  return (
    <section className={styles.banner} aria-label="시연 안내">
      <p className={styles.text}>시연용 서비스입니다. 실제 결제는 이루어지지 않습니다.</p>
    </section>
  );
}

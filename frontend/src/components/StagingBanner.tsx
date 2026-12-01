import styles from './StagingBanner.module.css';
import { isStagingSite } from './siteEnvironment';

/** 운영 사이트 주소. 스테이징에서 잘못 들어온 사람이 바로 옮겨 갈 수 있게 한다. */
const PRODUCTION_URL = 'https://curtain-call.cloud/';

/**
 * 스테이징 안내 배너(spec 7.5, Issue #143). 스테이징 서버에서만 시연 안내 위에 주황 띠로, 개발 중인 테스트 서버라는 것과 운영 사이트 링크를 보여 준다.
 * 시연 안내 배너처럼 알림이 아니라 이름 붙은 영역이다. 운영·개발 서버·E2E에서는 그리지 않는다.
 */
export function StagingBanner() {
  if (!isStagingSite()) return null;
  return (
    <section className={styles.banner} aria-label="테스트 서버 안내">
      <p className={styles.text}>
        개발 중인 테스트 서버입니다. 데이터가 초기화될 수 있습니다.{' '}
        <a className={styles.link} href={PRODUCTION_URL}>
          실제 서비스로 가기
        </a>
      </p>
    </section>
  );
}

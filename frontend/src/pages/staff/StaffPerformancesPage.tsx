import { Link } from 'react-router';
import { getCheckInPerformances } from '../../api/staff';
import { LoadStatus } from '../../components/LoadStatus';
import { useLoad } from '../../components/useLoad';
import { formatTime } from '../../format';
import { staffPerformancePath } from '../../paths';
import { StaffOnlyNotice, StaffScreen } from './StaffOnly';
import styles from './StaffPerformancesPage.module.css';

/**
 * 직원 화면: 입장할 회차 고르기(/staff, spec 7.14, R15). 회차마다 '{제목} · {시각} · {장소}' 링크를 API 순서대로 두고, 누르면 그 회차의 입장 처리로 간다.
 * 회차 고르기는 화면 이동이라 링크로 둔다(작품 화면의 시간 링크와 같다, 결정 0725의 1번).
 * 직원이 아니면 StaffScreen이 본문을 그리지 않아 목록을 요청하지 않는다.
 */
export function StaffPerformancesPage() {
  return (
    <StaffScreen>
      <PerformanceChoices />
    </StaffScreen>
  );
}

function PerformanceChoices() {
  const state = useLoad(getCheckInPerformances);

  if (state.status === 'error' && state.code === 'FORBIDDEN') {
    // 다른 탭에서 계정을 바꿈(spec 7.14)
    return <StaffOnlyNotice />;
  }
  return (
    <>
      <LoadStatus state={state} />
      {state.status === 'success' &&
        (state.data.length === 0 ? (
          <p role="status">오늘 입장할 회차가 없습니다.</p>
        ) : (
          <>
            <p className={styles.guide}>입장할 회차를 골라 주세요.</p>
            <ul className={styles.list}>
              {state.data.map((performance) => (
                <li key={performance.id}>
                  <Link className={styles.item} to={staffPerformancePath(performance.id)}>
                    {`${performance.title} · ${formatTime(performance.startsAt)} · ${performance.venue}`}
                  </Link>
                </li>
              ))}
            </ul>
          </>
        ))}
    </>
  );
}

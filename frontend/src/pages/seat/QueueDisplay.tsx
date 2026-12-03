import { Link } from 'react-router';
import { errorMessage, isShownOnScreen } from '../../api/errorMessages';
import type { ApiErrorCode } from '../../api/errors';
import { Button } from '../../components/Button';
import { HOME_PATH } from '../../paths';
import styles from './QueueDisplay.module.css';
import type { QueueView } from './useQueue';

interface QueueDisplayProps {
  /** 입장하지 않은 대기열 자리. 입장(admitted)이면 화면이 배치도를 그리므로 이 표시는 아무것도 그리지 않는다. */
  view: QueueView;
  /** '다시 줄 서기'(줄에서 빠짐) */
  onRejoin: () => void;
  /** '대기 취소'·'나가기'(줄 서기 실패 중, 줄에서 빠짐): 작품 화면에서 왔으면 작품 화면, 아니면 공연 목록으로 간다. 줄 나가기는 화면을 떠날 때 보낸다. */
  onExit: () => void;
}

/**
 * 좌석 선택 화면의 배치도·요약 자리에 두는 대기열 표시(spec 7.2 '들어올 때', 7.13, 결정 0610·0630).
 * - 줄 서기 응답 전: '불러오는 중입니다.'(role="status"). 줄 서기가 실패해 다시 보내기를 기다리면 그 문구(role="alert")와 '나가기'.
 * - 기다림: 큰 글씨 '입장을 기다리고 있습니다'와 내 앞 사람 수에 따른 두 줄(한 role="status"), 그 아래 확인 실패 문구와 '대기 취소'.
 * - 줄에서 빠짐: '오래 응답이 없어 줄에서 빠졌습니다.'와 '다시 줄 서기'·'나가기'.
 * - 더 줄을 설 수 없음(시작한 공연, 공연 없음): 안내 문구와 '공연 목록' 링크.
 */
export function QueueDisplay({ view, onRejoin, onExit }: QueueDisplayProps) {
  switch (view.kind) {
    case 'joining':
      if (view.code === null) return <p role="status">불러오는 중입니다.</p>;
      // 다시 보내기를 기다리는 동안에도 나갈 수 있게 한다(결정 0632). 줄에서 빠진 화면의 '나가기'와 같은 곳으로 간다.
      return (
        <div className={styles.queue}>
          <Notice code={view.code} />
          <Button className={styles.action} onClick={onExit}>
            나가기
          </Button>
        </div>
      );
    case 'waiting':
      return (
        <div className={styles.queue}>
          <div role="status" className={styles.display}>
            <p className={styles.headline}>입장을 기다리고 있습니다</p>
            {view.ahead > 0 ? (
              <>
                <p className={styles.position}>내 앞에 {view.ahead.toLocaleString('ko-KR')}명</p>
                <p className={styles.hint}>차례가 되면 좌석 선택 화면이 열립니다.</p>
              </>
            ) : (
              <>
                <p className={styles.position}>다음 차례입니다</p>
                <p className={styles.hint}>앞사람이 좌석 선택을 마치면 바로 입장합니다.</p>
              </>
            )}
          </div>
          {view.code !== null && <Notice code={view.code} />}
          <Button className={styles.action} onClick={onExit}>
            대기 취소
          </Button>
        </div>
      );
    case 'dropped':
      return (
        <div className={styles.queue}>
          <div role="status" className={styles.display}>
            <p className={styles.headline}>오래 응답이 없어 줄에서 빠졌습니다.</p>
          </div>
          <div className={styles.actions}>
            <Button variant="primary" onClick={onRejoin}>
              다시 줄 서기
            </Button>
            <Button onClick={onExit}>나가기</Button>
          </div>
        </div>
      );
    case 'closed':
      return (
        <>
          <Notice code={view.code} />
          <Link className={styles.link} to={HOME_PATH}>
            공연 목록
          </Link>
        </>
      );
    case 'admitted':
      return null;
  }
}

/** code별 안내 문구(role="alert", spec 7.6). AUTH_REQUIRED는 로그인 화면만 보여 준다(결정 0132). */
function Notice({ code }: { code: ApiErrorCode }) {
  if (!isShownOnScreen(code)) return null;
  return (
    <p role="alert" className={styles.alert}>
      {errorMessage(code)}
    </p>
  );
}

import { useEffect, useId, useState } from 'react';
import { Link, useLocation, useNavigate } from 'react-router';
import { getMyReservations } from '../../api/reservations';
import { LoadStatus } from '../../components/LoadStatus';
import { Poster } from '../../components/Poster';
import { useLoad } from '../../components/useLoad';
import { formatDateTime, formatPrice, formatSeats } from '../../format';
import { HOME_PATH, reservationPath, reservationsNoticeOf, type ReservationsNotice } from '../../paths';
import styles from './MyReservationsPage.module.css';

/**
 * 내 예매 화면(/reservations, 로그인 필요, spec 7.4). 가드(RequireAuth) 아래에 둔다(R6).
 * API가 준 순서(최신순)대로 보여 준다. 401 AUTH_REQUIRED는 따로 처리하지 않고 공통 처리에 맡긴다(결정 0043).
 * 예매 카드 전체가 그 예매의 예매 상세 링크이고, 링크 이름은 카드의 글자다(spec 7.4).
 * 예매마다 공연 정보 옆에 작은 포스터를 둔다. 제목이 글자로 옆에 있어 대체 글을 비운 꾸밈 그림이다(결정 0300).
 * 선물받은 예매(giftedBy가 있음)는 공연 제목 위에 '{보낸 사람 닉네임}님이 보낸 선물' 꼬리표를 둔다. 카드의 글자라 링크 이름도 그것으로 시작한다(R10, 결정 0402).
 */
export function MyReservationsPage() {
  const titleId = useId();
  const state = useLoad(getMyReservations);
  const notice = useReservationsNotice();

  return (
    <section className={styles.page} aria-labelledby={titleId}>
      <h1 id={titleId}>내 예매</h1>
      {notice !== null && (
        <p role="status" className={styles.notice}>
          {noticeText(notice)}
        </p>
      )}
      <LoadStatus state={state} />
      {state.status === 'success' &&
        (state.data.length === 0 ? (
          <>
            <p role="status">예매 내역이 없습니다.</p>
            <Link to={HOME_PATH}>공연 목록</Link>
          </>
        ) : (
          <ul className={styles.list}>
            {state.data.map((reservation) => (
              <li key={reservation.id}>
                <Link className={styles.item} to={reservationPath(reservation.id)}>
                  <Poster src={reservation.performance.posterUrl} alt="" />
                  <div className={styles.itemText}>
                    {reservation.giftedBy !== null && <p className={styles.giftTag}>{reservation.giftedBy}님이 보낸 선물</p>}
                    <h2 className={styles.title}>{reservation.performance.title}</h2>
                    <p className={styles.detail}>
                      {formatDateTime(reservation.performance.startsAt)} · {reservation.performance.venue}
                    </p>
                    <p className={styles.detail}>좌석 {formatSeats(reservation.seats)}</p>
                    <p className={styles.detail}>금액 {formatPrice(reservation.amount)}</p>
                  </div>
                </Link>
              </li>
            ))}
          </ul>
        ))}
    </section>
  );
}

/** 제목 아래 안내 문구(spec 7.4). 선물받은 예매를 취소했으면 환불받는 사람(결제한 사람)을 적는다(R10). */
function noticeText(notice: ReservationsNotice): string {
  if (notice.kind === 'gifted') return `${notice.recipient}님에게 예매를 선물했습니다.`;
  const amount = formatPrice(notice.amount);
  return notice.payer === null
    ? `예매를 취소했습니다. ${amount}이 환불됩니다.`
    : `예매를 취소했습니다. 결제한 ${notice.payer}님에게 ${amount}이 환불됩니다.`;
}

/**
 * 예매 상세에서 예매를 취소하거나 선물하고 왔으면 그 안내(spec 7.4). 예매 상세가 옮길 때 넘긴 값으로만 보여 준다.
 * 보여 준 뒤에는 지금 기록의 값을 지운다. 그래야 다른 화면에 갔다가 뒤로가기로 돌아오거나 새로 고쳐도 다시 보이지 않는다.
 * 화면이 떠 있는 동안은 처음 받은 값을 그대로 보여 준다.
 */
function useReservationsNotice(): ReservationsNotice | null {
  const location = useLocation();
  const navigate = useNavigate();
  const [notice] = useState(() => reservationsNoticeOf(location.state));

  useEffect(() => {
    if (reservationsNoticeOf(location.state) === null) return;
    void navigate(
      { pathname: location.pathname, search: location.search, hash: location.hash },
      { replace: true, state: null },
    );
  }, [location, navigate]);

  return notice;
}

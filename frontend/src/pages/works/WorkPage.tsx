import { useId } from 'react';
import { Link, useParams, useSearchParams } from 'react-router';
import { errorMessage } from '../../api/errorMessages';
import type { WorkPerformance, WorkSummary } from '../../api/types';
import { getWorks } from '../../api/works';
import { LoadStatus } from '../../components/LoadStatus';
import { useLoad } from '../../components/useLoad';
import { formatPrice, formatShortDate, formatTime, koreaDate, type KoreaDate } from '../../format';
import { FROM_WORK_STATE, HOME_PATH, performancePath, WORK_DATE_PARAM, workPath } from '../../paths';
import styles from './WorkPage.module.css';
import { WorkSwitcher } from './WorkSwitcher';

/**
 * 작품 화면 라우트(/works/:workId?date=2026-12-02, 로그인 필요 없음, spec 7.11).
 * 위쪽 포스터 줄로 작품을 바꿔도 화면을 새로 만들지 않는다. 작품 목록을 다시 불러오지 않고, 누른 포스터에 키보드 초점이 남는다(결정 0352).
 */
export function WorkRoute() {
  const { workId = '' } = useParams();
  return <WorkPage workId={workId} />;
}

/** 날짜 띠의 하루: 한국 날짜와 그날의 회차(서버 순서 = 시작 시각순) */
interface Day {
  date: KoreaDate;
  performances: WorkPerformance[];
}

/**
 * 작품 화면(회차 선택, 결정 0343·0350). 작품 목록 API(GET /api/works)에서 주소의 작품을 찾아 그린다. 공개 API라 토큰을 붙이지 않는다(R6).
 * 위쪽 포스터 줄에서 다른 작품을 고르고, 날짜 띠(위에 요일 또는 '오늘', 아래에 두 자리 일, 달이 바뀌는 날은 '12.1')에서 날짜를 고르면 그날의 시간 버튼이 나온다.
 * 시간 버튼은 그 회차의 좌석 선택 화면 링크다(로그인은 그 화면의 가드가 맡는다).
 * 고른 날짜는 주소(?date=)에 담는다. 날짜를 고르면 지금 기록을 바꾸고(뒤로가기가 날짜를 되돌리지 않음), 작품을 바꾸면 기록에 쌓인다.
 * 없는 작품이거나 회차가 모두 시작해 목록에 없는 작품(R7)이면 '요청한 정보를 찾을 수 없습니다.'와 '공연 목록' 링크를 보여 준다.
 */
function WorkPage({ workId }: { workId: string }) {
  const titleId = useId();
  const state = useLoad(getWorks);
  const [searchParams, setSearchParams] = useSearchParams();
  const work = state.status === 'success' ? (state.data.find((candidate) => String(candidate.id) === workId) ?? null) : null;

  return (
    <section className={styles.page} aria-labelledby={titleId}>
      <h1 id={titleId}>회차 선택</h1>
      <LoadStatus state={state} />
      {state.status === 'success' &&
        (work === null ? (
          <>
            <p role="alert" className={styles.alert}>
              {errorMessage('NOT_FOUND')}
            </p>
            <Link className={styles.listLink} to={HOME_PATH}>
              공연 목록
            </Link>
          </>
        ) : (
          <WorkSessions
            works={state.data}
            work={work}
            dateKey={searchParams.get(WORK_DATE_PARAM)}
            onSelectDate={(key) => setSearchParams({ [WORK_DATE_PARAM]: key }, { replace: true })}
          />
        ))}
    </section>
  );
}

interface WorkSessionsProps {
  /** 모든 작품(서버 순서). 위쪽 포스터 줄에 놓는다. */
  works: WorkSummary[];
  /** 주소의 작품 */
  work: WorkSummary;
  /** 주소의 날짜(?date=, 한국 날짜 `2026-12-02`). 없거나 그날 회차가 없으면 가장 이른 날을 고른다. */
  dateKey: string | null;
  /** 날짜 버튼을 누르면 그 날짜(한국 날짜)를 주소에 담는다. */
  onSelectDate: (key: string) => void;
}

/** 위쪽 포스터 줄, 작품 정보(제목, 모두 같으면 장소·가격), 날짜 띠, 고른 날의 시간 버튼 */
function WorkSessions({ works, work, dateKey, onSelectDate }: WorkSessionsProps) {
  const days = groupByKoreaDate(work.performances);
  const shared = sharedVenueAndPrice(work.performances);
  // 주소의 날짜가 없거나 잘못됐거나 그날 회차가 없으면 가장 이른 날을 고른다(서버가 시작 시각순으로 준다). 오류로 보지 않는다.
  const selected = days.find((day) => day.date.key === dateKey) ?? days[0];
  // 오늘(한국 날짜)인 날짜 버튼은 요일 대신 '오늘'을 쓴다. 기기 시계로 화면을 그릴 때 정한다.
  const todayKey = koreaDate(new Date().toISOString()).key;

  return (
    <>
      {/* 다른 작품의 포스터는 지금 고른 날짜를 넘긴다. 그 작품에 같은 날짜의 회차가 없으면 그 작품의 가장 이른 날이다(결정 0350). */}
      <WorkSwitcher works={works} currentId={work.id} pathFor={(other) => workPath(other.id, dateKeyFor(other, selected?.date.key))} />
      <div className={styles.info}>
        <h2 className={styles.title}>{work.title}</h2>
        {shared && (
          <>
            <p className={styles.detail}>{shared.venue}</p>
            <p className={styles.price}>{formatPrice(shared.price)}</p>
          </>
        )}
      </div>
      {selected !== undefined && (
        <>
          <div className={styles.dates} role="group" aria-label="날짜">
            {days.map((day, index) => {
              const isToday = day.date.key === todayKey;
              const monthChanged = index > 0 && days[index - 1].date.month !== day.date.month;
              const date = formatShortDate(day.performances[0].startsAt);
              return (
                <button
                  key={day.date.key}
                  type="button"
                  className={styles.date}
                  aria-label={isToday ? `${date} 오늘` : date}
                  aria-pressed={day === selected}
                  onClick={() => onSelectDate(day.date.key)}
                >
                  <span className={styles.dateWeekday}>{isToday ? '오늘' : day.date.weekday}</span>
                  <span className={styles.dateDay}>{monthChanged ? `${day.date.month}.${day.date.day}` : day.date.day.padStart(2, '0')}</span>
                </button>
              );
            })}
          </div>
          <h3 className={styles.selectedDate}>{formatShortDate(selected.performances[0].startsAt)}</h3>
          <ul className={styles.times} aria-label="시간">
            {selected.performances.map((performance) => (
              <li key={performance.id}>
                <TimeLink performance={performance} showVenueAndPrice={shared === null} />
              </li>
            ))}
          </ul>
        </>
      )}
    </>
  );
}

/**
 * 시간 버튼(좌석 선택 화면 링크). 글자는 '19:30'과 그 아래 남은 좌석 수('76/100석', 0석이면 '매진')이고,
 * 장소·가격이 회차마다 다른 작품이면 그 아래에 그 회차의 장소·가격을 함께 쓴다.
 * 남은 좌석 수는 작품 화면을 열 때 받은 값 그대로다(기기 시계로 다시 세지 않고 실시간으로 바뀌지 않는다, spec 7.11). '매진'이어도 누를 수 있다.
 * 접근성 이름은 날짜와 보이는 글자다(예: '11. 30.(월) 19:30 76/100석(남은 좌석 76석, 전체 100석)'). 링크만 모아 듣는 화면 읽기 프로그램 사용자도
 * 어느 날의 회차인지, 두 숫자 중 어느 것이 남은 좌석인지 안다(결정 0344·0490).
 */
function TimeLink({ performance, showVenueAndPrice }: { performance: WorkPerformance; showVenueAndPrice: boolean }) {
  const time = formatTime(performance.startsAt);
  const price = formatPrice(performance.price);
  const label = [formatShortDate(performance.startsAt), time, seatCountLabel(performance), ...(showVenueAndPrice ? [performance.venue, price] : [])];

  return (
    // 좌석 선택 화면의 '대기 취소'가 기록을 되돌려 이 화면으로 오게 작품 화면에서 왔다고 표시한다(spec 7.13).
    <Link className={styles.time} to={performancePath(performance.id)} state={FROM_WORK_STATE} aria-label={label.join(' ')}>
      <span className={styles.timeText}>{time}</span>
      {performance.remainingSeats === 0 ? (
        <span className={styles.timeSoldOut}>매진</span>
      ) : (
        // 남은 좌석 숫자만 진하고 굵게, '/100석'은 회색이다(결정 0492). 글자는 이어져 '76/100석'으로 읽힌다.
        <span className={styles.timeSeats}>
          <span className={styles.timeSeatsRemaining}>{performance.remainingSeats}</span>/{performance.totalSeats}석
        </span>
      )}
      {showVenueAndPrice && (
        <>
          <span className={styles.timeDetail}>{performance.venue}</span>
          <span className={styles.timeDetail}>{price}</span>
        </>
      )}
    </Link>
  );
}

/** 시간 버튼의 접근성 이름에 넣을 남은 좌석 수: 보이는 글자('76/100석' 또는 '매진')와 남은·전체 좌석 풀이 */
function seatCountLabel({ remainingSeats, totalSeats }: WorkPerformance): string {
  if (remainingSeats === 0) return '매진';
  return `${remainingSeats}/${totalSeats}석(남은 좌석 ${remainingSeats}석, 전체 ${totalSeats}석)`;
}

/** 회차를 한국 날짜로 묶는다. 날짜와 날짜 안의 회차는 받은 순서(시작 시각순) 그대로다. */
function groupByKoreaDate(performances: WorkPerformance[]): Day[] {
  const days: Day[] = [];
  for (const performance of performances) {
    const date = koreaDate(performance.startsAt);
    const last = days.at(-1);
    if (last !== undefined && last.date.key === date.key) {
      last.performances.push(performance);
    } else {
      days.push({ date, performances: [performance] });
    }
  }
  return days;
}

/**
 * 작품을 바꿀 때 그 작품에서 고를 날짜(한국 날짜). preferred(지금 고른 날짜)에 그 작품의 회차가 있으면 그 날짜, 없으면 그 작품의 가장 이른 날이다.
 * 회차가 없는 작품(서버가 주지 않는다)이면 날짜 없이 간다.
 */
function dateKeyFor(work: WorkSummary, preferred: string | undefined): string | undefined {
  const keys = work.performances.map((performance) => koreaDate(performance.startsAt).key);
  return keys.find((key) => key === preferred) ?? keys[0];
}

/** 회차가 모두 같은 장소·가격이면 그 장소·가격, 하나라도 다르면(또는 회차가 없으면) null */
function sharedVenueAndPrice(performances: WorkPerformance[]): { venue: string; price: number } | null {
  const [first, ...rest] = performances;
  if (first === undefined) return null;
  const same = rest.every((performance) => performance.venue === first.venue && performance.price === first.price);
  return same ? { venue: first.venue, price: first.price } : null;
}

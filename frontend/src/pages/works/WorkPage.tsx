import { useId, useState } from 'react';
import { Link, useParams } from 'react-router';
import { errorMessage } from '../../api/errorMessages';
import type { WorkPerformance, WorkSummary } from '../../api/types';
import { getWorks } from '../../api/works';
import { LoadStatus } from '../../components/LoadStatus';
import { Poster } from '../../components/Poster';
import { useLoad } from '../../components/useLoad';
import { formatPrice, formatShortDate, formatTime, koreaDate, type KoreaDate } from '../../format';
import { HOME_PATH, performancePath } from '../../paths';
import styles from './WorkPage.module.css';

/**
 * 작품 화면 라우트(/works/:workId, 로그인 필요 없음, spec 7.11). 작품이 바뀌면 고른 날짜가 남지 않도록 작품마다 화면을 새로 만든다.
 */
export function WorkRoute() {
  const { workId = '' } = useParams();
  return <WorkPage key={workId} workId={workId} />;
}

/** 날짜 띠의 하루: 한국 날짜와 그날의 회차(서버 순서 = 시작 시각순) */
interface Day {
  date: KoreaDate;
  performances: WorkPerformance[];
}

/**
 * 작품 화면(회차 선택, 결정 0343). 작품 목록 API(GET /api/works)에서 주소의 작품을 찾아 그린다. 공개 API라 토큰을 붙이지 않는다(R6).
 * 날짜 띠(위에 요일 또는 '오늘', 아래에 두 자리 일, 달이 바뀌는 날은 '12.1')에서 날짜를 고르면 그날의 시간 버튼이 나오고, 시간 버튼은 그 회차의 좌석 선택 화면 링크다(로그인은 그 화면의 가드가 맡는다).
 * 없는 작품이거나 회차가 모두 시작해 목록에 없는 작품(R7)이면 '요청한 정보를 찾을 수 없습니다.'와 '공연 목록' 링크를 보여 준다.
 */
function WorkPage({ workId }: { workId: string }) {
  const titleId = useId();
  const state = useLoad(getWorks);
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
          <WorkSessions work={work} />
        ))}
    </section>
  );
}

/** 작품 정보(작은 포스터, 제목, 모두 같으면 장소·가격), 날짜 띠, 고른 날의 시간 버튼 */
function WorkSessions({ work }: { work: WorkSummary }) {
  const days = groupByKoreaDate(work.performances);
  const shared = sharedVenueAndPrice(work.performances);
  // 처음에는 가장 이른 날을 고른다(서버가 시작 시각순으로 준다).
  const [selectedKey, setSelectedKey] = useState<string | null>(null);
  const selected = days.find((day) => day.date.key === selectedKey) ?? days[0];
  // 오늘(한국 날짜)인 날짜 버튼은 요일 대신 '오늘'을 쓴다. 기기 시계로 화면을 그릴 때 정한다.
  const todayKey = koreaDate(new Date().toISOString()).key;

  return (
    <>
      <div className={styles.info}>
        {/* 작품 제목이 글자로 옆에 있어 대체 글을 비운 꾸밈 그림이다(결정 0300). */}
        <Poster src={work.posterUrl} alt="" />
        <div className={styles.infoText}>
          <h2 className={styles.title}>{work.title}</h2>
          {shared && (
            <>
              <p className={styles.detail}>{shared.venue}</p>
              <p className={styles.price}>{formatPrice(shared.price)}</p>
            </>
          )}
        </div>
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
                  onClick={() => setSelectedKey(day.date.key)}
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
 * 시간 버튼(좌석 선택 화면 링크). 글자는 '19:30'이고, 장소·가격이 회차마다 다른 작품이면 그 회차의 장소·가격을 함께 쓴다.
 * 접근성 이름은 날짜와 보이는 글자다(예: '11. 30.(월) 19:30'). 링크만 모아 듣는 화면 읽기 프로그램 사용자도 어느 날의 회차인지 안다(결정 0344).
 */
function TimeLink({ performance, showVenueAndPrice }: { performance: WorkPerformance; showVenueAndPrice: boolean }) {
  const time = formatTime(performance.startsAt);
  const price = formatPrice(performance.price);
  const label = [formatShortDate(performance.startsAt), time, ...(showVenueAndPrice ? [performance.venue, price] : [])];

  return (
    <Link className={styles.time} to={performancePath(performance.id)} aria-label={label.join(' ')}>
      <span className={styles.timeText}>{time}</span>
      {showVenueAndPrice && (
        <>
          <span className={styles.timeDetail}>{performance.venue}</span>
          <span className={styles.timeDetail}>{price}</span>
        </>
      )}
    </Link>
  );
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

/** 회차가 모두 같은 장소·가격이면 그 장소·가격, 하나라도 다르면(또는 회차가 없으면) null */
function sharedVenueAndPrice(performances: WorkPerformance[]): { venue: string; price: number } | null {
  const [first, ...rest] = performances;
  if (first === undefined) return null;
  const same = rest.every((performance) => performance.venue === first.venue && performance.price === first.price);
  return same ? { venue: first.venue, price: first.price } : null;
}

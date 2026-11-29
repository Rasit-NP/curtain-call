import { useId } from 'react';
import { Link } from 'react-router';
import type { WorkPerformance, WorkSummary } from '../../api/types';
import { getWorks } from '../../api/works';
import { LoadStatus } from '../../components/LoadStatus';
import { Poster } from '../../components/Poster';
import { useLoad } from '../../components/useLoad';
import { formatPrice, formatShortDateTime } from '../../format';
import { performancePath } from '../../paths';
import styles from './PerformanceListPage.module.css';

/**
 * 공연 목록 화면(/, 로그인 필요 없음, spec 7.7). 서버가 준 순서(가장 이른 회차순)대로 작품마다 카드 하나를 보여 준다.
 * 작품 목록 API는 공개 API라 토큰을 붙이지 않는다(R6).
 * 포스터는 네 화면 중 가장 크다. 휴대폰은 왼쪽 포스터·오른쪽 정보, 넓은 화면은 포스터가 위인 카드를 여러 열로 놓는다(결정 0300·0301).
 */
export function PerformanceListPage() {
  const titleId = useId();
  const state = useLoad(getWorks);

  return (
    <section className={styles.page} aria-labelledby={titleId}>
      <h1 id={titleId}>공연 목록</h1>
      <LoadStatus state={state} />
      {state.status === 'success' &&
        (state.data.length === 0 ? (
          <p role="status">예정된 공연이 없습니다.</p>
        ) : (
          <ul className={styles.list} aria-labelledby={titleId}>
            {state.data.map((work) => (
              <li key={work.id}>
                <WorkCard work={work} />
              </li>
            ))}
          </ul>
        ))}
    </section>
  );
}

/**
 * 작품 카드(결정 0340). 카드 전체는 링크가 아니고, 회차 버튼만 그 회차의 좌석 선택 화면 링크다. 회차는 접지 않고 모두 보여 준다.
 * 회차가 모두 같은 장소·가격이면 카드에 한 번 쓰고, 다르면 회차 버튼마다 장소·가격을 쓴다.
 * 포스터 옆에 제목이 글자로 있어 포스터는 대체 글을 비운 꾸밈 그림이다(결정 0300). 카드는 제목이 이름인 article이다.
 */
function WorkCard({ work }: { work: WorkSummary }) {
  const titleId = useId();
  const shared = sharedVenueAndPrice(work.performances);

  return (
    <article className={styles.card} aria-labelledby={titleId}>
      <Poster src={work.posterUrl} alt="" />
      <div className={styles.body}>
        <h2 id={titleId} className={styles.title}>
          {work.title}
        </h2>
        {shared && (
          <>
            <p className={styles.detail}>{shared.venue}</p>
            <p className={styles.price}>{formatPrice(shared.price)}</p>
          </>
        )}
      </div>
      <ul className={styles.sessions} aria-label="회차">
        {work.performances.map((performance) => (
          <li key={performance.id}>
            <SessionLink title={work.title} performance={performance} showVenueAndPrice={shared === null} />
          </li>
        ))}
      </ul>
    </article>
  );
}

/**
 * 회차 버튼(좌석 선택 화면 링크). 글자는 연도를 뺀 일시이고, 장소·가격이 회차마다 다른 작품이면 그 회차의 장소·가격을 함께 쓴다.
 * 접근성 이름은 '작품 제목 + 보이는 글자'다. 링크 목록만 듣는 화면 읽기 프로그램 사용자도 어느 작품의 어느 회차인지 알 수 있다(결정 0341).
 */
function SessionLink({
  title,
  performance,
  showVenueAndPrice,
}: {
  title: string;
  performance: WorkPerformance;
  showVenueAndPrice: boolean;
}) {
  const dateTime = formatShortDateTime(performance.startsAt);
  const price = formatPrice(performance.price);
  const label = showVenueAndPrice ? [title, dateTime, performance.venue, price] : [title, dateTime];

  return (
    <Link className={styles.session} to={performancePath(performance.id)} aria-label={label.join(' ')}>
      <span className={styles.sessionTime}>{dateTime}</span>
      {showVenueAndPrice && (
        <>
          <span className={styles.sessionDetail}>{performance.venue}</span>
          <span className={styles.sessionDetail}>{price}</span>
        </>
      )}
    </Link>
  );
}

/** 회차가 모두 같은 장소·가격이면 그 장소·가격, 하나라도 다르면(또는 회차가 없으면) null */
function sharedVenueAndPrice(performances: WorkPerformance[]): { venue: string; price: number } | null {
  const [first, ...rest] = performances;
  if (first === undefined) return null;
  const same = rest.every((performance) => performance.venue === first.venue && performance.price === first.price);
  return same ? { venue: first.venue, price: first.price } : null;
}

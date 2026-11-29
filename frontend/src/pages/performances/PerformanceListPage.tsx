import { useId } from 'react';
import { Link } from 'react-router';
import { getWorks } from '../../api/works';
import { LoadStatus } from '../../components/LoadStatus';
import { Poster } from '../../components/Poster';
import { useLoad } from '../../components/useLoad';
import { workPath } from '../../paths';
import styles from './PerformanceListPage.module.css';

/**
 * 공연 목록 화면(/, 로그인 필요 없음, spec 7.7). 서버가 준 순서(가장 이른 회차순)대로 작품마다 카드 하나를 보여 준다(결정 0343).
 * 카드에는 포스터와 제목만 있고, 카드 전체가 작품 화면(/works/{id}) 링크다. 날짜·시간은 작품 화면에서 고른다.
 * 작품 목록 API는 공개 API라 토큰을 붙이지 않는다(R6).
 * 포스터는 네 화면 중 가장 크다. 휴대폰은 왼쪽 포스터·오른쪽 제목, 넓은 화면은 포스터가 위인 카드를 여러 열로 놓는다(결정 0300·0301).
 * 포스터 옆에 제목이 글자로 있어 대체 글을 비운 꾸밈 그림으로 둔다. 링크 이름은 작품 제목뿐이다.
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
                <Link className={styles.item} to={workPath(work.id)}>
                  <Poster src={work.posterUrl} alt="" />
                  <h2 className={styles.title}>{work.title}</h2>
                </Link>
              </li>
            ))}
          </ul>
        ))}
    </section>
  );
}

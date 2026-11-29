import { useCallback, useEffect, useLayoutEffect, useRef, useState } from 'react';
import { Link } from 'react-router';
import type { WorkSummary } from '../../api/types';
import { Poster } from '../../components/Poster';
import styles from './WorkSwitcher.module.css';

interface WorkSwitcherProps {
  /** 모든 작품. 서버가 준 순서(가장 이른 회차순) 그대로 놓는다. */
  works: WorkSummary[];
  /** 지금 작품의 id. 이 작품의 포스터를 크게 보이고 골라진 것(aria-current="page")으로 둔다. */
  currentId: number;
  /** 작품의 포스터를 누르면 갈 주소(작품 화면, 날짜 포함) */
  pathFor: (work: WorkSummary) => string;
}

/** 포스터 줄을 옆으로 넘길 수 있는지: 넘치는지, 맨 앞·맨 끝인지 */
interface ScrollState {
  overflow: boolean;
  atStart: boolean;
  atEnd: boolean;
}

/** 화살표를 한 번 누를 때 넘기는 양(보이는 폭에 대한 비율). 앞에 보이던 포스터가 조금 남아 어디서 넘어왔는지 안다. */
const PAGE_RATIO = 0.8;

/**
 * 작품 화면 위쪽의 포스터 줄(#100, 결정 0350·0351). 모든 작품의 포스터를 서버 순서로 한 줄에 놓고, 지금 작품의 포스터만 크게 보인다.
 * 포스터는 그 작품의 작품 화면 링크다(이름 = 작품 제목, 포스터는 꾸밈 그림). 지금 작품은 aria-current="page"이고, 다시 눌러도 방문 기록에 쌓지 않는다.
 * 줄이 넘치면 옆으로 밀어 넘기고, 넓은 화면에서는 줄 양옆의 화살표로도 넘긴다(화살표는 넘칠 때만, 끝에 닿은 쪽은 누를 수 없음).
 */
export function WorkSwitcher({ works, currentId, pathFor }: WorkSwitcherProps) {
  const listRef = useRef<HTMLUListElement>(null);
  const currentRef = useRef<HTMLAnchorElement>(null);
  const previousRef = useRef<HTMLButtonElement>(null);
  const nextRef = useRef<HTMLButtonElement>(null);
  // 화면에 처음 놓을 때는 지금 포스터 자리로 바로 옮기고, 그 뒤(작품을 바꾸거나 뒤로가기)에는 부드럽게 넘긴다.
  const placedRef = useRef(false);
  const [scroll, setScroll] = useState<ScrollState>({ overflow: false, atStart: true, atEnd: true });

  const measure = useCallback(() => {
    const list = listRef.current;
    if (list === null) return;
    // 1px 안쪽의 차이는 소수점 배치의 반올림이라 넘침·끝으로 보지 않는다.
    const max = list.scrollWidth - list.clientWidth;
    const next: ScrollState = { overflow: max > 1, atStart: list.scrollLeft <= 1, atEnd: list.scrollLeft >= max - 1 };
    setScroll((previous) =>
      previous.overflow === next.overflow && previous.atStart === next.atStart && previous.atEnd === next.atEnd ? previous : next,
    );
  }, []);

  // 지금 작품의 포스터가 줄 안에 다 보이게 옆으로만 넘긴다(작품을 바꾸면 그 포스터가 커진다). 화면을 세로로 움직이지 않으려고 scrollIntoView를 쓰지 않는다.
  // 줄의 안쪽 여백까지 비워 두어, 줄 끝의 포스터도 강조 테두리가 잘리지 않는다.
  // 처음 놓을 때는 CSS의 부드러운 넘김(scroll-behavior)을 쓰지 않아, 화면을 열자마자 줄이 미끄러지지 않는다.
  useLayoutEffect(() => {
    const list = listRef.current;
    const item = currentRef.current;
    if (list !== null && item !== null) {
      const listBox = list.getBoundingClientRect();
      const itemBox = item.getBoundingClientRect();
      const { paddingLeft, paddingRight } = getComputedStyle(list);
      const start = listBox.left + (parseFloat(paddingLeft) || 0);
      const end = listBox.right - (parseFloat(paddingRight) || 0);
      const shift = itemBox.left < start ? itemBox.left - start : itemBox.right > end ? itemBox.right - end : 0;
      if (shift !== 0) {
        const left = list.scrollLeft + shift;
        if (!placedRef.current && typeof list.scrollTo === 'function') list.scrollTo({ left, behavior: 'instant' });
        else list.scrollLeft = left;
      }
    }
    placedRef.current = true;
    measure();
  }, [currentId, measure]);

  // 화면 폭이 바뀌면(회전, 창 크기) 넘침을 다시 잰다.
  useEffect(() => {
    const list = listRef.current;
    if (list === null || typeof ResizeObserver === 'undefined') return;
    const observer = new ResizeObserver(measure);
    observer.observe(list);
    return () => observer.disconnect();
  }, [measure]);

  function scrollByPage(direction: -1 | 1) {
    const list = listRef.current;
    if (list === null) return;
    const max = list.scrollWidth - list.clientWidth;
    const left = Math.min(max, Math.max(0, list.scrollLeft + direction * list.clientWidth * PAGE_RATIO));
    // 부드럽게 넘기는 것은 CSS(scroll-behavior)가 맡는다. 움직임 줄이기를 켠 사용자에게는 바로 넘어간다.
    list.scrollLeft = left;
    // 이 화살표가 끝에 닿아 누를 수 없게 되면, 초점이 문서 처음으로 빠지지 않도록 반대쪽 화살표로 옮긴다(키보드 사용자).
    const reachedEnd = direction === 1 ? left >= max - 1 : left <= 1;
    if (reachedEnd) (direction === 1 ? previousRef : nextRef).current?.focus();
    measure();
  }

  return (
    <nav className={styles.switcher} aria-label="작품">
      {scroll.overflow && (
        <button
          ref={previousRef}
          type="button"
          className={styles.arrow}
          aria-label="이전 작품 보기"
          disabled={scroll.atStart}
          onClick={() => scrollByPage(-1)}
        >
          <Chevron direction="left" />
        </button>
      )}
      <ul ref={listRef} className={styles.list} onScroll={measure}>
        {works.map((work) => {
          const current = work.id === currentId;
          return (
            <li key={work.id} className={current ? styles.currentItem : styles.item}>
              <Link
                ref={current ? currentRef : undefined}
                className={styles.link}
                to={pathFor(work)}
                replace={current}
                aria-current={current ? 'page' : undefined}
                aria-label={work.title}
              >
                {/* 링크 이름이 작품 제목이라 포스터는 대체 글을 비운 꾸밈 그림이다(결정 0351). */}
                <Poster className={styles.poster} src={work.posterUrl} alt="" />
              </Link>
            </li>
          );
        })}
      </ul>
      {scroll.overflow && (
        <button
          ref={nextRef}
          type="button"
          className={styles.arrow}
          aria-label="다음 작품 보기"
          disabled={scroll.atEnd}
          onClick={() => scrollByPage(1)}
        >
          <Chevron direction="right" />
        </button>
      )}
    </nav>
  );
}

/** 화살표 버튼의 꺾쇠 그림. 버튼 이름이 따로 있어 화면 읽기 프로그램에는 드러내지 않는다. */
function Chevron({ direction }: { direction: 'left' | 'right' }) {
  return (
    <svg className={styles.chevron} viewBox="0 0 24 24" aria-hidden="true" focusable="false">
      <path d={direction === 'left' ? 'M15 5l-7 7 7 7' : 'M9 5l7 7-7 7'} />
    </svg>
  );
}

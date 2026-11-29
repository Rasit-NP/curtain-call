import type { CSSProperties, ReactNode } from 'react';
import styles from './SeatMap.module.css';

/** 배치도에 놓을 좌석. 격자 위치는 spec 2.1 '좌석 위치'이고 1번째 줄이 무대 쪽이다. */
export interface SeatPosition {
  id: number;
  gridRow: number;
  gridColumn: number;
}

/** 범례 한 줄: 견본 칸의 모양(좌석과 같은 클래스)과 이름 */
export interface SeatMapLegendItem {
  label: string;
  swatchClassName: string;
}

interface SeatMapProps<T extends SeatPosition> {
  /** 1석 이상. 격자 크기는 좌석 위치의 최댓값이다. */
  seats: T[];
  /**
   * 좌석 하나를 그린다. className(칸의 기본 모양)과 style(격자 위치)을 좌석 요소에 그대로 붙인다.
   * 모양(상태별 색)은 화면이 정한다.
   */
  renderSeat: (seat: T, className: string, style: CSSProperties) => ReactNode;
  legend: SeatMapLegendItem[];
  /** 범례 목록의 이름(없으면 이름 없는 목록) */
  legendLabel?: string;
}

/**
 * 좌석 배치도: '무대', 좌석 격자(이름이 '좌석'인 group), 범례(spec 7.2·7.12). 좌석 선택 화면과 예매 상세의 '좌석 보기'가 함께 쓴다.
 * 칸 크기는 배치도 폭과 칸 수로 정해져 좁은 화면에서 줄어든다(최대 44px, 최소 28px, 결정 0285). 칸 수가 많아 최소 크기로도
 * 들어가지 않는 배치도만 배치도 안에서 가로로 스크롤한다.
 */
export function SeatMap<T extends SeatPosition>({ seats, renderSeat, legend, legendLabel }: SeatMapProps<T>) {
  const rows = Math.max(...seats.map((seat) => seat.gridRow));
  const columns = Math.max(...seats.map((seat) => seat.gridColumn));

  return (
    <div className={styles.map}>
      <div className={styles.hall}>
        <div className={styles.hallInner}>
          <div className={styles.stage}>무대</div>
          <div
            role="group"
            aria-label="좌석"
            className={styles.grid}
            // 칸 크기(--seat-cell)는 CSS가 배치도 폭과 칸 수(--seat-columns)로 정한다.
            style={
              {
                '--seat-columns': columns,
                gridTemplateRows: `repeat(${rows}, var(--seat-cell))`,
                gridTemplateColumns: `repeat(${columns}, var(--seat-cell))`,
              } as CSSProperties
            }
          >
            {seats.map((seat) => renderSeat(seat, styles.seat, { gridRow: seat.gridRow, gridColumn: seat.gridColumn }))}
          </div>
        </div>
      </div>
      <ul className={styles.legend} aria-label={legendLabel}>
        {legend.map((item) => (
          <li key={item.label}>
            <span className={`${styles.swatch} ${item.swatchClassName}`} aria-hidden="true" />
            {item.label}
          </li>
        ))}
      </ul>
    </div>
  );
}

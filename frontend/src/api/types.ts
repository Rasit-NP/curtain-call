// API 응답 객체(spec 5). 같은 이름의 객체는 모든 응답에서 모양이 같다.
// 시각은 ISO 8601 UTC 문자열, 금액은 원 단위 정수다(spec 3장).

export interface PerformanceSummary {
  id: number;
  title: string;
  venue: string;
  /** 공연 시작 시각(UTC). 화면에는 한국 시간으로 보여 준다. */
  startsAt: string;
  /** 1석 가격(원) */
  price: number;
  /**
   * 작품 포스터의 같은 출처 경로(예: /posters/small-room-hamlet.svg)이거나 null(spec 5, 결정 0273). 화면은 Poster로 보여 주고, null이면 기본 이미지다.
   * posterUrl이 생기기 전에 저장된 결제 응답을 같은 멱등 키로 다시 받으면 이 항목이 없다(spec 6.7). Poster는 없음도 null처럼 다룬다.
   */
  posterUrl: string | null;
}

/** 작품의 회차(spec 5 WorkPerformance). 장소와 가격은 회차마다 가진다. */
export interface WorkPerformance {
  /** 공연(회차) id. 좌석 선택 화면(/performances/{id})의 그 id다. */
  id: number;
  /** 공연 시작 시각(UTC). 화면에는 한국 시간으로 보여 준다. */
  startsAt: string;
  venue: string;
  /** 1석 가격(원) */
  price: number;
}

/**
 * 작품(GET /api/works, spec 5 WorkSummary). 작품은 첫 회차의 startsAt 오름차순이고,
 * performances는 시작하지 않은 회차만 startsAt 오름차순이다(R7). 시작하지 않은 회차가 없는 작품은 오지 않는다.
 */
export interface WorkSummary {
  id: number;
  title: string;
  /** 작품 포스터의 같은 출처 경로이거나 null(PerformanceSummary.posterUrl과 같은 규칙) */
  posterUrl: string | null;
  performances: WorkPerformance[];
}

/** 좌석의 API 상태(spec 2.2). 만료된 선점의 좌석은 AVAILABLE로 온다. */
export type SeatStatus = 'AVAILABLE' | 'HELD' | 'SOLD';

/** 공연 상세의 좌석(spec 5). 표시 이름은 row·number, 배치 격자 위치는 gridRow·gridColumn(1부터, spec 2.1 '좌석 위치')이다. */
export interface Seat {
  id: number;
  row: string;
  number: number;
  /** 격자의 몇 번째 줄인지. 1번째 줄이 무대 쪽이다. */
  gridRow: number;
  /** 격자의 몇 번째 칸인지 */
  gridColumn: number;
  status: SeatStatus;
}

/** 공연 상세(GET /api/performances/{id}, spec 6.3). 좌석은 row, number 오름차순이다. */
export interface PerformanceDetail extends PerformanceSummary {
  seats: Seat[];
}

export interface SeatRef {
  id: number;
  row: string;
  number: number;
}

/** 선점(spec 5). 유효하면 ACTIVE, 만료됐으면 EXPIRED다. */
export interface Hold {
  id: number;
  status: 'ACTIVE' | 'EXPIRED';
  performance: PerformanceSummary;
  /** row, number 오름차순 */
  seats: SeatRef[];
  /** 결제할 금액(원) */
  amount: number;
  /** 만료 시각(UTC). 이 시각과 같거나 지나면 만료다(R3). */
  expiresAt: string;
}

export interface Reservation {
  id: number;
  performance: PerformanceSummary;
  /** row, number 오름차순 */
  seats: SeatRef[];
  /** 결제 금액(원) */
  amount: number;
  reservedAt: string;
}

/** 결제 승인 응답(POST /api/payments의 201, spec 6.7) */
export interface PaymentResult {
  paymentId: number;
  /** 결제 금액(원) */
  amount: number;
  /** 결제로 만든 예매 */
  reservation: Reservation;
}

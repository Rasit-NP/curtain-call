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
  /**
   * 남은 좌석 수(0 이상). 요청 때의 서버 시계로 센, 좌석 선택 화면에서 '선택 가능'으로 보일(API 상태 AVAILABLE) 좌석 수다(R3·R9).
   * 화면은 이 값을 그대로 보여 주고 기기 시계로 다시 세지 않는다(spec 6.12, 7.11).
   */
  remainingSeats: number;
  /** 좌석 상태와 관계없이 그 회차의 전체 좌석 수 */
  totalSeats: number;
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

/**
 * 좌석 알림(spec 6.16)의 seats 이벤트 항목(spec 5 SeatStatus). id는 Seat.id, status는 Seat.status와 같은 API 상태다.
 * 명세의 객체 이름(SeatStatus)이 위의 좌석 상태 값 타입과 겹쳐 Item을 붙였다.
 */
export interface SeatStatusItem {
  id: number;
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

/**
 * 내 예매(GET /api/reservations, spec 5 MyReservation, 6.8)의 항목. Reservation의 항목에 giftedBy와 splittable, checkedInAt을 더한 것이다.
 * 결제 응답(Reservation)에는 모두 없다. 이미 저장된 멱등 응답과 모양이 달라지기 때문이다(spec 5, 결정 0400·0664·0704).
 */
export interface MyReservation extends Reservation {
  /** 선물받은 예매(R10)면 보낸 사람의 닉네임, 아니면 null. null이어도 항목은 늘 있다. */
  giftedBy: string | null;
  /** 이 예매의 결제가 나눠 선물할 수 있는 결제면 true(spec 5). 선물할 수 있는지, 좌석 수와는 따로다. */
  splittable: boolean;
  /** 입장 처리(R15)한 시각(UTC), 입장 전이면 null. 내 예매 목록은 이 값을 보이지 않는다(spec 7.12). */
  checkedInAt: string | null;
}

/**
 * 예매 취소 가능 여부(spec 2.2, R9). 서버가 응답을 만들 때의 시각으로 판정한다. 화면은 기기 시계로 다시 판단하지 않는다.
 * AVAILABLE: 이 화면에서 취소할 수 있다(시작 20분 전까지). ON_SITE: 시작 20분 전부터 시작 전까지(현장 취소만). CLOSED: 시작했다(R7).
 */
export type Cancellation = 'AVAILABLE' | 'ON_SITE' | 'CLOSED';

/** 좌석 위치(spec 5 SeatPlace). Seat에서 status를 뺀 것이다. 다른 사용자가 산 좌석을 드러내지 않으려고 상태를 담지 않는다. */
export interface SeatPlace {
  id: number;
  row: string;
  number: number;
  /** 격자의 몇 번째 줄인지. 1번째 줄이 무대 쪽이다. */
  gridRow: number;
  /** 격자의 몇 번째 칸인지 */
  gridColumn: number;
}

/**
 * 내 예매 상세(GET /api/reservations/{id}, spec 5 ReservationDetail, 6.14). id·performance·seats·amount·reservedAt은 Reservation과 같다.
 * 취소한 예매는 오지 않는다(404).
 */
export interface ReservationDetail extends Reservation {
  /** 예매번호(예: 2026-1201-4839-2071, spec 2.1) */
  reservationNumber: string;
  cancellation: Cancellation;
  /** 그 공연의 모든 좌석 위치(row, number 오름차순). 내 좌석은 seats의 id로 찾는다. */
  seatMap: SeatPlace[];
  /**
   * 선물받은 예매(R10)면 보낸 사람의 닉네임, 아니면 null. 화면은 이 값과 cancellation으로 '선물하기'를 누를 수 있는지 정한다(spec 5, 7.12).
   * 선물할 수 있는지를 따로 담는 항목은 없다.
   */
  giftedBy: string | null;
  /**
   * 이 예매의 결제가 나눠 선물할 수 있는 결제면 true(spec 5, R10). 선물할 수 있는지, 좌석 수, 선물받은 예매인지와는 따로다.
   * 화면은 선물 창에서 좌석을 고르게 할지(2석 이상이고 true) 정한다(spec 7.12).
   */
  splittable: boolean;
  /**
   * 이 예매의 지금 입장 코드(R14, spec 2.7). 화면이 QR 코드로 그리고 글자로는 보이지 않는다(spec 7.12).
   * 나눠 선물·통째 선물로 바뀌면 다음 상세 응답부터 새 값이다. 입장한 뒤에도 담는다.
   */
  entryCode: string;
  /**
   * 입장 처리(R15)한 시각(UTC), 입장 전이면 null. 있으면 화면은 QR 코드 대신 입장 완료를 보이고 '예매 취소'·'선물하기'를 막는다(spec 7.12).
   */
  checkedInAt: string | null;
}

/**
 * 입장 처리의 성공 응답(POST /api/staff/performances/{id}/check-ins, spec 5 CheckIn, 6.18). 매수는 seats의 수다.
 * 닉네임·선물 여부 같은 회원 정보는 담지 않는다.
 */
export interface CheckIn {
  reservationNumber: string;
  /** 그 회차 */
  performance: PerformanceSummary;
  /** 입장한 좌석(그 예매의 모든 좌석, row·number 오름차순) */
  seats: SeatRef[];
  /** 기록한 입장 시각(UTC) */
  checkedInAt: string;
}

/**
 * 결제창의 종류(spec 6.7). TOSS는 토스 테스트 모드(운영·스테이징 서버), FAKE는 가짜 토스(그 밖의 서버)라 화면이 가짜 결제창을 띄운다(spec 7.3).
 */
export type PaymentGateway = 'TOSS' | 'FAKE';

/** 결제 준비 응답(POST /api/payments의 201, spec 6.7) */
export interface PaymentPreparation {
  /** 서버가 만든 주문 번호. 토스에 보내는 주문 번호이고 결제 승인의 멱등 키다(spec 6.7.1). */
  orderId: string;
  /** 결제창에 보이는 주문 이름(예: '작은 방의 햄릿 2석') */
  orderName: string;
  /** 결제 금액(원). 이 값으로 결제창을 연다. */
  amount: number;
  gateway: PaymentGateway;
  /** 토스 결제창 SDK에 넣는 화면용 키(공개 값). FAKE면 null이다. */
  clientKey: string | null;
}

/** 결제 승인 요청(POST /api/payments/confirm, spec 6.7). 결제창이 성공 주소에 붙여 준 값 그대로다. */
export interface PaymentConfirmRequest {
  orderId: string;
  paymentKey: string;
  amount: number;
}

/** 결제 승인 응답(POST /api/payments/confirm의 201, spec 6.7) */
export interface PaymentResult {
  paymentId: number;
  /** 결제 금액(원) */
  amount: number;
  /** 결제로 만든 예매 */
  reservation: Reservation;
}

/**
 * 대기열의 내 자리(spec 5 QueueStatus, 6.17). WAITING은 줄에 서 있음, ADMITTED는 입장해 좌석을 선점할 수 있음(R13).
 * ahead는 내 앞에 기다리는 사람 수(0 이상, 입장했으면 0)다. 입장 인원은 담기지 않는다(결정 0610의 2·8번).
 */
export interface QueueStatus {
  status: 'WAITING' | 'ADMITTED';
  ahead: number;
}

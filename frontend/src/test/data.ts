import type {
  CheckIn,
  Hold,
  MyReservation,
  PaymentPreparation,
  PaymentResult,
  PerformanceDetail,
  PerformanceSummary,
  Reservation,
  ReservationDetail,
  Seat,
  SeatPlace,
  SeatRef,
  WorkPerformance,
  WorkSummary,
} from '../api/types';

// 테스트 데이터 생성 함수. 테스트마다 필요한 값만 덮어써서 만든다(spec 5 응답 객체).

export function aPerformance(overrides: Partial<PerformanceSummary> = {}): PerformanceSummary {
  return {
    id: 1,
    title: '작은 방의 햄릿',
    venue: '대학로 커튼홀',
    startsAt: '2026-12-20T10:00:00Z',
    price: 30000,
    // 백엔드가 이 작품에 주는 경로(spec 2.5, 결정 0273). 포스터가 없는 공연을 볼 때는 null로 덮어쓴다.
    posterUrl: '/posters/small-room-hamlet.svg',
    ...overrides,
  };
}

/** 작품의 회차(spec 5 WorkPerformance). 남은 좌석은 기본 76/100석이다. */
export function aWorkPerformance(overrides: Partial<WorkPerformance> = {}): WorkPerformance {
  return { id: 1, startsAt: '2026-11-30T10:30:00Z', venue: '대학로 커튼홀', price: 30000, remainingSeats: 76, totalSeats: 100, ...overrides };
}

/** 작품(spec 5 WorkSummary). 회차를 주지 않으면 기본 회차 하나다. */
export function aWork(overrides: Partial<WorkSummary> = {}): WorkSummary {
  return {
    id: 1,
    title: '작은 방의 햄릿',
    posterUrl: '/posters/small-room-hamlet.svg',
    performances: [aWorkPerformance()],
    ...overrides,
  };
}

export function aSeat(overrides: Partial<Seat> = {}): Seat {
  return { id: 101, row: 'A', number: 1, gridRow: 1, gridColumn: 1, status: 'AVAILABLE', ...overrides };
}

export function aPerformanceDetail(overrides: Partial<PerformanceDetail> = {}): PerformanceDetail {
  return { ...aPerformance(), seats: [aSeat()], ...overrides };
}

export function aSeatRef(overrides: Partial<SeatRef> = {}): SeatRef {
  return { id: 101, row: 'A', number: 1, ...overrides };
}

export function aHold(overrides: Partial<Hold> = {}): Hold {
  return {
    id: 31,
    status: 'ACTIVE',
    performance: aPerformance(),
    seats: [aSeatRef()],
    amount: 30000,
    expiresAt: '2026-12-01T10:05:00Z',
    ...overrides,
  };
}

export function aReservation(overrides: Partial<Reservation> = {}): Reservation {
  return {
    id: 1,
    performance: aPerformance(),
    seats: [aSeatRef()],
    amount: 30000,
    reservedAt: '2026-12-01T03:00:00Z',
    ...overrides,
  };
}

/** 내 예매의 항목(spec 5 MyReservation). 기본은 선물받지 않은(giftedBy가 null), 나눠 선물할 수 있는 결제(splittable)의 입장 전(checkedInAt이 null) 예매다. */
export function aMyReservation(overrides: Partial<MyReservation> = {}): MyReservation {
  return { ...aReservation(), giftedBy: null, splittable: true, checkedInAt: null, ...overrides };
}

/** 입장 코드(spec 2.7): 'CC1-' + 16진수 대문자 32자. 테스트 데이터의 기본값이다. */
export const ENTRY_CODE = 'CC1-3F2A9C0E5B7D41E8A0C6D2B4F1E9A7C3';

/** 좌석 위치(spec 5 SeatPlace, 상태 없음) */
export function aSeatPlace(overrides: Partial<SeatPlace> = {}): SeatPlace {
  return { id: 101, row: 'A', number: 1, gridRow: 1, gridColumn: 1, ...overrides };
}

/**
 * 내 예매 상세(spec 5 ReservationDetail). 기본은 취소·선물할 수 있는(AVAILABLE, giftedBy가 null), 나눠 선물할 수 있는 결제(splittable)의
 * 입장 전(checkedInAt이 null) 예매이고 입장 코드는 ENTRY_CODE다.
 */
export function aReservationDetail(overrides: Partial<ReservationDetail> = {}): ReservationDetail {
  return {
    ...aReservation(),
    reservationNumber: '2026-1201-4839-2071',
    cancellation: 'AVAILABLE',
    seatMap: [aSeatPlace()],
    giftedBy: null,
    splittable: true,
    entryCode: ENTRY_CODE,
    checkedInAt: null,
    ...overrides,
  };
}

/** 입장 처리의 성공 응답(spec 5 CheckIn, 6.18). 기본은 A1·A2 2매다. */
export function aCheckIn(overrides: Partial<CheckIn> = {}): CheckIn {
  return {
    reservationNumber: '2026-1201-4839-2071',
    performance: aPerformance(),
    seats: [aSeatRef(), aSeatRef({ id: 102, number: 2 })],
    checkedInAt: '2026-12-20T09:30:00Z',
    ...overrides,
  };
}

/** 결제 승인 응답(spec 6.7의 201) */
/** 결제 준비 응답(spec 6.7). 기본은 가짜 토스(FAKE, clientKey null)다. */
export function aPaymentPreparation(overrides: Partial<PaymentPreparation> = {}): PaymentPreparation {
  return {
    orderId: 'c3f1a9e2-6b7d-4e0a-9f12-3a4b5c6d7e8f',
    orderName: '작은 방의 햄릿 2석',
    amount: 60000,
    gateway: 'FAKE',
    clientKey: null,
    ...overrides,
  };
}

export function aPaymentResult(overrides: Partial<PaymentResult> = {}): PaymentResult {
  return { paymentId: 9, amount: 30000, reservation: aReservation({ id: 5 }), ...overrides };
}

import type { SeatRef } from './api/types';

// 화면에 보여 줄 값의 형식(spec 7.5). API의 시각은 UTC이고 화면에는 한국 시간으로 보여 준다(spec 3장).

const KOREA_TIME_ZONE = 'Asia/Seoul';

const dateTimeParts = new Intl.DateTimeFormat('ko-KR', {
  timeZone: KOREA_TIME_ZONE,
  year: 'numeric',
  month: 'numeric',
  day: 'numeric',
  weekday: 'short',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
});

/** UTC 시각 문자열을 한국 시간 '2026. 12. 20.(일) 19:00' 형식으로 바꾼다(spec 7.5). */
export function formatDateTime(isoInstant: string): string {
  const { year, month, day, weekday, time } = koreaParts(isoInstant);
  return `${year}. ${month}. ${day}.(${weekday}) ${time}`;
}

/** UTC 시각 문자열을 연도를 뺀 한국 시간 '11. 30.(월)' 형식으로 바꾼다. 회차 선택 화면의 고른 날짜에 쓴다(spec 7.11). */
export function formatShortDate(isoInstant: string): string {
  const { month, day, weekday } = koreaParts(isoInstant);
  return `${month}. ${day}.(${weekday})`;
}

/** UTC 시각 문자열을 한국 시간 '19:30' 형식(시·분 두 자리)으로 바꾼다. 회차 선택 화면의 시간 버튼에 쓴다(spec 7.11). */
export function formatTime(isoInstant: string): string {
  return koreaParts(isoInstant).time;
}

/** 한국 날짜. key('2026-11-30')로 같은 날의 회차를 묶고, month·day·weekday는 날짜 띠의 버튼에 보여 준다(spec 7.11). */
export interface KoreaDate {
  key: string;
  month: string;
  day: string;
  weekday: string;
}

/** UTC 시각 문자열이 한국 시간으로 어느 날인지(한국 시간 자정에 날짜가 바뀐다) */
export function koreaDate(isoInstant: string): KoreaDate {
  const { year, month, day, weekday } = koreaParts(isoInstant);
  return { key: `${year}-${month.padStart(2, '0')}-${day.padStart(2, '0')}`, month, day, weekday };
}

/**
 * 한국 시간의 연도, 월, 일(앞에 0 없음), 요일, '시:분'(두 자리).
 * 브라우저 언어 설정마다 다른 기본 형식에 기대지 않도록 각 부분을 받아 직접 이어 붙인다.
 */
function koreaParts(isoInstant: string): { year: string; month: string; day: string; weekday: string; time: string } {
  const parts = Object.fromEntries(
    dateTimeParts.formatToParts(new Date(isoInstant)).map((part) => [part.type, part.value]),
  ) as Partial<Record<Intl.DateTimeFormatPartTypes, string>>;
  const hour = (parts.hour ?? '').padStart(2, '0');
  const minute = (parts.minute ?? '').padStart(2, '0');
  return {
    year: parts.year ?? '',
    month: parts.month ?? '',
    day: parts.day ?? '',
    weekday: parts.weekday ?? '',
    time: `${hour}:${minute}`,
  };
}

/** 원 단위 금액을 '30,000원' 형식으로 바꾼다. */
export function formatPrice(won: number): string {
  return `${won.toLocaleString('ko-KR')}원`;
}

/** 좌석 표시 이름. 줄과 번호를 붙여 'A3'처럼 쓴다(spec 2.1). 모든 화면이 이 함수로 좌석 이름을 만든다. */
export function seatName(seat: Pick<SeatRef, 'row' | 'number'>): string {
  return `${seat.row}${seat.number}`;
}

/** 좌석을 받은 순서대로 'A1, A2' 형식으로 이어 붙인다. */
export function formatSeats(seats: SeatRef[]): string {
  return seats.map(seatName).join(', ');
}

/**
 * 좌석 번호를 한자어 수로 읽을 때 끝 숫자의 소리에 받침이 있는지. 0(영)·1(일)·3(삼)·6(육)·7(칠)·8(팔)은 받침이 있고,
 * 10·20·100처럼 0으로 끝나는 수는 십·백으로 읽어 역시 받침이 있다. 2(이)·4(사)·5(오)·9(구)는 받침이 없다.
 */
const FINAL_CONSONANT_DIGITS = new Set(['0', '1', '3', '6', '7', '8']);

/**
 * 좌석을 formatSeats처럼 잇고 목적격 조사를 붙인다. 'A3, A4를', 'A1, A3을'(결정 0680의 4번: 마지막 좌석 번호를 읽는 소리로 고른다).
 * 나눠 선물 뒤 안내 '{닉네임}님에게 A3, A4를 선물했습니다.'(spec 7.12)가 쓴다. 좌석 목록은 비어 있지 않다.
 */
export function formatSeatsWithObjectParticle(seats: SeatRef[]): string {
  const last = String(seats[seats.length - 1].number);
  return `${formatSeats(seats)}${FINAL_CONSONANT_DIGITS.has(last[last.length - 1]) ? '을' : '를'}`;
}

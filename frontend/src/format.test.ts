import { describe, expect, it } from 'vitest';
import { formatDateTime, formatPrice, formatSeats, formatSeatsWithObjectParticle, formatShortDate, formatTime, koreaDate, seatName } from './format';

describe('일시 형식', () => {
  it('UTC 시각을 한국 시간으로 바꿔 "2026. 12. 20.(일) 19:00" 형식으로 보여 준다', () => {
    expect(formatDateTime('2026-12-20T10:00:00Z')).toBe('2026. 12. 20.(일) 19:00');
  });

  it('한국 시간으로 자정을 넘으면 다음 날로 보여 주고, 월·일은 앞에 0을 붙이지 않는다', () => {
    expect(formatDateTime('2027-01-15T15:30:00Z')).toBe('2027. 1. 16.(토) 00:30');
  });

  it('한국 시간으로 자정 1분 전이면 같은 날이다', () => {
    expect(formatDateTime('2027-01-15T14:59:00Z')).toBe('2027. 1. 15.(금) 23:59');
  });

  it('한국 시간으로 해가 바뀌는 경계도 다음 해로 보여 준다', () => {
    expect(formatDateTime('2026-12-31T15:00:00Z')).toBe('2027. 1. 1.(금) 00:00');
  });
});

describe('회차 선택 화면의 날짜·시간 형식(spec 7.11)', () => {
  it('날짜는 연도를 뺀 한국 시간 "11. 30.(월)", 시간은 "19:30" 형식이다', () => {
    expect(formatShortDate('2026-11-30T10:30:00Z')).toBe('11. 30.(월)');
    expect(formatTime('2026-11-30T10:30:00Z')).toBe('19:30');
    expect(formatTime('2026-11-30T00:05:00Z')).toBe('09:05');
  });

  it('한국 시간으로 자정을 넘으면 다음 날이고, 해가 바뀌어도 연도는 쓰지 않는다', () => {
    expect(formatShortDate('2027-01-15T15:30:00Z')).toBe('1. 16.(토)');
    expect(formatTime('2027-01-15T15:30:00Z')).toBe('00:30');
    expect(formatShortDate('2026-12-31T14:59:00Z')).toBe('12. 31.(목)');
    expect(formatShortDate('2026-12-31T15:00:00Z')).toBe('1. 1.(금)');
  });

  it('한국 날짜(묶는 열쇠, 달, 일, 요일)는 UTC 15:00에 다음 날로 바뀐다', () => {
    expect(koreaDate('2026-12-02T14:59:00Z')).toEqual({ key: '2026-12-02', month: '12', day: '2', weekday: '수' });
    expect(koreaDate('2026-12-02T15:00:00Z')).toEqual({ key: '2026-12-03', month: '12', day: '3', weekday: '목' });
    expect(koreaDate('2026-12-31T15:00:00Z')).toEqual({ key: '2027-01-01', month: '1', day: '1', weekday: '금' });
  });
});

describe('가격 형식', () => {
  it.each([
    [30000, '30,000원'],
    [0, '0원'],
    [1234567, '1,234,567원'],
  ])('%i원은 "%s"로 보여 준다', (price, expected) => {
    expect(formatPrice(price)).toBe(expected);
  });
});

describe('좌석 형식', () => {
  it('좌석 표시 이름은 줄과 번호를 붙여 쓴다(A3, B10)', () => {
    expect(seatName({ row: 'A', number: 3 })).toBe('A3');
    expect(seatName({ row: 'B', number: 10 })).toBe('B10');
  });

  it('좌석을 받은 순서대로 "A1, A2"처럼 보여 준다', () => {
    expect(
      formatSeats([
        { id: 1, row: 'A', number: 1 },
        { id: 2, row: 'A', number: 2 },
        { id: 3, row: 'B', number: 10 },
      ]),
    ).toBe('A1, A2, B10');
  });

  it.each([
    [0, '을'],
    [1, '을'],
    [2, '를'],
    [3, '을'],
    [4, '를'],
    [5, '를'],
    [6, '을'],
    [7, '을'],
    [8, '을'],
    [9, '를'],
    [10, '을'],
    [12, '를'],
  ])('좌석 목록 뒤의 "을/를"은 마지막 좌석 번호를 읽는 소리로 고른다(%i → %s, 결정 0680의 4번)', (number, particle) => {
    expect(formatSeatsWithObjectParticle([{ id: 1, row: 'B', number }])).toBe(`B${number}${particle}`);
  });

  it('여러 좌석이면 쉼표로 잇고 마지막 좌석으로 "을/를"을 고른다(A3, A4를 / A1, A3을)', () => {
    expect(
      formatSeatsWithObjectParticle([
        { id: 3, row: 'A', number: 3 },
        { id: 4, row: 'A', number: 4 },
      ]),
    ).toBe('A3, A4를');
    expect(
      formatSeatsWithObjectParticle([
        { id: 1, row: 'A', number: 1 },
        { id: 3, row: 'A', number: 3 },
      ]),
    ).toBe('A1, A3을');
  });
});

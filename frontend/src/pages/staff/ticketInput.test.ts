import { describe, expect, it } from 'vitest';
import { formatReservationNumber, isEntryCode } from './ticketInput';

describe('예매번호 칸의 모양', () => {
  it.each([
    ['', ''],
    ['2', '2'],
    ['2026', '2026'],
    ['2026-', '2026-'],
    ['20261', '2026-1'],
    ['2026-1201-', '2026-1201-'],
    ['2026-1201-4839-', '2026-1201-4839-'],
    ['2026120148392071', '2026-1201-4839-2071'],
    ['2026-1201-4839-2071-', '2026-1201-4839-2071'],
    ['202-', '202'],
    ['-', ''],
    ['2026--', '2026-'],
    ['20261201483920719', '2026-1201-4839-2071'],
    ['a2b0c2d6', '2026'],
  ])('%j → %j', (typed, shown) => {
    expect(formatReservationNumber(typed)).toBe(shown);
  });
});

describe('입장 코드 모양', () => {
  it('CC1-와 16진수 대문자 32자만 입장 코드다', () => {
    const code = `CC1-${'0123456789ABCDEF'.repeat(2)}`;
    expect(isEntryCode(code)).toBe(true);
    expect(isEntryCode(code.toLowerCase())).toBe(false);
    expect(isEntryCode(`${code}\n`)).toBe(false);
    expect(isEntryCode(`CC2-${code.slice(4)}`)).toBe(false);
  });
});

import { describe, expect, it } from 'vitest';
import { checkAllFields, checkField, FIELD_HINTS, type SignupValues } from './signupRules';

// 회원가입 칸 검사(spec 6.11, Issue #87 '이미 정한 정책' 1번). 서버 규칙(backend NewAccount)과 같은 경계값으로 본다.
// 규칙(안내 글자)에 맞지 않을 뿐이면 그 칸의 안내 글자를 돌려준다. 화면은 안내 글자를 오류로(빨간색) 바꿔 보여 준다.

const USERNAME_HINT = '영문 소문자로 시작, 영문 소문자·숫자·-·_ 4~20자';
const PASSWORD_HINT = '영문·숫자·특수문자 8~64자(공백 제외)';
const NICKNAME_HINT = '한글·영문·숫자 2~10자';

const VALID: SignupValues = {
  username: 'curtain_fan',
  password: 'pass-word1!',
  passwordConfirm: 'pass-word1!',
  nickname: '커튼콜관객',
};

function values(overrides: Partial<SignupValues>): SignupValues {
  return { ...VALID, ...overrides };
}

describe('회원가입 칸 안내 글자', () => {
  it('아이디·비밀번호·닉네임 칸에 규칙 안내가 있고, 비밀번호 확인 칸에는 없다', () => {
    expect(FIELD_HINTS).toEqual({ username: USERNAME_HINT, password: PASSWORD_HINT, nickname: NICKNAME_HINT });
  });
});

describe('회원가입 칸 검사: 모두 맞음', () => {
  it('모든 칸이 규칙에 맞으면 문구가 없다', () => {
    expect(checkAllFields(VALID)).toEqual({ username: null, password: null, passwordConfirm: null, nickname: null });
  });
});

describe('회원가입 칸 검사: 빈칸', () => {
  it.each([
    ['username', '아이디를 입력해 주세요.'],
    ['password', '비밀번호를 입력해 주세요.'],
    ['passwordConfirm', '비밀번호 확인을 입력해 주세요.'],
    ['nickname', '닉네임을 입력해 주세요.'],
  ] as const)('%s 칸이 비어 있으면 "%s"', (field, message) => {
    expect(checkField(field, values({ [field]: '' }))).toBe(message);
  });
});

describe('회원가입 칸 검사: 아이디', () => {
  it.each([
    ['4자', 'abcd'],
    ['20자', 'a'.repeat(20)],
    ['숫자·-·_ 섞임', 'a1-b_2'],
  ])('%s는 통과한다', (_, username) => {
    expect(checkField('username', values({ username }))).toBeNull();
  });

  it.each([
    ['3자', 'abc'],
    ['21자', 'a'.repeat(21)],
    ['숫자로 시작', '1abcd'],
    ['_로 시작', '_abcd'],
    ['허용하지 않는 문자(.)', 'ab.cd'],
    ['공백', 'ab cd'],
    ['앞뒤 공백(잘라 내지 않는다)', ' abcd '],
    ['한글', '커튼콜관객'],
  ])('%s는 안내 글자로 거절한다', (_, username) => {
    expect(checkField('username', values({ username }))).toBe(USERNAME_HINT);
  });

  it.each([
    ['첫 글자 대문자', 'Curtain'],
    ['가운데 대문자', 'curtainFan'],
    ['짧고 대문자', 'Ab'],
  ])('%s는 대문자 문구로 거절한다', (_, username) => {
    expect(checkField('username', values({ username }))).toBe('아이디에는 대문자를 쓸 수 없습니다.');
  });
});

describe('회원가입 칸 검사: 비밀번호', () => {
  it.each([
    ['8자', 'abcdefg1'],
    ['64자', 'a'.repeat(63) + '1'],
    ['ASCII 출력 문자 양 끝(!, ~)', '!abcdef~'],
  ])('%s는 통과한다', (_, password) => {
    expect(checkField('password', values({ password, passwordConfirm: password }))).toBeNull();
  });

  it.each([
    ['7자', 'abcdef1'],
    ['65자', 'a'.repeat(64) + '1'],
    ['공백', 'abcd efgh'],
    ['탭', 'abcd\tefgh'],
    ['ASCII 밖 문자(é)', 'abcdéfgh'],
  ])('%s는 안내 글자로 거절한다', (_, password) => {
    expect(checkField('password', values({ password, passwordConfirm: password }))).toBe(PASSWORD_HINT);
  });

  it.each([
    ['한글 입력 상태로 친 자모', 'ㅔㅁㄴㄴㅈㅐㄱㅇ'],
    ['완성형 한글이 섞임', 'password가1'],
    ['짧아도 한글 문구가 먼저', 'ㅁ'],
  ])('%s는 한/영 전환 문구로 거절한다', (_, password) => {
    expect(checkField('password', values({ password, passwordConfirm: password }))).toBe(
      '비밀번호에 한글이 들어 있습니다. 한/영 전환을 확인해 주세요.',
    );
  });

  it('아이디와 같은 비밀번호는 거절한다', () => {
    expect(checkField('password', values({ username: 'curtainfan', password: 'curtainfan', passwordConfirm: 'curtainfan' }))).toBe(
      '아이디와 다른 비밀번호를 입력해 주세요.',
    );
  });

  it('아이디와 대소문자만 다른 비밀번호는 통과한다(서버도 정확히 같을 때만 거절한다)', () => {
    expect(checkField('password', values({ username: 'curtainfan', password: 'CurtainFan' }))).toBeNull();
  });
});

describe('회원가입 칸 검사: 비밀번호 확인', () => {
  it('비밀번호와 같으면 통과한다', () => {
    expect(checkField('passwordConfirm', values({ password: 'pass-word1!', passwordConfirm: 'pass-word1!' }))).toBeNull();
  });

  it.each([
    ['한 글자 다름', 'pass-word1?'],
    ['대소문자 다름', 'Pass-word1!'],
    ['뒤에 공백', 'pass-word1! '],
  ])('비밀번호와 다르면(%s) 일치하지 않는다는 문구로 거절한다', (_, passwordConfirm) => {
    expect(checkField('passwordConfirm', values({ password: 'pass-word1!', passwordConfirm }))).toBe('비밀번호가 일치하지 않습니다.');
  });
});

describe('회원가입 칸 검사: 닉네임', () => {
  it.each([
    ['2자', '관객'],
    ['10자', '커튼콜을사랑하는관객'],
    ['영문 대소문자·숫자', 'Kim2'],
    ['한글을 풀어 쓴 형태(NFD)도 표준 형태(NFC)로 보고 통과', '커튼콜을사랑하는관객'.normalize('NFD')],
  ])('%s는 통과한다', (_, nickname) => {
    expect(checkField('nickname', values({ nickname }))).toBeNull();
  });

  it.each([
    ['1자', '관'],
    ['11자', '커튼콜을사랑하는관객님'],
    ['공백', '커튼 콜'],
    ['특수문자', '관객!'],
    ['자음이나 모음만 있는 글자', 'ㅋㅋㅋ'],
    ['밑줄', 'kim_lee'],
  ])('%s는 안내 글자로 거절한다', (_, nickname) => {
    expect(checkField('nickname', values({ nickname }))).toBe(NICKNAME_HINT);
  });
});

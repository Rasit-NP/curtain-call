// 회원가입 칸 검사(spec 6.11·7.10). 서버(backend NewAccount)와 같은 규칙을 화면이 먼저 검사해 칸 아래에 이유를 보여 준다.
// 서버 검사는 마지막 방어선이다. 문구는 Issue #87 '이미 정한 정책' 1번(사람, 2026-11-29) 그대로다.

export const SIGNUP_FIELDS = ['username', 'password', 'passwordConfirm', 'nickname'] as const;

export type SignupField = (typeof SIGNUP_FIELDS)[number];

export type SignupValues = Record<SignupField, string>;

export type SignupErrors = Record<SignupField, string | null>;

/** 칸 이름(라벨) */
export const FIELD_LABELS: Record<SignupField, string> = {
  username: '아이디',
  password: '비밀번호',
  passwordConfirm: '비밀번호 확인',
  nickname: '닉네임',
};

const USERNAME_HINT = '영문 소문자로 시작, 영문 소문자·숫자·-·_ 4~20자';
const PASSWORD_HINT = '영문·숫자·특수문자 8~64자(공백 제외)';
/** 닉네임 규칙 안내. 예매 선물 창의 받는 분 닉네임 칸도 같은 안내를 쓴다(spec 7.12). */
export const NICKNAME_HINT = '한글·영문·숫자 2~10자';

/** 칸 아래 늘 보이는 규칙 안내. 비밀번호 확인 칸에는 없다. */
export const FIELD_HINTS: Partial<Record<SignupField, string>> = {
  username: USERNAME_HINT,
  password: PASSWORD_HINT,
  nickname: NICKNAME_HINT,
};

/** 빈칸 문구. 칸마다 이름(과 그 받침에 맞는 조사)만 바뀐다. */
const REQUIRED_MESSAGES: Record<SignupField, string> = {
  username: '아이디를 입력해 주세요.',
  password: '비밀번호를 입력해 주세요.',
  passwordConfirm: '비밀번호 확인을 입력해 주세요.',
  nickname: '닉네임을 입력해 주세요.',
};

/** 서버와 같은 규칙. 아이디·비밀번호는 바꾸지 않고, 닉네임은 표준 형태(NFC)로 바꾼 뒤 본다(spec 6.11). */
const USERNAME = /^[a-z][a-z0-9_-]{3,19}$/;
const PASSWORD = /^[\x21-\x7E]{8,64}$/;
const NICKNAME = /^[가-힣A-Za-z0-9]{2,10}$/;

/**
 * 닉네임 규칙(spec 6.11)에 맞는지. 표준 형태(NFC)로 바꾼 뒤 본다. 회원가입의 닉네임 칸과 예매 선물 창의 받는 분 닉네임 칸(spec 7.12)이 함께 쓴다.
 */
export function isValidNickname(value: string): boolean {
  return NICKNAME.test(value.normalize('NFC'));
}

const UPPERCASE = /[A-Z]/;
/** 한글 입력 상태로 친 글자: 완성형, 자모(호환용 포함), 반각 자모 모두 */
const HANGUL = /\p{Script=Hangul}/u;

/**
 * 칸 하나를 검사한다. 맞으면 null, 아니면 칸 아래에 보여 줄 문구다.
 * 규칙(안내 글자)에 맞지 않을 뿐이면 그 칸의 안내 글자를 그대로 돌려준다. 화면은 안내 글자를 오류(빨간색)로 바꿔 보여 준다.
 * 따로 문구를 두는 경우(빈칸, 대문자 아이디, 한글 비밀번호, 아이디와 같은 비밀번호, 비밀번호 확인 불일치)만 다른 문구를 돌려준다.
 */
export function checkField(field: SignupField, values: SignupValues): string | null {
  const value = values[field];
  if (value === '') return REQUIRED_MESSAGES[field];
  switch (field) {
    case 'username':
      if (UPPERCASE.test(value)) return '아이디에는 대문자를 쓸 수 없습니다.';
      return USERNAME.test(value) ? null : USERNAME_HINT;
    case 'password':
      if (HANGUL.test(value)) return '비밀번호에 한글이 들어 있습니다. 한/영 전환을 확인해 주세요.';
      if (!PASSWORD.test(value)) return PASSWORD_HINT;
      return value === values.username ? '아이디와 다른 비밀번호를 입력해 주세요.' : null;
    case 'passwordConfirm':
      return value === values.password ? null : '비밀번호가 일치하지 않습니다.';
    case 'nickname':
      return isValidNickname(value) ? null : NICKNAME_HINT;
  }
}

/** 모든 칸을 검사한다. '가입하기'를 누를 때 쓴다. */
export function checkAllFields(values: SignupValues): SignupErrors {
  return {
    username: checkField('username', values),
    password: checkField('password', values),
    passwordConfirm: checkField('passwordConfirm', values),
    nickname: checkField('nickname', values),
  };
}

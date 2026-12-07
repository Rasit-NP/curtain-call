/**
 * E2E 전용 시드 계정(backend/src/main/resources/db/seed/V1000__seed_users.sql, 결정 0036). 시연용 계정(demo)은 쓰지 않는다(e2e/CLAUDE.md).
 * 시연·E2E 전용 계정이라 비밀번호를 저장소에 둔다(루트 CLAUDE.md '금지 사항'의 예외).
 */
export interface Account {
  username: string;
  password: string;
}

/** 회원가입할 계정(spec 6.11). 시드에 없는 계정이라 테스트가 값을 정한다(회원가입 API나 화면으로 만든다). */
export interface NewAccount extends Account {
  nickname: string;
}

/** 시나리오의 로그인 사용자 */
export const USER: Account = { username: 'e2e-user1', password: 'e2e-pass1' };

/** 시나리오 2의 '다른 사용자'. 브라우저 없이 API로만 행동한다. */
export const OTHER_USER: Account = { username: 'e2e-user2', password: 'e2e-pass2' };

/**
 * 대기열 시나리오에서 줄을 채우는 다른 사용자들(시나리오 5·14, 결정 0642). 시드의 다른 사용자(OTHER_USER) 하나로는 입장 인원을 채울 수 없어
 * 회원가입 API(`signUp`)로 만든다(결정 0320). 브라우저 없이 API로만 행동한다.
 */
export const QUEUE_FANS: NewAccount[] = [
  { username: 'queue-fan1', password: 'queue-pass1', nickname: '줄선관객하나' },
  { username: 'queue-fan2', password: 'queue-pass2', nickname: '줄선관객둘' },
];

/**
 * 직원 시드 계정(backend db/seed/V1008__seed_staff.sql, 모든 공연장의 입장 처리, 시나리오 5·16). 로그인하면 직원 화면(/staff)으로 간다(spec 7.1·7.14).
 */
export const STAFF: Account = { username: 'staff.demo', password: 'staff1234' };

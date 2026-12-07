-- 직원 계정 시드(Issue #175, R15, spec 2.5, 결정 0701의 4번·0702의 8번). local·e2e 프로필에서만 적용한다(test·prod는 db/seed를 읽지 않는다).
-- 시연·E2E 전용 계정이라 비밀번호를 저장소에 둔다(루트 CLAUDE.md '금지 사항'의 예외, README 안내). 실제 서비스 계정이 아니다.
--   staff.demo / staff1234   닉네임 '입장 직원', 모든 공연장
-- 아이디의 마침표와 닉네임의 공백은 회원가입 규칙(spec 6.11) 밖이라 가입으로는 같은 계정을 만들 수 없다. 시드 계정 가운데 이 닉네임만 가입 규칙 밖이다.
-- 해시는 PasswordEncoderFactories.createDelegatingPasswordEncoder()로 만들었다(BCrypt, strength 10). 운영 시연 데이터(db/demo/V15.1__demo_staff.sql)와 해시가 다르다.
INSERT INTO users (username, password_hash, nickname) VALUES
    ('staff.demo', '{bcrypt}$2a$10$x3TReY9uM0dXBFF5bE/bC.I.WhDWrxZPNcGffPoBxEGrW60Az8MNa', '입장 직원');

INSERT INTO staff_members (user_id, all_venues)
SELECT id, true FROM users WHERE username = 'staff.demo';

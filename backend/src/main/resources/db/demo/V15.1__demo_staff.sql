-- 운영(prod) 시연용 직원 계정(Issue #175, R15, spec 2.5, 결정 0701의 4번·0702의 8번·0710·0713). prod 프로필의 Flyway 위치(db/demo)에서만 적용한다. local·e2e는 시드 V1008이 같은 계정을 넣는다.
-- 시연 전용 계정이라 비밀번호를 저장소에 둔다(루트 CLAUDE.md '금지 사항'의 예외, README 안내). 실제 서비스 계정이 아니다.
--   staff.demo / staff1234   닉네임 '입장 직원', 모든 공연장
-- 해시는 PasswordEncoderFactories.createDelegatingPasswordEncoder()로 만들었다(BCrypt, strength 10).
--
-- 반복 마이그레이션(R__)이 아니라 버전 15.1이다(결정 0713). 배포가 상태 확인에 실패해 직전 판(V14까지 아는 백엔드)으로 되돌리면,
-- 직전 판은 DB에 적용된 반복 마이그레이션을 자기에게 없다는 이유로 검증에 실패해 뜨지 못한다(APPLIED_REPEATABLE_MIGRATION_NOT_RESOLVED).
-- 버전 15.1은 직전 판에게 아직 모르는 미래 버전이라 무시되고(Flyway의 *:future), 스키마 V15 바로 뒤에 돌며, 다음 스키마 마이그레이션(V16)보다 앞이라 순서 검증에도 걸리지 않는다.
-- db/migration에는 버전 15.1을 쓰지 않는다(prod에서 버전이 겹친다).
-- - 아이디가 이미 있으면 넣지 않는다(ON CONFLICT (username)). 마침표가 든 아이디는 회원가입으로 만들 수 없어(spec 6.11), 이미 있다면 사람이 넣은 같은 계정이다.
-- - 닉네임이 다른 계정과 겹치면(대소문자 무시 유니크 인덱스) 위 ON CONFLICT가 받지 않아 마이그레이션이 실패한다. 배포가 되돌려져 드러난다(조용히 직원 없이 넘어가지 않게).
--   닉네임에 공백이 있어 회원가입으로는 같은 닉네임을 만들 수 없으므로 보통은 생기지 않는다.
-- - 그다음 그 계정을 모든 공연장을 맡는 직원으로 넣는다. 이미 직원이면 그대로 둔다.
-- 버전 마이그레이션이라 한 번만 돈다. 다시 돌아도 같도록 ON CONFLICT는 그대로 둔다(ProdProfileTest가 시연 데이터 스크립트를 다시 실행해 본다).
INSERT INTO users (username, password_hash, nickname) VALUES
    ('staff.demo', '{bcrypt}$2a$10$pWzPf9oyYsOMXxy.Q41fEO/b2jbyD0Of0ZQA5mfQ34AoV9S1.q6Ya', '입장 직원')
ON CONFLICT (username) DO NOTHING;

INSERT INTO staff_members (user_id, all_venues)
SELECT id, true FROM users WHERE username = 'staff.demo'
ON CONFLICT (user_id) DO NOTHING;

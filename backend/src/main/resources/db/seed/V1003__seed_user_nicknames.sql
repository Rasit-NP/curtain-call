-- 시드 계정의 닉네임(Issue #83, 결정 0272). local·e2e 프로필에서만 적용한다. 계정 시드(V1000) 뒤에 실행된다.
-- V1000은 main에 병합된 시드라 고치지 않고, 닉네임이 생기기 전에 만든 그 계정들에 여기서 닉네임을 넣는다.
-- 값은 샘플 데이터다. 가입 규칙(완성형 한글·영문·숫자 2~10자)에 맞고 대소문자를 무시해도 서로 겹치지 않는다.
UPDATE users
SET nickname = CASE username
    WHEN 'demo' THEN '시연관객'
    WHEN 'e2e-user1' THEN 'E2E관객1'
    WHEN 'e2e-user2' THEN 'E2E관객2'
END
WHERE username IN ('demo', 'e2e-user1', 'e2e-user2');

-- 사용자 닉네임(Issue #83, spec 2.1, R8, 결정 0270·0271·0272).
--
-- 닉네임은 NFC로 바꾼 완성형 한글·영문 대소문자·숫자 2~10자다(응용 코드가 검사한다). 저장은 입력한 대소문자 그대로이고,
-- 같은 닉네임인지는 대소문자를 무시하고 판정한다. 그래서 유니크 제약은 lower(nickname)에 건다. 허용 문자가 ASCII 영문·숫자와 완성형 한글뿐이라
-- lower()는 DB 로캘과 상관없이 영문만 바꾼다. 같은 아이디·닉네임의 동시 가입(R8)도 이 인덱스와 uk_users_username이 막는다.
--
-- NOT NULL을 걸지 않는다: local·e2e 시드 V1000__seed_users.sql(main에 병합돼 고칠 수 없다)은 닉네임 없이 계정을 넣고,
-- 빈 DB에서는 이 마이그레이션 뒤에 실행된다. 시드 계정의 닉네임은 V1003__seed_user_nicknames.sql이 채운다.
-- 계정을 만드는 길(회원가입, 시드, 운영 시연 데이터)은 모두 닉네임을 넣는다.
ALTER TABLE users ADD COLUMN nickname VARCHAR(10);

-- 이미 있는 계정의 닉네임을 채운다(한 번만 도는 버전 마이그레이션).
-- 배포 서버에는 시연 계정 demo1~demo5가 이미 있다. 반복 마이그레이션 R__demo_users.sql은 없는 행만 넣으므로(결정 0213) 이 행들을 채우지 못한다.
-- 값은 R__demo_users.sql이 빈 DB에 넣는 값과 같다(ProdExistingDataMigrationTest가 두 길의 결과를 비교한다).
UPDATE users
SET nickname = CASE username
    WHEN 'demo1' THEN '시연관객1'
    WHEN 'demo2' THEN '시연관객2'
    WHEN 'demo3' THEN '시연관객3'
    WHEN 'demo4' THEN '시연관객4'
    WHEN 'demo5' THEN '시연관객5'
END
WHERE username IN ('demo1', 'demo2', 'demo3', 'demo4', 'demo5') AND nickname IS NULL;

-- 그 밖에 이미 있는 계정(로컬 개발 DB의 시드 계정 등)은 겹치지 않는 '회원{id}'로 채운다. 로컬 시드 계정은 이어서 V1003이 시드 값으로 바꾼다.
UPDATE users SET nickname = '회원' || id WHERE nickname IS NULL;

CREATE UNIQUE INDEX uk_users_nickname_lower ON users (lower(nickname));

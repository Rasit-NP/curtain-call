-- 작품(Issue #96, spec 2.1, 결정 0330·0331).
--
-- 작품은 공연(회차)이 가리키는 제목과 포스터다. 작품 정보는 제목과 포스터뿐이고 장소와 가격은 회차에 둔다(사람이 정함).
-- 제목은 작품마다 다르다: 공연 주기 생성과 이 마이그레이션이 제목으로 작품을 찾고, 목록에 같은 제목의 작품이 둘 나오지 않는다.
-- 제목은 공백 문자만으로 될 수 없다(btrim은 공백만 지워 탭·줄바꿈뿐인 제목을 막지 못한다).
-- 포스터 주소는 같은 출처의 경로이거나 NULL이다. 제약은 공연 행의 것(V8, 결정 0273)과 같다.
CREATE TABLE works (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    title      VARCHAR(200) NOT NULL,
    poster_url VARCHAR(200),
    CONSTRAINT uk_works_title UNIQUE (title),
    CONSTRAINT ck_works_title_not_blank CHECK (title ~ '[^[:space:]]'),
    CONSTRAINT ck_works_poster_url_same_origin_path CHECK (poster_url ~ '^/[A-Za-z0-9][A-Za-z0-9._/-]*$')
);

-- 공연은 작품을 가리킨다.
-- NOT NULL을 걸지 않는다: local·e2e 시드 V1002__seed_performances.sql(main에 병합돼 고칠 수 없다)은 작품 없이 공연을 넣고,
-- 빈 DB에서는 이 마이그레이션 뒤에 실행된다. 그 공연들은 V1005__seed_performance_works.sql이 작품에 잇는다(V7의 닉네임과 같은 사정).
-- 공연을 만드는 길(공연 주기 생성, 시드, 이 마이그레이션)은 모두 작품을 넣는다.
ALTER TABLE performances ADD COLUMN work_id BIGINT REFERENCES works (id);
CREATE INDEX ix_performances_work_id ON performances (work_id);

-- 이미 있는 공연을 작품으로 옮긴다(한 번만 도는 버전 마이그레이션).
-- 배포 서버의 DB는 초기화하지 않으므로(결정 0211) 공연 주기 생성이 만든 회차가 있다. 제목이 같은 회차는 작품 하나를 가리킨다.
-- 작품의 포스터는 그 제목의 회차 중 포스터가 있는 가장 최근(id가 가장 큰) 회차의 것이다. 회차마다 포스터가 다르지 않지만(공연 주기 생성은 작품마다 같은 경로를 넣는다),
-- 포스터가 없는 회차가 섞여 있어도 작품이 포스터를 잃지 않게 한다.
-- 작품 id는 그 제목의 첫 회차(id) 순서로 매긴다. 공연 주기 생성이 공연장 순서대로 만든 순서와 같아, 첫 회차가 같은 시각인 작품의 순서(작품 id 오름차순)가 바뀌지 않는다.
INSERT INTO works (title, poster_url)
SELECT title, poster_url
FROM (
    SELECT DISTINCT ON (title) title, poster_url, min(id) OVER (PARTITION BY title) AS first_performance_id
    FROM performances
    ORDER BY title, poster_url IS NULL, id DESC
) AS titles
ORDER BY first_performance_id;

UPDATE performances p
SET work_id = w.id
FROM works w
WHERE w.title = p.title;

-- 공연 행의 제목·포스터는 쓰지 않는다. 응답의 title·posterUrl은 작품에서 온다.
-- 열을 지우지 않는다: 빈 DB에서 이 마이그레이션 뒤에 도는 local·e2e 시드 V1002(제목을 넣음)·V1004(포스터를 채움)가 이 열에 쓴다.
-- 값도 지우지 않는다: 이 배포를 되돌려(서버의 rollback) 이전 판의 앱이 뜨면 이미 있던 회차의 제목·포스터를 그대로 읽는다.
-- 새로 만드는 회차는 제목을 넣지 않으므로 NOT NULL을 푼다.
ALTER TABLE performances ALTER COLUMN title DROP NOT NULL;
COMMENT ON COLUMN performances.title IS '쓰지 않는다(Issue #96). 제목은 works.title이다. local·e2e 시드 V1002가 쓰므로 남긴다.';
COMMENT ON COLUMN performances.poster_url IS '쓰지 않는다(Issue #96). 포스터는 works.poster_url이다. local·e2e 시드 V1004가 쓰므로 남긴다.';

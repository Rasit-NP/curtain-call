-- 시드 공연의 작품(Issue #96, 결정 0331). local·e2e 프로필에서만 적용한다. 공연 시드(V1002)와 포스터 시드(V1004) 뒤에 실행된다.
-- V1002·V1004는 main에 병합된 시드라 고치지 않는다. 빈 DB에서는 두 시드가 V9(작품 테이블과 옮기기)보다 뒤에 돌아 작품 없이 공연을 넣으므로,
-- 여기서 V9와 같은 방법으로 작품을 만들어 잇는다: 제목마다 작품 하나, 포스터는 그 제목의 회차 중 포스터가 있는 가장 최근 회차의 것, 작품 id는 첫 회차 순서.
-- 이미 작품에 이어진 공연(V9가 옮긴 사람의 개발 DB의 공연)은 건드리지 않는다. 같은 제목의 작품이 있으면 그 작품을 쓴다.
INSERT INTO works (title, poster_url)
SELECT title, poster_url
FROM (
    SELECT DISTINCT ON (title) title, poster_url, min(id) OVER (PARTITION BY title) AS first_performance_id
    FROM performances
    WHERE work_id IS NULL
    ORDER BY title, poster_url IS NULL, id DESC
) AS titles
ORDER BY first_performance_id
ON CONFLICT (title) DO NOTHING;

UPDATE performances p
SET work_id = w.id
FROM works w
WHERE p.work_id IS NULL AND w.title = p.title;

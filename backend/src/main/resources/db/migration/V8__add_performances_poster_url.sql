-- 공연 포스터 주소(Issue #83, spec 5 PerformanceSummary.posterUrl, 결정 0270·0273).
--
-- 값은 같은 출처의 경로(예: /posters/small-room-hamlet.svg)이거나 NULL이다. NULL이면 화면이 기본 이미지를 보여 준다.
-- 화면이 이 값을 그대로 이미지 주소로 쓰므로 다른 출처(https://..., //host, /\host)와 상대 경로·쿼리를 DB에서 막는다:
-- '/' 다음 첫 글자는 영문·숫자이고, 나머지는 영문·숫자와 . _ - / 만 쓴다.
-- 포스터는 작품마다 정해져 있고, 공연 주기 생성(PerformanceSchedule)이 공연을 만들 때 제목·가격처럼 함께 넣는다.
ALTER TABLE performances
    ADD COLUMN poster_url VARCHAR(200),
    ADD CONSTRAINT ck_performances_poster_url_same_origin_path
        CHECK (poster_url ~ '^/[A-Za-z0-9][A-Za-z0-9._/-]*$');

-- 이미 있는 공연의 포스터를 채운다(한 번만 도는 버전 마이그레이션).
-- 배포 서버에는 포스터 없이 만들어진 앞으로의 공연이 있고, 공연 주기 생성은 이미 있는 공연을 건너뛰므로(결정 0234) 여기서 채운다.
-- 제목이 작품을 가리킨다. 경로는 #84가 frontend/public/posters/에 만드는 파일과 같다. 그 밖의 제목은 NULL로 둔다.
UPDATE performances
SET poster_url = CASE title
    WHEN '작은 방의 햄릿' THEN '/posters/small-room-hamlet.svg'
    WHEN '다락방의 갈매기' THEN '/posters/attic-seagull.svg'
END
WHERE poster_url IS NULL;

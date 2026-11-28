-- 시드 공연의 포스터 주소(Issue #83, 결정 0273). local·e2e 프로필에서만 적용한다. 공연 시드(V1002) 뒤에 실행된다.
-- V1002는 main에 병합된 시드라 고치지 않는다. 빈 DB에서는 V1002가 V8(poster_url 추가와 채우기)보다 뒤에 돌므로 여기서 채운다.
-- 경로는 공연 주기 생성(PerformanceSchedule)이 쓰는 작품별 경로와 같다.
UPDATE performances
SET poster_url = CASE title
    WHEN '작은 방의 햄릿' THEN '/posters/small-room-hamlet.svg'
    WHEN '다락방의 갈매기' THEN '/posters/attic-seagull.svg'
END
WHERE poster_url IS NULL AND title IN ('작은 방의 햄릿', '다락방의 갈매기');

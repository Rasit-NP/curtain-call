-- 운영(prod) 공연장과 좌석 배치(Issue #71, 결정 0211·0213). prod 프로필의 Flyway 위치(db/demo)에서만 적용한다.
-- 값은 샘플 데이터이고 local·e2e 시드(db/seed/V1001__seed_venues.sql, V1006__seed_more_venues.sql)와 같은 네 공연장이다. 코드와 테스트는 이 값에 기대지 않는다.
-- 뒤의 두 곳(낙산 옥상극장, 이화 지하극장)은 #96이 더했다(결정 0333). 이 파일이 바뀌었으므로 다음 배포에서 다시 돌아 배포 서버에는 없는 두 곳만 들어간다.
-- 공연 주기 생성은 공연장 id 순서대로 작품을 돌려 쓰므로, 새 공연장은 뒤에 넣어 이미 있는 공연장의 작품이 바뀌지 않게 한다.
-- 공연과 공연 좌석은 넣지 않는다. 운영의 공연은 서버가 주기적으로 만든다(#73).
-- grid_row·grid_column은 배치 격자의 줄·칸(1부터)이고, 좌석이 없는 칸이 통로나 빈자리다. 격자 1번째 줄이 무대 쪽이다.
--
-- 반복 마이그레이션(R__)이다. 배포 서버의 DB는 초기화하지 않으므로(결정 0211), 이 파일이 바뀌면 Flyway가 다음 배포에서 다시 실행한다.
-- 그래서 없는 공연장·좌석만 넣고 있는 행은 바꾸거나 지우지 않는다(ON CONFLICT DO NOTHING).
-- 있는 공연장의 배치를 바꾸거나 좌석을 빼려면 새 버전 마이그레이션으로 한다. 이미 만든 공연의 좌석은 배치를 복사해 두었으므로 바뀌지 않는다(결정 0048).

INSERT INTO venues (name) VALUES
    ('대학로 커튼홀'),
    ('혜화 다락극장'),
    ('낙산 옥상극장'),
    ('이화 지하극장')
ON CONFLICT (name) DO NOTHING;

-- 대학로 커튼홀: A~E 5줄, 줄마다 8석(40석). 4번과 5번 좌석 사이(격자 5번째 칸)가 세로 통로다.
--   칸:  1  2  3  4  5  6  7  8  9
--   A    1  2  3  4  .  5  6  7  8
--   ...  (B~E 같음)
INSERT INTO venue_seats (venue_id, seat_row, seat_number, grid_row, grid_column)
SELECT v.id, r.seat_row, n.seat_number, r.grid_row,
       CASE WHEN n.seat_number <= 4 THEN n.seat_number ELSE n.seat_number + 1 END
FROM venues v
CROSS JOIN (VALUES ('A', 1), ('B', 2), ('C', 3), ('D', 4), ('E', 5)) AS r (seat_row, grid_row)
CROSS JOIN generate_series(1, 8) AS n (seat_number)
WHERE v.name = '대학로 커튼홀'
ORDER BY r.grid_row, n.seat_number
ON CONFLICT DO NOTHING;

-- 혜화 다락극장: 4줄 30석. A줄은 6석이라 양 끝(격자 1·8번째 칸)이 빈자리이고, B줄과 C줄 사이(격자 3번째 줄)가 가로 통로다.
--   칸:  1  2  3  4  5  6  7  8
--   A    .  1  2  3  4  5  6  .
--   B    1  2  3  4  5  6  7  8
--   (통로)
--   C    1  2  3  4  5  6  7  8
--   D    1  2  3  4  5  6  7  8
INSERT INTO venue_seats (venue_id, seat_row, seat_number, grid_row, grid_column)
SELECT v.id, 'A', n.seat_number, 1, n.seat_number + 1
FROM venues v
CROSS JOIN generate_series(1, 6) AS n (seat_number)
WHERE v.name = '혜화 다락극장'
ORDER BY n.seat_number
ON CONFLICT DO NOTHING;

INSERT INTO venue_seats (venue_id, seat_row, seat_number, grid_row, grid_column)
SELECT v.id, r.seat_row, n.seat_number, r.grid_row, n.seat_number
FROM venues v
CROSS JOIN (VALUES ('B', 2), ('C', 4), ('D', 5)) AS r (seat_row, grid_row)
CROSS JOIN generate_series(1, 8) AS n (seat_number)
WHERE v.name = '혜화 다락극장'
ORDER BY r.grid_row, n.seat_number
ON CONFLICT DO NOTHING;

-- 낙산 옥상극장: 5줄 31석. A~D줄은 6석이고 3번과 4번 좌석 사이(격자 4번째 칸)가 세로 통로다. 맨 뒤 E줄은 통로 없이 7석이 이어진 긴 의자다.
--   칸:  1  2  3  4  5  6  7
--   A    1  2  3  .  4  5  6
--   ...  (B~D 같음)
--   E    1  2  3  4  5  6  7
INSERT INTO venue_seats (venue_id, seat_row, seat_number, grid_row, grid_column)
SELECT v.id, r.seat_row, n.seat_number, r.grid_row,
       CASE WHEN n.seat_number <= 3 THEN n.seat_number ELSE n.seat_number + 1 END
FROM venues v
CROSS JOIN (VALUES ('A', 1), ('B', 2), ('C', 3), ('D', 4)) AS r (seat_row, grid_row)
CROSS JOIN generate_series(1, 6) AS n (seat_number)
WHERE v.name = '낙산 옥상극장'
ORDER BY r.grid_row, n.seat_number
ON CONFLICT DO NOTHING;

INSERT INTO venue_seats (venue_id, seat_row, seat_number, grid_row, grid_column)
SELECT v.id, 'E', n.seat_number, 5, n.seat_number
FROM venues v
CROSS JOIN generate_series(1, 7) AS n (seat_number)
WHERE v.name = '낙산 옥상극장'
ORDER BY n.seat_number
ON CONFLICT DO NOTHING;

-- 이화 지하극장: 6줄 42석. 무대 쪽이 좁다: A줄은 4석(격자 3~6번째 칸), B줄은 6석(2~7번째 칸)이라 양 끝이 빈자리이고, C~F줄은 8석이다.
--   칸:  1  2  3  4  5  6  7  8
--   A    .  .  1  2  3  4  .  .
--   B    .  1  2  3  4  5  6  .
--   C    1  2  3  4  5  6  7  8
--   ...  (D~F 같음)
INSERT INTO venue_seats (venue_id, seat_row, seat_number, grid_row, grid_column)
SELECT v.id, r.seat_row, n.seat_number, r.grid_row, n.seat_number + r.first_column - 1
FROM venues v
CROSS JOIN (VALUES ('A', 1, 4, 3), ('B', 2, 6, 2), ('C', 3, 8, 1), ('D', 4, 8, 1), ('E', 5, 8, 1), ('F', 6, 8, 1))
    AS r (seat_row, grid_row, seat_count, first_column)
CROSS JOIN LATERAL generate_series(1, r.seat_count) AS n (seat_number)
WHERE v.name = '이화 지하극장'
ORDER BY r.grid_row, n.seat_number
ON CONFLICT DO NOTHING;

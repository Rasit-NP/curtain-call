-- 공연장 두 곳과 좌석 배치를 더한다(Issue #96, 결정 0333). local·e2e 프로필에서만 적용한다(test·prod는 db/seed를 읽지 않는다).
-- V1001(공연장 시드)은 main에 병합된 시드라 고치지 않고 여기서 더한다. 운영(prod)에는 R__demo_venues.sql이 같은 두 곳을 더한다.
-- 공연 주기 생성은 공연장 id 순서대로 작품을 돌려 쓴다. 공연장이 작품 수(4)만큼 있어 공연장마다 다른 작품을 한다.
-- 값은 샘플 데이터다. 코드와 테스트는 이 값에 기대지 않는다. grid_row·grid_column은 배치 격자의 줄·칸(1부터)이고, 격자 1번째 줄이 무대 쪽이다.

INSERT INTO venues (name) VALUES
    ('낙산 옥상극장'),
    ('이화 지하극장');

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
ORDER BY r.grid_row, n.seat_number;

INSERT INTO venue_seats (venue_id, seat_row, seat_number, grid_row, grid_column)
SELECT v.id, 'E', n.seat_number, 5, n.seat_number
FROM venues v
CROSS JOIN generate_series(1, 7) AS n (seat_number)
WHERE v.name = '낙산 옥상극장'
ORDER BY n.seat_number;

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
ORDER BY r.grid_row, n.seat_number;

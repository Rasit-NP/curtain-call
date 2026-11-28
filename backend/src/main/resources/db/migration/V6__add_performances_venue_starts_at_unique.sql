-- 같은 공연장에 같은 시작 시각의 공연은 하나뿐이다(Issue #73, 결정 0234).
-- 공연 주기 생성은 이 제약으로 이미 있는 공연을 건너뛴다(INSERT ... ON CONFLICT (venue_id, starts_at) DO NOTHING).
-- 다시 돌거나, 시작할 때와 매일 실행이 겹치거나, 서버가 여러 대여도 같은 회차가 두 번 생기지 않는다.
ALTER TABLE performances
    ADD CONSTRAINT uk_performances_venue_starts_at UNIQUE (venue_id, starts_at);

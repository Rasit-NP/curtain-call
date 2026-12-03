-- 작품의 입장 인원(R12, Issue #155, spec 2.1·2.5·2.6, 결정 0613).
--
-- 한 공연(회차)에 동시에 입장해 좌석을 선점할 수 있는 사람 수다. 같은 작품의 회차는 모두 같은 값이고 API 응답에는 나오지 않는다.
-- 처음 값은 기본 50, 인기 공연 '다락방의 갈매기'만 2다. 숫자는 측정 뒤 새 마이그레이션으로 바꾼다(결정 0613).
-- 배포 서버의 DB는 초기화하지 않으므로(결정 0211) 이미 있는 작품도 여기서 값을 정한다. 공연 주기 생성은 작품을 새로 만들 때 같은 값을 넣는다.
-- local·e2e의 빈 DB에서는 이 마이그레이션이 작품 시드(V1005)보다 먼저 돌아 아래 UPDATE가 바꿀 행이 없다. 그 작품은 시드 V1007이 같은 값으로 바꾼다.
ALTER TABLE works ADD COLUMN admission_capacity INTEGER NOT NULL DEFAULT 50;
ALTER TABLE works ADD CONSTRAINT ck_works_admission_capacity_positive CHECK (admission_capacity >= 1);

UPDATE works SET admission_capacity = 2 WHERE title = '다락방의 갈매기';

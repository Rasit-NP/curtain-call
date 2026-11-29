import { apiRequest } from './client';
import type { WorkSummary } from './types';

/**
 * 작품별 공연 목록(GET /api/works). 공연 목록 화면(spec 7.7)이 부른다.
 * 작품은 첫 회차의 startsAt 오름차순, 회차는 시작하지 않은 것만 startsAt 오름차순이다(R7). 받은 순서 그대로 돌려준다.
 * 공개 API이므로 저장된 토큰을 붙이지 않는다(auth: false, spec 3장, R6). 만료 토큰을 붙이면 공개 API도 401이 난다.
 */
export function getWorks(): Promise<WorkSummary[]> {
  return apiRequest<WorkSummary[]>('/api/works', { auth: false });
}

import type { ReactNode } from 'react';
import { DemoBanner } from './DemoBanner';
import { StagingBanner } from './StagingBanner';

/**
 * 라우터를 감싸는 맨 바깥 틀. 시연 안내 배너를 라우터 밖 맨 위(공통 헤더 위)에 둬, 라우터의 오류 화면(없는 경로 등)에도 보이게 한다(spec 7.5).
 * 스테이징 서버에서는 그 위에 스테이징 안내 배너가 하나 더 있다(Issue #143).
 * 실제 앱(App)과 테스트(renderApp)가 함께 써서, 화면 테스트도 실제와 같은 틀에서 그린다.
 */
export function AppShell({ children }: { children: ReactNode }) {
  return (
    <>
      <StagingBanner />
      <DemoBanner />
      {children}
    </>
  );
}

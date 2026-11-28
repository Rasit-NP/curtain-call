import { Outlet } from 'react-router';
import { AuthRequiredRedirect } from '../auth/AuthRequiredRedirect';
import { Header } from './Header';
import styles from './RootLayout.module.css';

/**
 * 모든 화면의 공통 레이아웃. 공통 헤더(로그인 화면 포함)와 401 AUTH_REQUIRED 공통 처리(AuthRequiredRedirect)를 여기에 한 번 둔다.
 * 본문(main)은 헤더와 같은 전체 폭 안에 좌우 여백을 두고, 화면마다의 폭은 각 화면이 정한다(결정 0285).
 */
export function RootLayout() {
  return (
    <>
      <Header />
      <main className={styles.main}>
        <AuthRequiredRedirect />
        <Outlet />
      </main>
    </>
  );
}

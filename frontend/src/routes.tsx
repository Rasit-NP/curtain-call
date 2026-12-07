import type { RouteObject } from 'react-router';
import { RequireAuth } from './auth/RequireAuth';
import { LOGIN_PATH, REQUIRES_LOGIN, SIGNUP_PATH } from './auth/loginRedirect';
import { RootLayout } from './components/RootLayout';
import { LoginPage } from './pages/login/LoginPage';
import { PerformanceListPage } from './pages/performances/PerformanceListPage';
import { PaymentRoute } from './pages/payment/PaymentPage';
import { MyReservationsPage } from './pages/reservations/MyReservationsPage';
import { ReservationDetailRoute } from './pages/reservations/ReservationDetailPage';
import { SeatSelectRoute } from './pages/seat/SeatSelectPage';
import { SignupPage } from './pages/signup/SignupPage';
import { CheckInPage } from './pages/staff/CheckInPage';
import { StaffPerformancesPage } from './pages/staff/StaffPerformancesPage';
import { WorkRoute } from './pages/works/WorkPage';
import {
  HOLD_PATH,
  PERFORMANCE_PATH,
  RESERVATION_PATH,
  RESERVATIONS_PATH,
  STAFF_PATH,
  STAFF_PERFORMANCE_PATH,
  WORK_PATH,
} from './paths';

/** 로그인이 필요 없는 화면(spec 7.1) */
const publicRoutes: RouteObject[] = [
  { index: true, element: <PerformanceListPage /> },
  { path: WORK_PATH.slice(1), element: <WorkRoute /> },
  { path: LOGIN_PATH.slice(1), element: <LoginPage /> },
  { path: SIGNUP_PATH.slice(1), element: <SignupPage /> },
];

/** 로그인이 필요한 화면(좌석 선택, 결제·예매 확인, 내 예매, 예매 상세, 직원 화면). 화면 Issue에서 여기에 더한다(spec 7.1, R6). */
const protectedRoutes: RouteObject[] = [
  { path: PERFORMANCE_PATH.slice(1), element: <SeatSelectRoute /> },
  { path: HOLD_PATH.slice(1), element: <PaymentRoute /> },
  { path: RESERVATIONS_PATH.slice(1), element: <MyReservationsPage /> },
  { path: RESERVATION_PATH.slice(1), element: <ReservationDetailRoute /> },
  { path: STAFF_PATH.slice(1), element: <StaffPerformancesPage /> },
  { path: STAFF_PERFORMANCE_PATH.slice(1), element: <CheckInPage /> },
];

export interface CreateRoutesOptions {
  /** 테스트에서 가드 아래에 더할 화면. 실제 화면이 생기기 전에 가드를 검증하려고 둔다. */
  protectedChildren?: RouteObject[];
}

export function createRoutes({ protectedChildren = [] }: CreateRoutesOptions = {}): RouteObject[] {
  return [
    {
      path: '/',
      element: <RootLayout />,
      children: [
        ...publicRoutes,
        // handle의 requiresLogin: 401 AUTH_REQUIRED 공통 처리가 지금 화면이 로그인이 필요한 화면인지 본다(AuthRequiredRedirect, 결정 0634).
        { element: <RequireAuth />, handle: REQUIRES_LOGIN, children: [...protectedRoutes, ...protectedChildren] },
      ],
    },
  ];
}

export const routes: RouteObject[] = createRoutes();

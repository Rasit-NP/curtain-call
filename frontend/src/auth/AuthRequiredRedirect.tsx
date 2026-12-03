import { useEffect, useLayoutEffect, useRef } from 'react';
import { useLocation, useMatches, useNavigate } from 'react-router';
import { onAuthRequired } from './authRequired';
import { LOGIN_PATH, loginRedirectState, requiresLogin } from './loginRedirect';

/**
 * 401 AUTH_REQUIRED 공통 처리의 화면 이동 부분(spec 3.3, R6). 라우터 최상위 레이아웃에 한 번 둔다.
 * API 클라이언트가 토큰을 지우고 알리면, 지금 화면으로 돌아오도록 state를 담아 로그인 화면으로 보낸다.
 * 화면들은 AUTH_REQUIRED를 따로 처리하지 않는다.
 * 지금 화면이 로그인이 필요 없는 화면(공연 목록, 작품 화면, 로그인·회원가입 등)이면 옮기지 않는다. 그런 화면에서 받는 AUTH_REQUIRED는
 * 떠난 화면이 보낸 요청의 늦은 응답이라, 사용자가 고른 화면을 뺏지 않고 토큰만 지운 채 둔다(헤더가 '로그인'으로 바뀐다, 결정 0634).
 */
export function AuthRequiredRedirect() {
  const navigate = useNavigate();
  const location = useLocation();
  const matches = useMatches();
  const onProtectedScreen = matches.some((match) => requiresLogin(match.handle));
  // 알림은 렌더링 밖에서 오므로 마지막으로 그린 화면의 경로와 로그인 필요 여부를 ref로 읽는다.
  // 화면을 그리기 직전(layout effect)에 바꿔, 화면이 바뀐 바로 그 순간에 온 알림도 바뀐 화면으로 판단한다(그린 뒤의 effect는 늦게 돌 수 있다).
  const current = useRef({ location, onProtectedScreen });

  useLayoutEffect(() => {
    current.current = { location, onProtectedScreen };
  }, [location, onProtectedScreen]);

  useEffect(
    () =>
      onAuthRequired(() => {
        const { location: here, onProtectedScreen: protectedHere } = current.current;
        if (!protectedHere) return;
        // 요청 여러 개가 함께 AUTH_REQUIRED를 받으면 같은 state로 여러 번 부를 수 있다. replace라 기록이 쌓이지 않는다.
        void navigate(LOGIN_PATH, { replace: true, state: loginRedirectState(here, 'AUTH_REQUIRED') });
      }),
    [navigate],
  );

  return null;
}

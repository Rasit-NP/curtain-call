import { Link, matchPath, NavLink, useLocation, useNavigate } from 'react-router';
import { authScreenState, LOGIN_PATH, loginRedirectState, SIGNUP_PATH } from '../auth/loginRedirect';
import { clearAccessToken } from '../auth/tokenStorage';
import { useAccessToken, useNickname, useStaff } from '../auth/useAccessToken';
import { confirmLeave } from '../navigation/leaveGuard';
import { HOME_PATH, RESERVATIONS_PATH, STAFF_PATH } from '../paths';
import styles from './Header.module.css';

/**
 * 모든 화면 위의 공통 헤더(spec 7.8). '커튼콜'(공연 목록), '내 예매', 로그인 전에는 '로그인'·'회원가입',
 * 로그인 뒤에는 저장된 닉네임("OO님")과 '로그아웃'. 토큰이 바뀌면(로그인, 가입, 로그아웃, 401 AUTH_REQUIRED) 바로 다시 그린다.
 * 직원(저장한 staff가 true)이면 '내 예매' 대신 '입장 처리'(/staff)를 둔다(spec 7.8).
 */
export function Header() {
  const token = useAccessToken();
  const nickname = useNickname();
  const staff = useStaff();
  const location = useLocation();
  const navigate = useNavigate();

  // '로그인'·'회원가입'으로 로그인하거나 가입하면 보던 화면으로 돌아온다(결정 0061, spec 7.10). 로그인·회원가입 화면에서는
  // 그 화면이 받은 돌아갈 곳을 넘겨, 눌러도 잃지 않게 한다. 지금 화면의 링크는 state를 그대로(안내 포함) 넘긴다.
  // 어느 화면인지는 라우터와 같은 규칙으로 판단한다(결정 0043).
  const onLoginPage = matchPath(LOGIN_PATH, location.pathname) !== null;
  const onSignupPage = matchPath(SIGNUP_PATH, location.pathname) !== null;
  const loginState: unknown = onLoginPage
    ? location.state
    : onSignupPage
      ? authScreenState(location.state)
      : loginRedirectState(location);
  const signupState: unknown = onSignupPage
    ? location.state
    : onLoginPage
      ? authScreenState(location.state)
      : loginRedirectState(location);

  // 로그아웃: 서버 API 없이 토큰을 지우고 공연 목록으로 간다. 안내 문구는 보여 주지 않는다(결정 0060, 0061).
  // 결제 화면이면 토큰을 지우기 전에 선점을 해제하고, 결제 요청 중이면 로그아웃하지 않는다(spec 7.3·7.8, 결정 0131).
  async function logout() {
    if (!(await confirmLeave())) return;
    clearAccessToken();
    void navigate(HOME_PATH);
  }

  // 휴대폰 폭(360px)에서도 메뉴를 접지 않고 한 줄에 둔다(결정 0281).
  return (
    <header className={styles.header}>
      <nav className={styles.nav} aria-label="주 메뉴">
        <Link className={styles.brand} to={HOME_PATH}>
          <BrandMark />
          커튼콜
        </Link>
        {staff ? (
          <NavLink className={styles.link} to={STAFF_PATH}>
            입장 처리
          </NavLink>
        ) : (
          <NavLink className={styles.link} to={RESERVATIONS_PATH}>
            내 예매
          </NavLink>
        )}
        {token === null ? (
          <>
            <NavLink className={styles.link} to={LOGIN_PATH} state={loginState}>
              로그인
            </NavLink>
            <NavLink className={styles.link} to={SIGNUP_PATH} state={signupState}>
              회원가입
            </NavLink>
          </>
        ) : (
          <>
            {nickname !== null && <UserName nickname={nickname} />}
            <button type="button" className={styles.link} onClick={() => void logout()}>
              로그아웃
            </button>
          </>
        )}
      </nav>
    </header>
  );
}

/**
 * 로그인한 사람의 "OO님"(spec 7.8). 헤더가 한 줄에 들어가지 않는 좁은 화면에서는 닉네임만 '…'으로 줄이고 '님'은 남긴다(결정 0291).
 * - 보이는 글자는 닉네임과 '님'을 따로 감싸 줄이므로, 화면 읽기 프로그램에는 숨기고 전체("OO님")를 한 덩어리로 따로 둔다.
 * - 전체 닉네임은 마우스를 올리면(title) 보인다. 넓은 화면은 남는 폭이 넉넉해 줄지 않는다.
 */
function UserName({ nickname }: { nickname: string }) {
  const label = `${nickname}님`;
  return (
    <>
      <span className={styles.user} title={label} aria-hidden="true">
        <span className={styles.nickname}>{nickname}</span>
        <span className={styles.honorific}>님</span>
      </span>
      <span className={styles.srOnly}>{label}</span>
    </>
  );
}

/** '커튼콜' 앞의 표식(양쪽으로 걷힌 막). 꾸밈 그림이라 화면 읽기 프로그램에는 숨긴다. 링크 이름은 '커튼콜' 그대로다. */
function BrandMark() {
  return (
    <svg className={styles.mark} viewBox="0 0 24 24" aria-hidden="true" focusable="false">
      <rect width="24" height="24" rx="6" className={styles.markBack} />
      <rect x="4" y="4.5" width="16" height="2.5" rx="1.25" className={styles.markCurtain} />
      <path d="M4.5 7.5h5.5c-.3 3.8-1.5 7.8-3.6 12H4.5z" className={styles.markCurtain} />
      <path d="M19.5 7.5h-5.5c.3 3.8 1.5 7.8 3.6 12h1.9z" className={styles.markCurtain} />
    </svg>
  );
}

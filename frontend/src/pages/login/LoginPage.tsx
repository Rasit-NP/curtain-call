import { useEffect, useId, useRef, useState, type FormEvent } from 'react';
import { Link, useLocation, useNavigate } from 'react-router';
import { login } from '../../api/auth';
import { errorMessage } from '../../api/errorMessages';
import { ApiError, type ApiErrorCode } from '../../api/errors';
import { authScreenState, noticeOf, returnPathOf, returnStateOf, SIGNUP_PATH } from '../../auth/loginRedirect';
import { saveAccessToken } from '../../auth/tokenStorage';
import { STAFF_PATH } from '../../paths';
import { Button } from '../../components/Button';
import { TextField } from '../../components/TextField';
import styles from './LoginPage.module.css';

/**
 * 로그인 화면(/login, spec 6.1·7.1).
 * - 성공: 토큰과 닉네임, 직원인지를 저장하고 가드나 AUTH_REQUIRED 처리가 넘긴 원래 화면으로, 없으면 공연 목록(/)으로 간다.
 *   직원(staff가 true)이면 돌아갈 화면이 있어도 직원 화면(/staff)으로 간다(spec 7.1, 결정 0700의 4번).
 * - 아래의 '회원가입' 링크는 돌아갈 화면을 넘겨, 가입해도 원래 화면으로 돌아간다(spec 7.10).
 * - 실패: code별 안내 문구만 보여 주고 머문다. INVALID_CREDENTIALS도 토큰을 지우거나 화면을 옮기지 않는다(spec 3.3, R6).
 */
export function LoginPage() {
  const location = useLocation();
  const navigate = useNavigate();
  const titleId = useId();
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [submitting, setSubmitting] = useState(false);
  // 처음에는 AUTH_REQUIRED 처리가 넘긴 안내('로그인이 필요합니다.')를 보여 주고, 로그인을 시도하면 지운다.
  const [code, setCode] = useState<ApiErrorCode | null>(() => noticeOf(location.state) ?? null);
  // 버튼이 막히기 전(다시 그리기 전)에 들어온 두 번째 제출을 막는다.
  const inFlight = useRef(false);
  const mounted = useRef(false);

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (inFlight.current) return;
    inFlight.current = true;
    setSubmitting(true);
    setCode(null);
    try {
      const { accessToken, nickname, staff } = await login({ username, password });
      // 요청 중에 이 화면을 떠났어도 로그인은 한다(헤더가 '로그아웃'으로 바뀐다). 떠난 곳에서 끌고 오지는 않는다(spec 7.1, 결정 0132).
      saveAccessToken(accessToken, nickname, staff === true);
      if (!mounted.current) return;
      if (staff === true) await navigate(STAFF_PATH, { replace: true });
      else await navigate(returnPathOf(location.state), { replace: true, state: returnStateOf(location.state) });
    } catch (error) {
      if (!(error instanceof ApiError)) throw error;
      setCode(error.code);
    } finally {
      inFlight.current = false;
      setSubmitting(false);
    }
  }

  return (
    <section className={styles.page} aria-labelledby={titleId}>
      <h1 id={titleId}>로그인</h1>
      <form className={styles.form} onSubmit={(event) => void handleSubmit(event)}>
        <TextField
          label="아이디"
          type="text"
          name="username"
          autoComplete="username"
          value={username}
          onChange={(event) => setUsername(event.target.value)}
        />
        <TextField
          label="비밀번호"
          type="password"
          name="password"
          autoComplete="current-password"
          value={password}
          onChange={(event) => setPassword(event.target.value)}
        />
        {code !== null && (
          <p role="alert" className={styles.alert}>
            {errorMessage(code)}
          </p>
        )}
        <Button type="submit" variant="primary" size="lg" block className={styles.submit} disabled={submitting}>
          로그인
        </Button>
      </form>
      <p className={styles.switch}>
        아직 회원이 아니신가요?{' '}
        <Link to={SIGNUP_PATH} state={authScreenState(location.state)}>
          회원가입
        </Link>
      </p>
    </section>
  );
}

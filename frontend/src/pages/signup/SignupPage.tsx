import { useEffect, useId, useRef, useState, type FormEvent, type InputHTMLAttributes } from 'react';
import { Link, Navigate, useLocation, useNavigate } from 'react-router';
import { signup } from '../../api/auth';
import { errorMessage } from '../../api/errorMessages';
import { ApiError, type ApiErrorCode } from '../../api/errors';
import { authScreenState, LOGIN_PATH, returnPathOf } from '../../auth/loginRedirect';
import { getAccessToken, saveAccessToken } from '../../auth/tokenStorage';
import { Button } from '../../components/Button';
import { TextField } from '../../components/TextField';
import { HOME_PATH } from '../../paths';
import {
  checkAllFields,
  checkField,
  FIELD_HINTS,
  FIELD_LABELS,
  SIGNUP_FIELDS,
  type SignupErrors,
  type SignupField,
  type SignupValues,
} from './signupRules';
import styles from './SignupPage.module.css';

/**
 * 칸 아래의 문구. 화면 검사 문구(client)와 서버의 중복 오류(server, R8)는 사라지는 때가 다르다.
 * 서버 문구는 그 칸을 고칠 때만 사라지고, 칸을 떠나거나 다른 칸을 고쳐도 남는다(결정 0292).
 */
interface FieldMessage {
  text: string;
  source: 'client' | 'server';
}

type FieldMessages = Record<SignupField, FieldMessage | null>;

const EMPTY_VALUES: SignupValues = { username: '', password: '', passwordConfirm: '', nickname: '' };

/** 처음에는 아무 칸도 검사하지 않아 문구가 없다. */
const NO_MESSAGES: FieldMessages = { username: null, password: null, passwordConfirm: null, nickname: null };

/** 서버의 중복 오류(R8)를 보여 줄 칸. 그 밖의 오류는 가입하기 버튼 위 한 곳(role="alert")에 보여 준다. */
const TAKEN_FIELDS: Partial<Record<ApiErrorCode, SignupField>> = {
  USERNAME_TAKEN: 'username',
  NICKNAME_TAKEN: 'nickname',
};

/** 칸마다의 입력 속성. 아이디는 휴대폰 자판이 첫 글자를 대문자로 바꾸지 않게 한다(대문자는 거절되므로). */
const INPUT_PROPS: Record<SignupField, InputHTMLAttributes<HTMLInputElement>> = {
  username: { type: 'text', name: 'username', autoComplete: 'username', autoCapitalize: 'none', autoCorrect: 'off', spellCheck: false },
  password: { type: 'password', name: 'password', autoComplete: 'new-password' },
  passwordConfirm: { type: 'password', name: 'passwordConfirm', autoComplete: 'new-password' },
  nickname: { type: 'text', name: 'nickname', autoComplete: 'nickname' },
};

function clientMessage(field: SignupField, values: SignupValues): FieldMessage | null {
  const text = checkField(field, values);
  return text === null ? null : { text, source: 'client' };
}

function clientMessages(errors: SignupErrors): FieldMessages {
  const toMessage = (text: string | null): FieldMessage | null => (text === null ? null : { text, source: 'client' });
  return {
    username: toMessage(errors.username),
    password: toMessage(errors.password),
    passwordConfirm: toMessage(errors.passwordConfirm),
    nickname: toMessage(errors.nickname),
  };
}

/**
 * 칸을 고친 뒤의 문구. 문구가 떠 있는 칸만 바로 다시 검사한다(Issue #87 '이미 정한 정책' 2번). 문구가 없는 칸은 떠날 때까지 검사하지 않는다.
 * 고친 칸이 아니어도 화면 검사 문구가 떠 있으면 다시 본다. 비밀번호(아이디와 같음)·비밀번호 확인(불일치)은 다른 칸에 따라 맞고 틀리기 때문이다.
 * 서버 문구는 그 칸을 고칠 때만 다시 본다.
 */
function recheckShown(messages: FieldMessages, values: SignupValues, edited: SignupField): FieldMessages {
  const next = { ...messages };
  for (const field of SIGNUP_FIELDS) {
    const shown = messages[field];
    if (shown === null || (shown.source === 'server' && field !== edited)) continue;
    next[field] = clientMessage(field, values);
  }
  return next;
}

/**
 * 회원가입 화면(/signup, spec 6.11·7.10).
 * - 칸을 떠날 때 그 칸을 검사하고, '가입하기'는 모든 칸을 검사해 첫 번째로 틀린 칸으로 커서를 옮긴다. 모두 맞을 때만 요청한다.
 * - 성공: 토큰과 닉네임을 저장하고(곧바로 로그인) 돌아갈 화면으로, 없으면 공연 목록(/)으로 간다.
 * - 409 USERNAME_TAKEN·NICKNAME_TAKEN(R8)은 그 칸 아래에, 그 밖의 오류는 가입하기 버튼 위 한 곳에 보여 준다.
 * - 로그인한 상태로 들어오면 공연 목록으로 보낸다.
 */
export function SignupPage() {
  const location = useLocation();
  const navigate = useNavigate();
  const titleId = useId();
  // 들어올 때만 본다. 가입에 성공해 토큰을 저장한 뒤에는 공연 목록이 아니라 돌아갈 화면으로 가야 한다.
  const [loggedInOnArrival] = useState(() => getAccessToken() !== null);
  const [values, setValues] = useState<SignupValues>(EMPTY_VALUES);
  const [messages, setMessages] = useState<FieldMessages>(NO_MESSAGES);
  const [submitting, setSubmitting] = useState(false);
  const [code, setCode] = useState<ApiErrorCode | null>(null);
  const inputs = useRef<Partial<Record<SignupField, HTMLInputElement | null>>>({});
  // 버튼이 막히기 전(다시 그리기 전)에 들어온 두 번째 제출을 막는다(로그인 화면과 같다).
  const inFlight = useRef(false);
  const mounted = useRef(false);

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  if (loggedInOnArrival) return <Navigate to={HOME_PATH} replace />;

  function handleChange(field: SignupField, value: string) {
    const next = { ...values, [field]: value };
    setValues(next);
    setMessages((current) => recheckShown(current, next, field));
  }

  function handleBlur(field: SignupField) {
    setMessages((current) =>
      current[field]?.source === 'server' ? current : { ...current, [field]: clientMessage(field, values) },
    );
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (inFlight.current) return;
    const errors = checkAllFields(values);
    setMessages(clientMessages(errors));
    setCode(null);
    const firstInvalid = SIGNUP_FIELDS.find((field) => errors[field] !== null);
    if (firstInvalid !== undefined) {
      inputs.current[firstInvalid]?.focus();
      return;
    }

    inFlight.current = true;
    setSubmitting(true);
    try {
      const { accessToken, nickname } = await signup({
        username: values.username,
        password: values.password,
        nickname: values.nickname,
      });
      // 요청 중에 이 화면을 떠났어도 가입·로그인은 된다(헤더가 바뀐다). 떠난 곳에서 끌고 오지는 않는다(결정 0132와 같다).
      saveAccessToken(accessToken, nickname);
      if (mounted.current) await navigate(returnPathOf(location.state), { replace: true });
    } catch (error) {
      if (!(error instanceof ApiError)) throw error;
      const takenField = TAKEN_FIELDS[error.code];
      if (takenField === undefined) {
        setCode(error.code);
      } else {
        const text = errorMessage(error.code);
        setMessages((current) => ({ ...current, [takenField]: { text, source: 'server' } }));
        inputs.current[takenField]?.focus();
      }
    } finally {
      inFlight.current = false;
      setSubmitting(false);
    }
  }

  return (
    <section className={styles.page} aria-labelledby={titleId}>
      <h1 id={titleId}>회원가입</h1>
      <form className={styles.form} onSubmit={(event) => void handleSubmit(event)}>
        {SIGNUP_FIELDS.map((field) => {
          const hint = FIELD_HINTS[field];
          const message = messages[field]?.text;
          return (
            <TextField
              key={field}
              {...INPUT_PROPS[field]}
              ref={(element) => {
                inputs.current[field] = element;
              }}
              label={FIELD_LABELS[field]}
              value={values[field]}
              onChange={(event) => handleChange(field, event.target.value)}
              onBlur={() => handleBlur(field)}
              // 규칙에 맞지 않을 뿐이면 안내 글자를 오류로(빨간색) 바꾸고, 따로 문구가 있으면 안내 글자 아래에 더한다.
              hint={message !== undefined && message === hint ? undefined : hint}
              error={message}
            />
          );
        })}
        {code !== null && (
          <p role="alert" className={styles.alert}>
            {errorMessage(code)}
          </p>
        )}
        <Button type="submit" variant="primary" size="lg" block className={styles.submit} disabled={submitting}>
          가입하기
        </Button>
      </form>
      <p className={styles.switch}>
        이미 계정이 있으신가요?{' '}
        <Link to={LOGIN_PATH} state={authScreenState(location.state)}>
          로그인
        </Link>
      </p>
    </section>
  );
}

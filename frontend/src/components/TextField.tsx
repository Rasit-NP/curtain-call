import { useId, type InputHTMLAttributes, type Ref } from 'react';
import styles from './TextField.module.css';

export interface TextFieldProps extends Omit<InputHTMLAttributes<HTMLInputElement>, 'id'> {
  /** 입력의 라벨. 접근성 이름이 된다. */
  label: string;
  /** 입력 아래의 도움말. 입력의 설명(aria-describedby)으로 연결한다. */
  hint?: string;
  /** 입력 아래의 오류 문구. 있으면 aria-invalid="true"이고 설명으로 연결한다. */
  error?: string;
  /** 입력 요소. 화면이 틀린 칸으로 커서를 옮길 때 쓴다. */
  ref?: Ref<HTMLInputElement>;
}

/**
 * 라벨 붙은 한 줄 입력(결정 0284). `<label>`과 `<input>`을 id로 이어, 라벨로 찾을 수 있다(frontend/CLAUDE.md '화면과 접근성').
 * 나머지 입력 속성(type, name, autoComplete, value, onChange 등)은 그대로 넘긴다.
 */
export function TextField({ label, hint, error, className, ...inputProps }: TextFieldProps) {
  const id = useId();
  const hintId = `${id}-hint`;
  const errorId = `${id}-error`;
  const describedBy = [hint ? hintId : null, error ? errorId : null].filter(Boolean).join(' ') || undefined;

  return (
    <div className={[styles.field, className].filter(Boolean).join(' ')}>
      <label className={styles.label} htmlFor={id}>
        {label}
      </label>
      <input
        {...inputProps}
        id={id}
        className={styles.input}
        aria-invalid={error ? true : undefined}
        aria-describedby={describedBy}
      />
      {hint && (
        <p id={hintId} className={styles.hint}>
          {hint}
        </p>
      )}
      {error && (
        <p id={errorId} className={styles.error}>
          {error}
        </p>
      )}
    </div>
  );
}

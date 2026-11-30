import type { ButtonHTMLAttributes, Ref } from 'react';
import styles from './Button.module.css';

export interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  /** primary: 화면의 주요 행동(강조색 채움), secondary: 그 밖의 행동(테두리) */
  variant?: 'primary' | 'secondary';
  /** md: 기본 높이 44px, lg: 화면 맨 아래의 큰 행동 버튼 52px */
  size?: 'md' | 'lg';
  /** 부모 폭을 채운다 */
  block?: boolean;
  /** 버튼 요소. 화면이 초점을 옮길 때 쓴다(예: 선물 창 2단계의 '이전'). */
  ref?: Ref<HTMLButtonElement>;
}

/**
 * 공통 버튼(결정 0284). `<button>`이라 역할과 글자(이름)로 찾을 수 있다. 나머지 속성은 그대로 넘긴다.
 * type을 주지 않으면 button이다. 폼 안에 두어도 실수로 제출하지 않고, 제출 버튼은 type="submit"을 적는다.
 */
export function Button({
  variant = 'secondary',
  size = 'md',
  block = false,
  type = 'button',
  className,
  ...rest
}: ButtonProps) {
  const classes = [styles.button, styles[variant], styles[size], block ? styles.block : null, className]
    .filter(Boolean)
    .join(' ');
  return <button type={type} className={classes} {...rest} />;
}

import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { createRef, useState } from 'react';
import { describe, expect, it } from 'vitest';
import { TextField } from './TextField';

function ControlledField() {
  const [value, setValue] = useState('');
  return (
    <>
      <TextField label="아이디" name="username" value={value} onChange={(event) => setValue(event.target.value)} />
      <p>입력값: {value}</p>
    </>
  );
}

describe('TextField(라벨 붙은 입력)', () => {
  it('라벨로 입력을 찾을 수 있고, 입력한 값이 onChange로 전달된다', async () => {
    render(<ControlledField />);

    await userEvent.type(screen.getByLabelText('아이디'), 'demo1');

    expect(screen.getByLabelText('아이디')).toHaveValue('demo1');
    expect(screen.getByText('입력값: demo1')).toBeInTheDocument();
  });

  it('type, name, autoComplete 같은 입력 속성을 그대로 넘긴다', () => {
    render(<TextField label="비밀번호" type="password" name="password" autoComplete="current-password" />);

    const input = screen.getByLabelText('비밀번호');
    expect(input).toHaveAttribute('type', 'password');
    expect(input).toHaveAttribute('name', 'password');
    expect(input).toHaveAttribute('autocomplete', 'current-password');
  });

  it('오류가 없으면 aria-invalid가 없고 설명도 없다', () => {
    render(<TextField label="아이디" />);

    const input = screen.getByRole('textbox', { name: '아이디' });
    expect(input).not.toHaveAttribute('aria-invalid');
    expect(input).not.toHaveAttribute('aria-describedby');
  });

  it('도움말(hint)은 입력의 설명으로 연결된다', () => {
    render(<TextField label="아이디" hint="영문 소문자와 숫자 4~20자" />);

    expect(screen.getByRole('textbox', { name: '아이디' })).toHaveAccessibleDescription('영문 소문자와 숫자 4~20자');
  });

  it('오류(error)가 있으면 aria-invalid가 true이고, 도움말과 오류가 함께 설명으로 연결된다', () => {
    render(<TextField label="아이디" hint="영문 소문자와 숫자 4~20자" error="이미 사용 중인 아이디입니다." />);

    const input = screen.getByRole('textbox', { name: '아이디' });
    expect(input).toHaveAttribute('aria-invalid', 'true');
    expect(input).toHaveAccessibleDescription('영문 소문자와 숫자 4~20자 이미 사용 중인 아이디입니다.');
  });

  it('같은 화면에 여러 개 있어도 라벨이 각자의 입력을 가리킨다', async () => {
    render(
      <>
        <TextField label="아이디" />
        <TextField label="비밀번호" type="password" />
      </>,
    );

    await userEvent.type(screen.getByLabelText('아이디'), 'a');
    await userEvent.type(screen.getByLabelText('비밀번호'), 'b');

    expect(screen.getByLabelText('아이디')).toHaveValue('a');
    expect(screen.getByLabelText('비밀번호')).toHaveValue('b');
  });

  it('ref는 입력 요소를 가리켜, 화면이 그 칸으로 커서를 옮길 수 있다', () => {
    const ref = createRef<HTMLInputElement>();
    render(<TextField label="아이디" ref={ref} />);

    ref.current?.focus();

    expect(screen.getByLabelText('아이디')).toHaveFocus();
  });
});

import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { Button } from './Button';

describe('Button(공통 버튼)', () => {
  it('글자가 이름인 버튼이고, 누르면 onClick을 부른다', async () => {
    const onClick = vi.fn();
    render(<Button onClick={onClick}>결제하기</Button>);

    await userEvent.click(screen.getByRole('button', { name: '결제하기' }));

    expect(onClick).toHaveBeenCalledTimes(1);
  });

  it('type을 주지 않으면 button이라, 폼 안에서 눌러도 폼을 제출하지 않는다', async () => {
    const onSubmit = vi.fn((event: Event) => event.preventDefault());
    render(
      <form onSubmit={(event) => onSubmit(event.nativeEvent)}>
        <Button>뒤로 가기</Button>
      </form>,
    );

    await userEvent.click(screen.getByRole('button', { name: '뒤로 가기' }));

    expect(screen.getByRole('button', { name: '뒤로 가기' })).toHaveAttribute('type', 'button');
    expect(onSubmit).not.toHaveBeenCalled();
  });

  it('type="submit"이면 폼을 제출한다', async () => {
    const onSubmit = vi.fn((event: Event) => event.preventDefault());
    render(
      <form onSubmit={(event) => onSubmit(event.nativeEvent)}>
        <Button type="submit" variant="primary">
          로그인
        </Button>
      </form>,
    );

    await userEvent.click(screen.getByRole('button', { name: '로그인' }));

    expect(onSubmit).toHaveBeenCalledTimes(1);
  });

  it('비활성이면 누를 수 없고 onClick을 부르지 않는다', async () => {
    const onClick = vi.fn();
    render(
      <Button variant="primary" size="lg" disabled onClick={onClick}>
        좌석 선택 완료
      </Button>,
    );

    const button = screen.getByRole('button', { name: '좌석 선택 완료' });
    await userEvent.click(button);

    expect(button).toBeDisabled();
    expect(onClick).not.toHaveBeenCalled();
  });

  it('나머지 버튼 속성(aria-label, aria-describedby 등)을 그대로 넘긴다', () => {
    render(
      <>
        <p id="help">도움말</p>
        <Button aria-label="닫기" aria-describedby="help" block>
          ×
        </Button>
      </>,
    );

    expect(screen.getByRole('button', { name: '닫기' })).toHaveAccessibleDescription('도움말');
  });
});

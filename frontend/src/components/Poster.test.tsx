import { fireEvent, render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { DEFAULT_POSTER_URL, Poster } from './Poster';

const poster = (name = '작은 방의 햄릿 포스터') => screen.getByRole('img', { name });

describe('Poster(공연 포스터)', () => {
  it('posterUrl이 있으면 그 이미지를 alt를 이름으로 보여 준다', () => {
    render(<Poster src="/posters/small-room-hamlet.svg" alt="작은 방의 햄릿 포스터" />);

    expect(poster()).toHaveAttribute('src', '/posters/small-room-hamlet.svg');
  });

  it('posterUrl이 null이면 기본 이미지를 보여 준다', () => {
    render(<Poster src={null} alt="작은 방의 햄릿 포스터" />);

    expect(poster()).toHaveAttribute('src', DEFAULT_POSTER_URL);
  });

  it('posterUrl이 빈 문자열이어도 기본 이미지를 보여 준다', () => {
    render(<Poster src="" alt="작은 방의 햄릿 포스터" />);

    expect(poster()).toHaveAttribute('src', DEFAULT_POSTER_URL);
  });

  it('이미지를 불러오지 못하면 기본 이미지로 바꾼다', () => {
    render(<Poster src="/posters/no-such-file.svg" alt="작은 방의 햄릿 포스터" />);

    fireEvent.error(poster());

    expect(poster()).toHaveAttribute('src', DEFAULT_POSTER_URL);
  });

  it('기본 이미지마저 불러오지 못해도 다시 바꾸지 않는다(끝없이 바꾸지 않음)', () => {
    render(<Poster src="/posters/no-such-file.svg" alt="작은 방의 햄릿 포스터" />);

    fireEvent.error(poster());
    fireEvent.error(poster());

    expect(poster()).toHaveAttribute('src', DEFAULT_POSTER_URL);
  });

  it('불러오지 못한 뒤 posterUrl이 바뀌면 새 이미지를 다시 시도한다', () => {
    const { rerender } = render(<Poster src="/posters/no-such-file.svg" alt="작은 방의 햄릿 포스터" />);
    fireEvent.error(poster());

    rerender(<Poster src="/posters/attic-seagull.svg" alt="다락방의 갈매기 포스터" />);

    expect(poster('다락방의 갈매기 포스터')).toHaveAttribute('src', '/posters/attic-seagull.svg');
  });

  it('바뀐 posterUrl이 처음에 실패했던 주소로 돌아오면 다시 기본 이미지다', () => {
    const { rerender } = render(<Poster src="/posters/no-such-file.svg" alt="포스터" />);
    fireEvent.error(poster('포스터'));
    rerender(<Poster src="/posters/attic-seagull.svg" alt="포스터" />);

    rerender(<Poster src="/posters/no-such-file.svg" alt="포스터" />);

    expect(poster('포스터')).toHaveAttribute('src', DEFAULT_POSTER_URL);
  });
});

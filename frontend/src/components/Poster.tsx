import { useState } from 'react';
import styles from './Poster.module.css';

/** 포스터가 없는 공연(posterUrl이 null)이나 포스터를 불러오지 못한 공연에 보여 주는 기본 이미지(결정 0280·0286) */
export const DEFAULT_POSTER_URL = '/posters/default.svg';

export interface PosterProps {
  /** 공연 응답의 posterUrl(#83). null이거나 비어 있으면 기본 이미지를 보여 준다. */
  src: string | null;
  /** 대체 글. 화면이 정한다(포스터 옆에 제목이 있으면 꾸밈 그림이라 빈 문자열을 줄 수 있다). */
  alt: string;
  className?: string;
}

/**
 * 공연 포스터(3:4 세로). posterUrl이 없거나 이미지를 불러오지 못하면 기본 이미지로 바꾼다.
 * 실패한 주소를 기억해, posterUrl이 다른 주소로 바뀌면 그 주소를 다시 시도하고, 기본 이미지마저 실패하면 더 바꾸지 않는다.
 */
export function Poster({ src, alt, className }: PosterProps) {
  const [failedSrc, setFailedSrc] = useState<string | null>(null);
  const shown = !src || src === failedSrc ? DEFAULT_POSTER_URL : src;

  return (
    <img
      className={[styles.poster, className].filter(Boolean).join(' ')}
      src={shown}
      alt={alt}
      width={600}
      height={800}
      loading="lazy"
      decoding="async"
      onError={() => {
        if (shown !== DEFAULT_POSTER_URL) setFailedSrc(shown);
      }}
    />
  );
}

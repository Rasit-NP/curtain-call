import { existsSync, readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';
import { DEFAULT_POSTER_URL } from './Poster';

/**
 * 공연 포스터 파일(frontend/public/posters/, 결정 0280·0286). 빌드하면 /posters/...로 그대로 나간다.
 * 백엔드(#83, #96)가 작품의 posterUrl로 앞의 네 경로를 준다(공연 주기 생성의 작품, backend PosterFilesTest가 반대쪽에서 확인). 포스터가 없는 공연은 기본 이미지를 보여 준다.
 */
const PUBLIC_DIR = join(import.meta.dirname, '..', '..', 'public');
const POSTERS_DIR = join(PUBLIC_DIR, 'posters');

/** posterUrl로 오는 경로와 기본 이미지 */
const REQUIRED = [
  '/posters/small-room-hamlet.svg',
  '/posters/attic-seagull.svg',
  '/posters/rooftop-three-sisters.svg',
  '/posters/basement-midsummer-dream.svg',
  DEFAULT_POSTER_URL,
];

const posterFiles = existsSync(POSTERS_DIR) ? readdirSync(POSTERS_DIR).filter((name) => name.endsWith('.svg')) : [];

function parse(name: string): Document {
  const text = readFileSync(join(POSTERS_DIR, name), 'utf8');
  return new DOMParser().parseFromString(text, 'image/svg+xml');
}

describe('공연 포스터 파일', () => {
  it.each(REQUIRED)('%s 파일이 있다', (path) => {
    expect(existsSync(join(PUBLIC_DIR, path)), path).toBe(true);
  });

  it('기본 이미지는 /posters/ 아래에 있다', () => {
    expect(DEFAULT_POSTER_URL).toMatch(/^\/posters\/[\w-]+\.svg$/);
  });

  it.each(posterFiles)('%s는 3:4 세로 SVG(viewBox 0 0 600 800, 크기 600×800)다', (name) => {
    const svg = parse(name);
    expect(svg.getElementsByTagName('parsererror')).toHaveLength(0);
    const root = svg.documentElement;
    expect(root.tagName).toBe('svg');
    expect(root.getAttribute('xmlns')).toBe('http://www.w3.org/2000/svg');
    expect(root.getAttribute('viewBox')).toBe('0 0 600 800');
    expect(root.getAttribute('width')).toBe('600');
    expect(root.getAttribute('height')).toBe('800');
  });

  it.each(posterFiles)('%s에는 스크립트, 이벤트 속성, 외부 참조, 외부 HTML이 없다', (name) => {
    const svg = parse(name);
    const elements = [...svg.getElementsByTagName('*')];
    expect(svg.getElementsByTagName('script')).toHaveLength(0);
    expect(svg.getElementsByTagName('foreignObject')).toHaveLength(0);
    for (const element of elements) {
      for (const attribute of [...element.attributes]) {
        expect(attribute.name, `${element.tagName}의 ${attribute.name}`).not.toMatch(/^on/i);
        if (/(?:^|:)href$/.test(attribute.name)) {
          // 같은 파일 안의 정의(#id)만 가리킨다.
          expect(attribute.value, `${element.tagName}의 ${attribute.name}`).toMatch(/^#/);
        }
      }
    }
  });

  it.each(posterFiles)('%s의 글자는 접근성 제목(title)으로 둔다', (name) => {
    const root = parse(name).documentElement;
    expect(root.getAttribute('role')).toBe('img');
    const title = root.getElementsByTagName('title')[0];
    expect(title?.textContent?.trim()).toBeTruthy();
    expect(root.getAttribute('aria-labelledby')).toBe(title?.getAttribute('id'));
  });
});

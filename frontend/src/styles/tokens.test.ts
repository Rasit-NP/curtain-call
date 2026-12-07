import { globSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';
import { contrastRatio } from './contrast';

/**
 * 디자인 토큰 검사(결정 0282).
 * - 글자색·바탕색 조합이 WCAG 2.x AA 대비(본문 4.5:1, 큰 글자 3:1, 테두리·초점 같은 비텍스트 3:1)를 넘는지 토큰 값으로 본다.
 * - 화면 스타일(src의 모든 CSS)이 토큰만 쓰는지 본다. 값은 tokens.css 한 곳에만 둔다(frontend/CLAUDE.md).
 */

/** :root 블록의 `--이름: 값;`을 읽는다. 값이 다른 토큰(var(--…))이면 그 토큰의 값으로 푼다. */
function readTokens(css: string): Map<string, string> {
  const raw = new Map<string, string>();
  const withoutComments = css.replace(/\/\*[\s\S]*?\*\//g, '');
  for (const block of withoutComments.matchAll(/:root\s*\{([^}]*)\}/g)) {
    for (const [, name, value] of block[1].matchAll(/(--[\w-]+)\s*:\s*([^;]+);/g)) {
      // 미디어 쿼리 안에서 다시 정한 값(간격 등)보다 기본값을 쓴다. 색은 미디어 쿼리에서 바꾸지 않는다.
      if (!raw.has(name)) raw.set(name, value.trim());
    }
  }
  const resolve = (name: string, seen: string[] = []): string => {
    const value = raw.get(name);
    if (value === undefined) throw new Error(`토큰 ${name}이 없다(${seen.join(' → ')})`);
    const alias = /^var\((--[\w-]+)\)$/.exec(value);
    if (alias === null) return value;
    if (seen.includes(alias[1])) throw new Error(`토큰이 돌고 돈다: ${[...seen, name].join(' → ')}`);
    return resolve(alias[1], [...seen, name]);
  };
  return new Map([...raw.keys()].map((name) => [name, resolve(name)]));
}

// CSS는 파일로 읽는다. Vitest는 CSS 가져오기(?raw 포함)를 비운 값으로 바꾼다.
const SRC_DIR = join(import.meta.dirname, '..');
const TOKENS_FILE = join('styles', 'tokens.css');
const tokens = readTokens(readFileSync(join(SRC_DIR, TOKENS_FILE), 'utf8'));

type Kind = 'text' | 'large-text' | 'non-text';

/** 기준 대비율: 본문 4.5:1(1.4.3), 큰 글자(24px 이상, 굵게 18.66px 이상) 3:1, 비텍스트(1.4.11) 3:1 */
const MINIMUM: Record<Kind, number> = { text: 4.5, 'large-text': 3, 'non-text': 3 };

interface Pair {
  fg: string;
  bg: string;
  kind: Kind;
  /** 화면에서 이 조합이 쓰이는 곳 */
  usage: string;
}

/**
 * 화면에서 실제로 만나는 글자색·바탕색 조합. 새 글자색 토큰이나 새 조합을 쓰면 여기에 더한다.
 * 큰 글자로만 쓰는 조합도 본문 기준(text)으로 둔다. 나중에 작은 글자로 써도 안전하게 하려는 것이다.
 */
const PAIRS: Pair[] = [
  { fg: '--color-text', bg: '--color-bg', kind: 'text', usage: '본문' },
  { fg: '--color-text', bg: '--color-surface', kind: 'text', usage: '좌석 요약 등 옅은 바탕 위 본문' },
  { fg: '--color-text', bg: '--color-surface-muted', kind: 'text', usage: '무대 표시 등 진한 바탕 위 본문' },
  { fg: '--color-text-muted', bg: '--color-bg', kind: 'text', usage: '보조 문구(일시, 장소, 안내)' },
  { fg: '--color-text-muted', bg: '--color-surface', kind: 'text', usage: '옅은 바탕 위 보조 문구' },
  { fg: '--color-text-muted', bg: '--color-surface-muted', kind: 'text', usage: '무대 표시' },
  { fg: '--color-text-accent', bg: '--color-bg', kind: 'text', usage: '링크, 브랜드, 지금 화면 메뉴' },
  { fg: '--color-text-accent', bg: '--color-surface', kind: 'text', usage: '옅은 바탕 위 링크' },
  { fg: '--color-text-accent', bg: '--color-accent-soft', kind: 'text', usage: '강조 바탕(선택 표시) 위 글자' },
  { fg: '--color-text-danger', bg: '--color-bg', kind: 'text', usage: '안내 문구(오류)' },
  { fg: '--color-text-danger', bg: '--color-danger-soft', kind: 'text', usage: '오류 상자 안 문구' },
  { fg: '--color-text-danger', bg: '--color-surface', kind: 'text', usage: '옅은 바탕 위 오류 문구' },
  { fg: '--color-text-success', bg: '--color-success-soft', kind: 'text', usage: '직원 화면의 입장 완료 상자 안 문구' },
  { fg: '--color-text-success', bg: '--color-bg', kind: 'text', usage: '성공 문구' },
  { fg: '--color-on-accent', bg: '--color-accent', kind: 'text', usage: '주요 버튼, 고른 좌석' },
  { fg: '--color-on-accent', bg: '--color-accent-hover', kind: 'text', usage: '주요 버튼(마우스를 올림)' },
  { fg: '--color-on-accent', bg: '--color-accent-active', kind: 'text', usage: '주요 버튼(누르는 중)' },
  { fg: '--color-on-ink', bg: '--color-ink', kind: 'text', usage: '시연 안내 배너' },
  { fg: '--color-on-staging', bg: '--color-staging', kind: 'text', usage: '스테이징 안내 배너(글자와 링크)' },
  { fg: '--color-border-strong', bg: '--color-bg', kind: 'non-text', usage: '입력·선택 가능 좌석 테두리' },
  { fg: '--color-accent', bg: '--color-bg', kind: 'non-text', usage: '고른 좌석과 주변 바탕' },
  { fg: '--color-focus', bg: '--color-bg', kind: 'non-text', usage: '키보드 초점 표시' },
  { fg: '--color-focus', bg: '--color-surface', kind: 'non-text', usage: '옅은 바탕 위 초점 표시' },
];

/**
 * 글자색 토큰(--color-text…, --color-on-…) 중 대비 검사에서 빼는 것과 그 이유.
 * 비활성 요소의 글자는 WCAG 1.4.3의 예외다(누를 수 없는 버튼, 선택 불가 좌석).
 */
const EXEMPT: Record<string, string> = {
  '--color-text-disabled': 'WCAG 1.4.3: 비활성 요소의 글자는 대비 기준에서 빠진다',
};

describe('디자인 토큰: 글자색과 바탕색의 대비(WCAG AA)', () => {
  it.each(PAIRS)('$fg / $bg ($usage)는 기준 대비를 넘는다', ({ fg, bg, kind }) => {
    const ratio = contrastRatio(tokens.get(fg) ?? fg, tokens.get(bg) ?? bg);
    expect(ratio, `${fg}(${tokens.get(fg)}) / ${bg}(${tokens.get(bg)}) = ${ratio.toFixed(2)}`).toBeGreaterThanOrEqual(
      MINIMUM[kind],
    );
  });

  it('모든 글자색 토큰은 대비 검사 조합에 들어 있거나, 빼는 이유가 적혀 있다', () => {
    const textTokens = [...tokens.keys()].filter((name) => /^--color-(text|on-)/.test(name));
    const checked = new Set(PAIRS.map((pair) => pair.fg));
    const unchecked = textTokens.filter((name) => !checked.has(name) && !(name in EXEMPT));
    expect(textTokens.length).toBeGreaterThan(0);
    expect(unchecked).toEqual([]);
  });

  it('조합에 쓴 이름은 모두 있는 토큰이고, 값은 불투명한 #rrggbb다', () => {
    for (const name of new Set(PAIRS.flatMap((pair) => [pair.fg, pair.bg]))) {
      expect(tokens.get(name), name).toMatch(/^#[0-9a-f]{6}$/);
    }
  });
});

/** src의 모든 CSS 파일(토큰 파일 자신은 뺀다). 경로는 src 기준이다. */
const styleFiles: [string, string][] = globSync('**/*.css', { cwd: SRC_DIR })
  .filter((path) => path !== TOKENS_FILE)
  .map((path) => [path, readFileSync(join(SRC_DIR, path), 'utf8')]);

interface Declaration {
  file: string;
  property: string;
  value: string;
}

/** 선언(`속성: 값;`)만 뽑는다. 선택자의 `:hover`, 미디어 쿼리의 `(min-width: …)`는 `;`로 끝나지 않아 걸리지 않는다. */
function declarations(file: string, css: string): Declaration[] {
  const withoutComments = css.replace(/\/\*[\s\S]*?\*\//g, '');
  return [...withoutComments.matchAll(/([a-z-]+)\s*:\s*([^;{}]+);/g)].map(([, property, value]) => ({
    file,
    property,
    value: value.trim(),
  }));
}

const allDeclarations = styleFiles.flatMap(([file, css]) => declarations(file, css));

/** 색 값을 직접 쓴 것: #hex, rgb()/hsl() 등 색 함수, 색 이름 */
const COLOR_LITERAL =
  /#[0-9a-fA-F]{3,8}\b|\b(?:rgba?|hsla?|hwb|lab|lch|oklab|oklch|color-mix)\(|\b(?:white|black|red|green|blue|gray|grey|silver|yellow|orange|purple|pink|brown|navy|maroon|teal)\b/;

/** 토큰만 쓰는 속성(글꼴, 글자 크기, 줄 간격, 간격, 모서리, 그림자) */
const TOKEN_ONLY_PROPERTY =
  /^(?:font-size|font-family|font-weight|line-height|letter-spacing|box-shadow|border(?:-[a-z]+)*-radius|(?:margin|padding)(?:-(?:top|right|bottom|left|inline|block)(?:-(?:start|end))?)?|(?:row-|column-)?gap)$/;

/** 토큰을 지운 뒤 남아도 되는 것: 0, 키워드, calc의 연산자와 단위 없는 수(예: calc(var(--space-2) * -1)) */
function onlyTokens(value: string): boolean {
  const rest = value.replace(/var\(--[\w-]+\)/g, ' ');
  return /^(?:\s|calc\(|\(|\)|[*+/,-]|\d+(?:\.\d+)?|auto|inherit|initial|unset|none|normal)*$/.test(rest);
}

describe('디자인 토큰: 화면 스타일은 토큰만 쓴다', () => {
  it('검사할 CSS 파일과 선언을 찾았다', () => {
    expect(styleFiles.length).toBeGreaterThan(5);
    expect(allDeclarations.length).toBeGreaterThan(50);
  });

  it('색 값을 직접 쓰지 않는다(tokens.css의 --color-* 를 쓴다)', () => {
    const offending = allDeclarations.filter(({ value }) => COLOR_LITERAL.test(value));
    expect(offending).toEqual([]);
  });

  it('글꼴·글자 크기·굵기·줄 간격·자간·간격·모서리·그림자는 토큰(var)과 0·auto 같은 키워드만 쓴다', () => {
    const offending = allDeclarations.filter(
      ({ property, value }) => TOKEN_ONLY_PROPERTY.test(property) && !onlyTokens(value),
    );
    expect(offending).toEqual([]);
  });

  it('굵기와 줄 간격에는 단위 없는 수도 쓰지 않는다(700, 1.5 대신 토큰)', () => {
    const offending = allDeclarations.filter(
      ({ property, value }) => /^(?:font-weight|line-height)$/.test(property) && /\d/.test(value.replace(/var\(--[\w-]+\)/g, '')),
    );
    expect(offending).toEqual([]);
  });

  it('검사 규칙이 직접 쓴 값을 잡는다(검사 자체의 확인)', () => {
    const sample = declarations(
      'sample.css',
      '.a:hover { color: #fff; margin: 1rem auto; gap: var(--space-2); font-weight: 700; } @media (min-width: 48rem) { .b { padding: 0 var(--space-4); } }',
    );
    expect(sample.map((declaration) => declaration.property)).toEqual(['color', 'margin', 'gap', 'font-weight', 'padding']);
    expect(sample.filter(({ value }) => COLOR_LITERAL.test(value)).map((d) => d.property)).toEqual(['color']);
    expect(
      sample.filter(({ property, value }) => TOKEN_ONLY_PROPERTY.test(property) && !onlyTokens(value)).map((d) => d.property),
    ).toEqual(['margin']);
    expect(onlyTokens('calc(var(--space-2) * -1)')).toBe(true);
    expect(onlyTokens('12px')).toBe(false);
  });
});

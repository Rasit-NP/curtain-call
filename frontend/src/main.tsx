// 글꼴(Pretendard 가변 글꼴, 쓰인 글자가 든 조각만 받는다) → 디자인 토큰 → 전역 기본 스타일을 화면 CSS보다 먼저 넣는다(결정 0282·0283).
import 'pretendard/dist/web/variable/pretendardvariable-dynamic-subset.css';
import './styles/tokens.css';
import './styles/global.css';
import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { App } from './App';

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>,
);

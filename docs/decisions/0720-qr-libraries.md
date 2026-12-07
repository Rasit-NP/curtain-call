# 0720. QR 코드를 그리는 라이브러리는 `qrcode.react`, 읽는 라이브러리는 `@zxing/browser`(+ `@zxing/library`), 읽기는 카메라를 켤 때 동적 import

- 상태: 에이전트 결정
- 날짜: 2026-12-07
- 결정한 사람: 에이전트(Issue #176 '에이전트가 정하는 것': QR 코드를 그리는 라이브러리와 읽는 라이브러리, 후보는 결정 0704의 9번)
- 관련: Issue [#176](https://github.com/Rasit-NP/curtain-call/issues/176), 결정 [0704](0704-check-in-api-and-screen-details.md)의 7~9번, [0721](0721-camera-qr-test-design.md), spec 7.12, 7.14

## 결정

1. **그리기: `qrcode.react` 4.2.0**(ISC). 예매 상세의 티켓이 `QRCodeSVG`로 `entryCode`를 SVG로 그린다(약 160px). 그림에 `role="img"`, 이름 '입장 QR 코드'를 준다.
2. **읽기: `@zxing/browser` 0.2.1 + `@zxing/library` 0.23.0**(MIT, Apache-2.0). 직원 화면이 켠 카메라의 `<video>` 장면을 캔버스에 옮겨 `BrowserQRCodeReader.decodeFromCanvas`로 푼다.
   카메라 스트림은 화면이 `getUserMedia`로 직접 열고 끈다(결정 0721의 1번). `@zxing/library`는 `@zxing/browser`의 피어 의존성이라 함께 넣는다. 티켓 QR 코드 테스트의 풀기(0721의 2번)에도 쓴다.
3. 읽기 라이브러리는 '카메라 켜기'를 누를 때 동적 import한다. 관객 화면의 첫 번들에 들어가지 않는다(토스 결제창 SDK와 같은 방식, 결정 0590).

## 근거

- `qrcode.react`는 의존성이 없고 React 컴포넌트로 SVG를 바로 그린다. `qrcode`(node-qrcode)는 브라우저에 필요 없는 `yargs`·`pngjs`를 의존성으로 끌고 온다.
- 읽기 후보 셋 중 `@zxing/browser`·`@zxing/library`만 2026년에도 새 판이 나왔다(`qr-scanner`는 2022년 11월이 마지막, `html5-qrcode`는 2.3.9에 멈춤).
  `html5-qrcode`는 자체 화면(버튼, 카메라 고르기)을 그려 명세의 화면과 문구를 맞추기 어렵다.
- `@zxing/browser`는 스트림이나 캔버스를 넘겨 풀 수 있어, 카메라와 읽기를 나눠(0721) 결과가 떠 있는 동안 읽기만 멈추고 카메라 화면을 남길 수 있다.
- 브라우저의 `BarcodeDetector`는 iOS Safari·Firefox에 없어 그것만으로는 쓰지 않는다(0704의 9번).

## 고려했지만 고르지 않은 것

- `qr-scanner`(nimiq): 작고 빠르지만 3년 넘게 판이 없다.
- `html5-qrcode`: 자체 화면을 그리고 판이 멈췄다.
- `qrcode`(node-qrcode): 위 의존성.

# 커튼콜

공연 좌석 예매 서비스입니다. 작품과 회차를 고르고, 대기열에 줄을 서서 차례가 되면 좌석을 골라 5분 동안 잡아 두고(선점), 토스페이먼츠 테스트 모드로 결제해 예매를 확정합니다.
예매하면 입장 QR 코드가 생기고, 공연장의 직원은 휴대폰 카메라로 QR 코드를 읽어 입장을 처리합니다. 예매는 취소하거나, 좌석을 골라 다른 회원에게 선물할 수 있습니다.

AI 에이전트(Claude Code)가 테스트 결과를 보고 스스로 분석·수정·재검증하며 만들었습니다. 그 과정은 아래 [에이전트 개발 구조](#에이전트-개발-구조)와 [개발 과정과 검증 결과](#개발-과정과-검증-결과)에 있습니다.

- 서비스 주소: https://curtain-call.cloud
- 시연 동영상: [시연 동영상](#시연-동영상) 절
- 테스트 계정: 관객 `demo1` ~ `demo5` / `demo1234`, 직원 `staff.demo` / `staff1234`([바로 써 보기](#바로-써-보기))

| 작품 화면(회차 선택) | 대기열 |
|---|---|
| ![작품 화면: 위쪽 포스터 줄에서 고른 작품, 날짜 띠, 시간 버튼 아래의 남은 좌석 수 32/40석](docs/images/works.png) | ![좌석 선택 화면 자리에 뜬 대기 표시: 입장을 기다리고 있습니다, 내 앞에 2명, 대기 취소 버튼](docs/images/queue-waiting.png) |
| **좌석 선택(실시간 반영)** | **예매 상세(입장 QR 코드)** |
| ![좌석 선택 화면: 고른 세 좌석 중 C6을 다른 관객이 먼저 선점해 '선택 불가'가 되고, 선택에서 뺐다는 안내가 보인다](docs/images/seat-select.png) | ![예매 상세 화면: 예매번호, 공연, 일시, 장소, 매수, 좌석, 금액이 적힌 티켓 카드와 입장 QR 코드](docs/images/reservation-detail.png) |
| **좌석 골라 선물하기** | **직원 입장 처리** |
| ![선물 창 2단계: 시연관객2님에게 선물할까요? 보내는 좌석 A5, A6과 내게 남는 좌석 A3, A4, 되돌릴 수 없다는 안내](docs/images/gift-dialog.png) | ![직원의 입장 처리 화면: 고른 회차, 입장 완료와 예매번호·좌석, 다음 표 찍기, 카메라 켜기, 예매번호 칸](docs/images/staff-check-in.png) |

| 휴대폰: 티켓의 입장 QR 코드 | 휴대폰: 직원 화면의 거절 |
|---|---|
| <img src="docs/images/mobile-reservation-detail.png" width="300" alt="휴대폰 폭의 예매 상세: 티켓 카드와 입장 QR 코드, 입장할 때 직원에게 보여 달라는 안내"> | <img src="docs/images/mobile-staff-check-in.png" width="300" alt="휴대폰 폭의 직원 입장 처리 화면: 입장할 수 없습니다, 이미 입장한 표입니다(07:10 입장)"> |

## 목차

1. [서비스 소개](#서비스-소개): 해결할 문제, 대상 사용자, 주요 시나리오
2. [시연 동영상](#시연-동영상)
3. [바로 써 보기](#바로-써-보기): 주소, 테스트 계정, 결제, 혼자서 확인해 보기
4. [주요 기능](#주요-기능): 규칙 R1~R15
5. [알려진 제한 사항](#알려진-제한-사항)
6. [로컬에서 실행](#로컬에서-실행): 버전, 설치, 환경변수, 데이터 준비와 초기화, 시작과 종료
7. [테스트와 검증](#테스트와-검증): 명령, 대응표, 커버리지(수치)와 뮤테이션 테스트, 검증하지 않은 영역, CI
8. [에이전트 개발 구조](#에이전트-개발-구조): 에이전트와 도구, 지침 파일, Issue에서 PR까지, 자동화와 사람의 개입, 외부 스킬
9. [개발 과정과 검증 결과](#개발-과정과-검증-결과): 로드맵, 브랜치와 배포, 결함 사례, 측정 결과, CI 결과
10. [문서 안내](#문서-안내)

## 서비스 소개

### 해결할 문제

인기 공연의 예매가 열리면 짧은 시간에 많은 사람이 같은 좌석으로 몰립니다. 이때 예매 서비스가 지켜야 할 것은 다음과 같습니다.

- 같은 좌석이 두 사람에게 팔리지 않는다. 결제 버튼을 여러 번 눌러도 예매는 하나만 생긴다.
- 몰린 사람을 줄 세워 정해진 인원만 좌석을 고르게 하고, 먼저 온 사람이 먼저 들어간다.
- 다른 관객이 잡은 좌석이 새로고침 없이 화면에 보여, 이미 팔린 좌석을 고르다 실패하는 일을 줄인다.
- 예매 뒤에도 취소·선물로 좌석이 바뀌고, 공연장에서는 그 결과대로 한 번만 입장시킨다(바뀌기 전 표나 캡처한 표로 다시 들어오지 못하게).

커튼콜은 이 규칙들을 R1~R15로 정하고([`CLAUDE.md`](CLAUDE.md) '비즈니스 규칙'), 규칙마다 정상·실패·경계값과 동시 요청을 테스트로 확인했습니다.

### 대상 사용자

- **관객**: 공연을 고르고 좌석을 예매하는 회원. 일행에게 좌석 일부를 나눠 선물하고, 공연장에서 휴대폰의 QR 코드로 입장합니다.
- **공연장 직원**: 공연 당일 입구에서 관객의 QR 코드(또는 예매번호)로 표를 확인하고 입장을 기록하는 사람. 회원가입으로 만들 수 없는 직원 계정을 씁니다.

공연 등록 같은 운영자·관리자 기능은 만들지 않았습니다(범위 밖, [명세](docs/spec.md) 8장).

### 주요 시나리오

1. 관객이 공연 목록 → 작품 화면에서 날짜와 시간을 고릅니다. 시간 버튼마다 남은 좌석 수가 보입니다.
2. 좌석 선택 화면에 들어가면 그 회차의 대기열에 줄을 섭니다. 입장 인원이 차 있으면 '내 앞에 N명'을 보며 기다리고, 차례가 되면 배치도가 열립니다.
3. 좌석을 1~4석 골라 5분 동안 잡아 두고, 토스 결제창(테스트 모드)에서 결제합니다. 그동안 다른 관객의 선점·결제·취소가 배치도에 바로 보입니다.
4. 내 예매 → 예매 상세(티켓)에서 입장 QR 코드를 봅니다. 공연 시작 20분 전까지 취소하거나, 공연 시작 전까지 좌석을 골라 다른 회원에게 선물합니다.
5. 공연 당일 직원이 회차를 고르고 관객의 QR 코드를 휴대폰 카메라로 읽어 입장을 처리합니다. 같은 표는 두 번 들어갈 수 없습니다.

## 시연 동영상

- 링크: https://youtu.be/4rqQH86m_9w (2분 9초, 음성 설명 없음). 운영 서비스에서 관객(PC)과 직원(휴대폰) 화면을 녹화해 한 영상으로 합쳤습니다.
- 관객(PC): 공연 목록 → '다락방의 갈매기' 회차 선택 → 좌석 선택(다른 창은 대기열에서 '다음 차례입니다'를 기다림) → 토스 결제창(테스트 모드) → 예매 완료 → 내 예매 →
  예매 상세의 입장 QR 코드 → 좌석을 골라 나눠 선물 → 나뉜 두 예매의 QR 코드
- 직원(휴대폰): 입장 처리 화면에서 회차 고르기 → 카메라 허용 → 두 표의 QR 코드를 찍어 '입장 완료' 두 번

## 바로 써 보기

- 주소: https://curtain-call.cloud (PC와 휴대폰 브라우저)
- 관객 시연 계정: `demo1` ~ `demo5`, 비밀번호는 모두 `demo1234`. 닉네임은 `시연관객1` ~ `시연관객5`입니다(`demo1`이 `시연관객1`).
- 직원 시연 계정: `staff.demo` / `staff1234`(모든 공연장). 로그인하면 입장 처리 화면으로 갑니다. 직원 계정으로는 예매할 수 없습니다.
- 여러 사람이 같은 계정을 함께 쓸 수 있습니다. 한 계정은 공연 하나에 4석까지만 가질 수 있으니, 막히면 다른 시연 계정이나 다른 공연을 고르세요.
  다 본 뒤 예매를 취소해 두면 다음 사람이 그 계정의 4석을 쓸 수 있습니다.

### 결제(토스페이먼츠 테스트 모드)

- 결제는 토스페이먼츠의 **테스트 모드**입니다. 진짜 토스 결제창이 뜨지만 테스트 키로 연 결제창이라 **실제로 돈이 나가지 않습니다.** 결제 화면에도 '테스트 결제라 실제로 돈이 나가지 않습니다.'가 보입니다.
- 결제창에서 카드사나 간편결제를 고르고 창의 안내대로 진행하면 테스트 결제로 승인됩니다. 승인되면 커튼콜로 돌아와 예매가 완료됩니다.
- 결제창을 닫거나 취소하면 '결제를 취소했습니다.'가 보이고, 잡아 둔 좌석으로 5분 안에 다시 결제할 수 있습니다.
- 예매를 취소하면 토스 결제 취소(테스트)로 환불됩니다. 나눠 선물한 예매는 그 예매의 금액만 환불됩니다.

### 혼자서 확인해 보기

로그인은 브라우저마다 하나라서, 두 계정을 함께 쓰려면 한 창은 시크릿 창이나 다른 브라우저로 엽니다.

- **좌석 실시간 반영**: 창 하나는 `demo1`, 다른 창은 `demo2`로 로그인하고 두 창에서 같은 회차(인기 공연이 아닌 작품)의 좌석 선택 화면을 엽니다.
  `demo2` 창에서 좌석을 골라 '좌석 선택 완료'를 누르면, `demo1` 창에서 그 좌석이 새로고침 없이 '선택 불가'가 됩니다.
  `demo2` 창에서 결제하지 않고 다른 화면(예: 내 예매)으로 가면 선점이 풀려 `demo1` 창에서 다시 '선택 가능'이 됩니다.
- **대기열**: 인기 공연 '다락방의 갈매기'는 한 회차에 2명만 동시에 좌석을 고릅니다(다른 작품은 50명). 세 창(일반 창, 시크릿 창, 다른 브라우저)에 `demo1`, `demo2`, `demo3`으로 로그인해
  같은 '다락방의 갈매기' 회차의 좌석 선택 화면을 차례로 엽니다. 앞의 둘은 배치도가 열리고, 세 번째 창에는 '입장을 기다리고 있습니다'와 '다음 차례입니다'가 뜹니다.
  앞 창 하나에서 다른 화면(예: 공연 목록)으로 가면 자리를 넘겨, 기다리던 창에 몇 초 안에 배치도가 열립니다.
  같은 계정은 한 사람으로 세므로 세 계정이 서로 달라야 합니다. 다른 사람이 같은 회차에 들어와 있으면 더 일찍 기다릴 수 있습니다.
- **좌석 골라 선물하기**: `demo1`로 2석 이상 예매한 뒤 내 예매 → 예매 상세 → '선물하기'에서 선물할 좌석 일부를 고르고 받는 분 닉네임에 `시연관객2`를 넣습니다.
  `demo1`의 예매는 남은 좌석으로 줄고, `demo2`로 로그인하면 내 예매에 '시연관객1님이 보낸 선물'로 고른 좌석의 새 예매가 보입니다. 좌석을 모두 고르면 예매가 통째로 넘어갑니다. 선물은 되돌릴 수 없습니다.
  `demo2`가 받은 예매를 취소하면 그 좌석의 금액만 결제한 `demo1`에게 환불됩니다.
- **입장 QR 코드와 직원 입장 처리**: 입장 처리는 공연 당일(한국 시간 0시부터 다음 날 0시 전까지)에만 됩니다. 공연은 공연장마다 매일 두 번 열리고(평일 19:30·23:55, 주말 15:00·23:55), 예매는 공연 시작 전까지 됩니다.
  23:55 회차가 있어 저녁에도 23:55 전이면 그날 공연을 예매하고 바로 입장 처리해 볼 수 있습니다(23:35부터는 취소할 수 없습니다).
  1. PC에서 `demo1`로 **오늘** 공연을 예매하고 예매 상세를 열면 입장 QR 코드가 보입니다.
  2. 휴대폰 브라우저에서 `staff.demo`로 로그인해 그 회차를 고르고 '카메라 켜기'로 PC 화면의 QR 코드를 비춥니다(휴대폰 뒤 카메라). '입장 완료'와 예매번호·좌석이 뜹니다.
     QR 코드가 읽히지 않으면 예매 상세의 예매번호를 '예매번호' 칸에 칩니다(숫자만 쳐도 됩니다). 일부 QR 코드가 읽히지 않는 결함이 있습니다([알려진 제한 사항](#알려진-제한-사항)).
  3. '다음 표 찍기'를 누르고 같은 QR 코드를 다시 비추면 '이미 입장한 표입니다.'로 거절됩니다. `demo1`의 예매 상세는 '입장 완료'로 바뀌고, 그 예매는 취소·선물할 수 없습니다.
  4. 입장 전에 예매를 나눠 선물하면 QR 코드가 새로 바뀌어, 미리 캡처해 둔 예전 QR 코드는 '예전 QR 코드입니다.'로 거절됩니다.
- **예매 취소**: 예매 상세 → '예매 취소'로 취소하면 내 예매에서 빠지고, 좌석 선택 화면에서 그 좌석을 다시 고를 수 있습니다. 공연 시작 20분 전부터는 앱에서 취소할 수 없습니다.

## 주요 기능

규칙 번호(R1~R15)는 저장소의 테스트 이름, 문서, Issue, PR에서 그대로 씁니다. 규칙 원문은 [`CLAUDE.md`](CLAUDE.md) '비즈니스 규칙', 자세한 동작은 [명세](docs/spec.md)에 있습니다.

- **회원가입과 로그인(R6, R8)**: 아이디·닉네임·비밀번호로 가입합니다. 같은 아이디나 닉네임으로 동시에 가입하면 한 명만 성공합니다(R8).
  공연 목록과 작품 화면, 좌석 조회는 로그인 없이 볼 수 있고, 줄 서기·선점·결제·입장 처리는 로그인해야 합니다(R6).
- **작품과 회차 고르기(R7)**: 작품 화면에서 날짜와 시간을 고릅니다. 시간 버튼마다 남은 좌석 수(`32/40석`)나 `매진`을 보여 줍니다. 시작한 공연은 목록에 나오지 않고 예매할 수 없습니다(R7).
- **대기열(R12, R13)**: 회차마다 대기열이 있습니다. 먼저 줄 선 사람이 먼저 좌석 선택에 입장하고, 한 회차에 입장해 있는 사람은 그 작품의 입장 인원을 넘지 않습니다.
  한 사람은 한 회차에 자리 하나만 가지며 창을 여러 개 열어도 순서는 그대로입니다. 기다리는 사람은 '내 앞에 N명'을 보고, 2분 동안 순서를 확인하지 않으면(창을 닫음) 줄에서 빠집니다(R12).
  좌석은 입장한 사람만 잡을 수 있고, 입장은 5분 동안 유효합니다. 결제를 마치거나 다른 화면으로 가면 자리를 바로 다음 사람에게 넘깁니다(R13). 대기열 저장소는 Redis입니다.
- **좌석 선점(R1~R3)**: 공연장 배치도에서 1~4석을 골라 한 번에 잡습니다. 같은 좌석을 여러 사람이 동시에 잡으면 한 명만 성공하고(R1),
  한 사람은 공연 하나에 4석(선점 + 예매)까지 가집니다(R2). 선점은 5분 동안 유효합니다(R3).
- **좌석 실시간 반영(R11)**: 좌석 선택 화면을 보는 동안 다른 관객의 선점·해제·결제·취소와 선점 만료가 새로고침 없이 바로 보입니다(SSE).
  내가 고른 좌석을 다른 관객이 먼저 잡으면 그 좌석을 선택에서 빼고 알려 줍니다. 연결이 끊기면 다시 연결하고 좌석 상태를 서버와 맞춥니다.
- **토스 결제(R4, R5)**: 결제 준비 → 토스 결제창 → 돌아와서 서버가 금액·선점을 확인하고 토스 승인 API를 부르는 순서입니다. 만료된 선점으로는 결제할 수 없고(R4),
  같은 결제 승인 요청이 여러 번 와도 예매는 하나만 생깁니다(R5, 주문 번호가 멱등 키). 로컬과 자동 검증에서는 토스를 부르지 않는 가짜 토스와 가짜 결제창을 씁니다.
- **내 예매와 예매 상세**: 예매는 내 예매 목록과 티켓 모양의 예매 상세(예매번호, 일시, 장소, 매수, 좌석, 금액, 입장 QR 코드)로 봅니다. '좌석 보기'로 배치도에서 내 좌석을 확인합니다.
- **예매 취소(R9)**: 공연 시작 20분 전까지 예매 단위로 취소하고 그 예매의 금액을 토스 결제 취소로 환불받습니다. 같은 예매에 취소가 동시에 여러 번 와도 환불은 한 번입니다.
  취소한 좌석은 곧바로 다른 관객이 고를 수 있습니다.
- **좌석 골라 선물하기(R10)**: 공연 시작 전까지 예매의 좌석을 1석부터 모두까지 골라 다른 회원에게 닉네임으로 선물합니다. 일부를 고르면 예매를 나눠, 고른 좌석은 받는 사람의 새 예매(새 예매번호)가 되고
  나머지는 내 예매로 남습니다. 받는 사람이 그 공연에서 4석을 넘게 되면 선물할 수 없고, 받은 예매를 취소하면 그 예매의 금액만 결제한 사람에게 환불됩니다(토스 일부 취소).
- **입장 QR 코드(R14)**: 예매마다 서버가 만든 맞히기 어려운 무작위 값의 QR 코드가 하나 있습니다. 예매번호·닉네임은 담지 않습니다.
  예매를 나누거나 통째로 선물하면 새 QR 코드로 바뀌고, 예전 QR 코드로는 입장할 수 없습니다.
- **직원 입장 처리(R15)**: 직원이 맡은 공연장의 오늘 회차를 고르고 휴대폰 뒤 카메라로 QR 코드를 읽거나 예매번호를 쳐서 입장을 기록합니다.
  진짜 표인지, 예전 QR 코드인지, 취소한 예매인지, 그 회차의 표인지, 이미 입장했는지를 보고 거절하면 이유를 알려 줍니다. 같은 표를 동시에 찍어도 한 번만 입장합니다.
  입장한 예매는 취소·선물할 수 없습니다.

## 알려진 제한 사항

- **배포할 때 잠깐 끊긴다**: 무중단 배포를 하지 않습니다([결정 0760](docs/decisions/0760-no-zero-downtime-roadmap-3-adopted.md)). 배포할 때 백엔드가 바뀌면 15초 남짓 API가 끊기고, 웹이 바뀌면 화면이 잠깐 열리지 않습니다.
  배포는 main 병합 때만 일어납니다([`docs/deploy.md`](docs/deploy.md)).
- **직원 화면의 QR 코드 읽기 결함**: QR 코드 읽기 라이브러리(`@zxing/browser`)가 일부 입장 코드를 풀지 못합니다. 화면과 같은 그리기·읽기로 무작위 코드를 풀어 보면
  카메라에 크게 잡힐 때 약 3.5~4%, 작게 잡힐 때 0.2~1.5%가 풀리지 않고, 약 4,000개 중 1개는 어느 크기로도 풀리지 않습니다. 실제 휴대폰 카메라에서 같은 비율로 나는지는 모릅니다.
  읽히지 않는 표는 예매번호로 입장 처리할 수 있습니다([결정 0733](docs/decisions/0733-qr-read-defect-after-release-4-adopted.md)).
- **휴대폰 확인은 Android · Chrome만**: 직원 화면의 카메라 입장 처리는 사람이 스테이징 서버에서 Android 휴대폰의 Chrome으로만 확인했습니다. iPhone(Safari)에서는 확인하지 않았습니다.
- **토스 테스트 모드**: 결제는 토스페이먼츠 테스트 키로만 합니다. 서버는 테스트 키(`test_`로 시작)가 아니면 시작하지 않으므로 실제 결제는 일어나지 않습니다.
  테스트 모드에서 카드 결제의 일부 취소(나눠 선물한 예매의 취소)는 확인하지 못했고, 간편결제의 일부 취소만 확인했습니다([결정 0692](docs/decisions/0692-staging-partial-cancel-result-adopted.md)).
- **범위 밖 기능**: 실제 돈이 오가는 결제, 공연 등록, 관리자 화면(직원의 입장 처리 화면만 예외)은 만들지 않았습니다. 공연은 서버가 정해진 시연 일정(작품 4개, 공연장 4곳, 공연장마다 하루 두 회차, 내일부터 7일)으로 매일 채웁니다.
- **시연 계정을 함께 씀**: 운영의 시연 계정은 공개 계정이라 다른 사람이 같은 계정으로 예매·취소할 수 있습니다. 4석 한도에 막히면 다른 계정을 쓰세요.

## 로컬에서 실행

### 준비물과 버전

| 도구 | 버전 | 쓰는 곳 |
|---|---|---|
| JDK | 17 이상(Gradle 실행용) | 백엔드는 Java 21 툴체인으로 빌드합니다. Java 21이 없으면 Gradle이 내려받습니다 |
| Gradle | 9.9.2(래퍼 `backend/gradlew`가 받음) | 백엔드 빌드·테스트 |
| Node.js(npm 포함) | 24.16.0(루트 `.nvmrc`). nvm을 쓰면 저장소 루트에서 `nvm use` | 프론트엔드, E2E |
| Docker(Compose 포함) | Docker Desktop 등 | 개발 DB·Redis, 통합 테스트, E2E, 부하 검사 |

주요 라이브러리: 백엔드 Spring Boot 4.2.0, PostgreSQL 17, Redis 8.10.3, Flyway. 프론트엔드 React 19, React Router 8, Vite 8, TypeScript 6.
테스트는 JUnit·Testcontainers(백엔드), Vitest·React Testing Library·MSW(프론트엔드), Playwright 1.65(E2E), k6 v2.4.0(부하), PIT 1.30.2(뮤테이션)입니다.
정확한 판은 `backend/build.gradle`, `frontend/package.json`, `e2e/package.json`, `load/run.sh`에 있습니다.

포트 5432(DB), 6379(Redis), 8080(백엔드), 5173(프론트엔드)을 씁니다.

### 1. 내려받고 DB와 Redis 띄우기

```bash
git clone https://github.com/Rasit-NP/curtain-call.git
cd curtain-call
docker compose up -d --wait db redis
```

PostgreSQL 17이 `127.0.0.1:5432`에, 대기열 저장소 Redis가 `127.0.0.1:6379`에 뜹니다([`compose.yaml`](compose.yaml)).

### 2. 백엔드

```bash
cd backend
./gradlew bootRun
```

`http://localhost:8080`에 `local` 프로필로 뜹니다. 처음 뜰 때 Flyway가 테이블을 만들고 시드(계정, 공연장 4곳, 작품 4개)를 넣은 뒤, 공연 주기 생성이 내일부터 7일 동안 공연장마다 하루 두 회차(56개)를 만듭니다.
그 뒤로는 서버가 매일 앞으로의 공연을 채웁니다.

### 3. 프론트엔드

새 터미널을 열고 저장소 루트에서 실행합니다.

```bash
cd frontend
npm ci
npm run dev
```

### 4. 접속

`http://localhost:5173`을 엽니다. 개발 서버가 `/api` 요청을 백엔드(8080)로 넘깁니다. 로컬 시드 계정은 다음과 같습니다(운영의 `demo1`~`demo5`와 다릅니다).

| 아이디 / 비밀번호 | 닉네임 | 용도 |
|---|---|---|
| `demo` / `demo1234` | 시연관객 | 시연 |
| `e2e-user1` / `e2e-pass1`, `e2e-user2` / `e2e-pass2` | E2E관객1, E2E관객2 | E2E 계정. 로컬에서 실시간 반영·대기열·선물을 혼자 확인할 때 두 번째·세 번째 계정으로 씁니다 |
| `staff.demo` / `staff1234` | 입장 직원 | 직원(모든 공연장) |

- **결제는 가짜 토스**입니다. 로컬은 토스를 부르지 않고, '결제하기'를 누르면 진짜 결제창 대신 '가짜 결제창'이 뜹니다. '승인'을 누르면 예매가 완료되고, '카드 거절'·'결제 취소'로 실패 흐름을 볼 수 있습니다.
- **입장 처리**는 공연 당일에만 됩니다. 새로 만든 DB에는 내일부터의 공연만 있으므로, 로컬에서는 DB를 만든 다음 날부터 그날 공연으로 해 볼 수 있습니다.
  PC 브라우저의 카메라 대신 예매번호 칸으로 입장 처리할 수 있습니다.

### 환경변수

로컬 실행에는 환경변수가 필요 없습니다. `local` 프로필이 DB·Redis 접속 정보와 JWT 서명 키를 개발 전용 값으로 갖고 있고([`backend/src/main/resources/application.yml`](backend/src/main/resources/application.yml),
실제 비밀값이 아닙니다), 결제는 키가 없는 가짜 토스입니다. 프론트엔드도 환경변수가 없습니다(백엔드 주소를 바꿀 때만 `CURTAINCALL_API_TARGET`).

운영·스테이징 서버(`prod` 프로필)는 값을 환경변수로만 받습니다. 이름과 설명은 [`.env.example`](.env.example)에 있고 값은 저장소에 두지 않습니다.

```bash
# .env.example 1부: 백엔드 이미지(prod 프로필)가 받는 값. 없으면 시작하지 않는다.
DB_URL=            # jdbc:postgresql://<호스트>:5432/<DB 이름>
DB_USERNAME=
DB_PASSWORD=
JWT_SECRET=        # HS256 서명 키, 32바이트 이상
TOSS_CLIENT_KEY=   # 토스 테스트 키(test_ck_로 시작해야 함)
TOSS_SECRET_KEY=   # 토스 테스트 키(test_sk_로 시작해야 함)
# 2부: 배포 서버의 .env. CURTAINCALL_DOMAIN(공개 도메인), CURTAINCALL_ENVIRONMENT(production 또는 staging)
```

서버를 처음 준비하는 법(서버 준비 스크립트가 DB 비밀번호와 JWT 키를 서버 안에서 만듦, 토스 키는 사람이 넣음)은 [`docs/deploy.md`](docs/deploy.md)에 있습니다.

### 데이터 준비와 초기화

- 데이터 준비는 따로 할 것이 없습니다. 백엔드가 뜰 때 Flyway가 스키마 마이그레이션(`backend/src/main/resources/db/migration`)과 로컬 시드(`db/seed`)를 넣고 공연을 만듭니다.
- DB와 대기열 데이터는 Docker 볼륨에 남아, 다시 띄우면 그대로 있습니다.
- 처음 상태로 되돌리려면 백엔드를 끄고 저장소 루트에서 볼륨까지 지운 뒤 다시 띄웁니다.

  ```bash
  docker compose down -v
  docker compose up -d --wait db redis
  ```

  다음 `./gradlew bootRun`이 빈 DB에 테이블·시드·공연을 다시 넣습니다.

### 종료

두 터미널에서 `Ctrl+C`로 백엔드와 프론트엔드를 끄고, 저장소 루트에서 `docker compose down`을 실행합니다(볼륨은 남습니다).

## 테스트와 검증

### 검증 명령

모든 검증은 [`scripts/verify.sh`](scripts/verify.sh) 하나로 합니다. 저장소 루트에서 실행하고, 통합 테스트·E2E·부하 검사에는 Docker가 떠 있어야 합니다.

```bash
./scripts/verify.sh quick      # 백엔드 단위 테스트 + 프론트엔드 테스트(작업 중 수시로)
./scripts/verify.sh backend    # 백엔드: 단위 → 통합·동시성(Testcontainers PostgreSQL·Redis) → 빌드
./scripts/verify.sh frontend   # 프론트엔드: 타입 검사 → 린트 → 테스트 → 빌드
./scripts/verify.sh e2e        # E2E(Playwright, 시나리오 1~16)
./scripts/verify.sh load       # 부하 검사(k6): R1·R5·R8·R9·R10·R12·R13·R15 동시 요청의 정확성
./scripts/verify.sh harness    # 검증 스크립트·훅·배포 스크립트 자체 테스트
./scripts/verify.sh            # 전체: harness → backend → frontend → e2e → load (PR 전에 반드시 통과)
./scripts/verify.sh mutation   # 뮤테이션 테스트(PIT, 30분 남짓, 수동)
./scripts/verify.sh load-full  # k6 전체 측정(약 3분 30초, 수동)
./scripts/verify.sh load-queue # k6 대기열 효과 측정(몇 분, 수동)
```

- E2E와 부하 검사는 실행마다 빈 포트에 이 체크아웃의 백엔드(E2E는 프론트엔드도)와 임시 DB·Redis를 새로 띄우고 끝나면 내립니다. 위에서 띄운 앱과 개발 DB는 쓰지 않습니다.
  처음 실행하면 npm 의존성과 Playwright의 Chromium, k6를 받습니다.
- 단계별 로그는 `.verify-logs/`에 남고, 실패하면 출력 끝에 실패 요약, 첫 오류로 보이는 줄, 로그 끝부분, 리포트 위치가 나옵니다.
- 한국 시간 23:49~23:59에 E2E·부하 검사를 시작하면 입장 처리 시험 회차(그날 23:59)를 쓰지 않고 다음 날까지 기다려, 가장 오래 10분 남짓 더 걸립니다.
- 테스트 하나만 돌리는 명령은 `backend/CLAUDE.md`, `frontend/CLAUDE.md`, `e2e/CLAUDE.md`에 있습니다.

### 요구사항별 테스트 대응표

[`docs/test-matrix.md`](docs/test-matrix.md)에 규칙(R1~R15)마다 정상·실패·경계값·동시성 테스트가 어느 계층(백엔드 단위·통합, 프론트엔드, E2E, k6)의 어느 파일에 있는지 모았습니다.
규칙 밖의 명세 동작(화면 문구, 360px 반응형, 운영 이미지 등)과 E2E 시나리오 16개의 대응도 같은 문서에 있습니다.

- 테스트 이름은 규칙 번호로 시작합니다. 예: `R3: 만료 시각 1초 전에는 다른 사용자가 선점할 수 없다`.
- 시각은 주입한 시계로만 얻어 경계값(만료 시각, 취소 마감, 입장 가능 시간)을 고정해 시험합니다. 통합·동시성 테스트는 인메모리 DB가 아니라 운영과 같은 PostgreSQL·Redis 컨테이너에서 돌립니다.
- 규칙 테스트는 구현의 해당 부분을 잠시 되돌렸을 때 실패하는지 확인한 뒤 PR을 만듭니다(PR 본문의 '되돌림 확인').

### 커버리지와 뮤테이션 테스트

**커버리지**: 전체 검증(`./scripts/verify.sh`, `verify.sh backend`·`frontend`)이 리포트를 만듭니다. 아래 값은 README를 고칠 때(2026-12-08) develop `ab1a7f5` 코드의 전체 검증에서 읽었습니다(이 Mac).

| 영역 | 도구 | 줄 | 분기 | 리포트 |
|---|---|---|---|---|
| 백엔드 | JaCoCo(단위 + 통합 테스트를 합침) | 96.7%(2,298 / 2,377) | 93.1%(773 / 830) | `backend/build/reports/jacoco/test/html/index.html`, XML `jacocoTestReport.xml` |
| 프론트엔드 | Vitest v8 | 97.6%(1,576 / 1,615) | 93.3%(1,155 / 1,238) | `frontend/coverage/index.html` |

- **최소 수치(기준)는 두지 않습니다.** 줄을 지나갔는지보다 테스트가 결과를 확인하는지를 보려고, 규칙 코드는 아래 뮤테이션 테스트로 테스트의 결함 탐지력을 잽니다. 커버리지는 빠진 곳을 찾는 참고로만 씁니다.
- **측정 범위와 제외**
  - 백엔드: `backend/src/main/java`의 모든 클래스(E2E 지원 API 포함). 빼는 클래스는 없습니다. SQL 마이그레이션·시드, 대기열의 Redis Lua 스크립트(`queue.lua`)는 Java 코드가 아니라 들어가지 않고 통합 테스트가 봅니다.
    E2E 실행용 소스(`backend/src/e2eRun`)는 테스트 도구라 들어가지 않습니다.
  - 프론트엔드: `frontend/vite.config.ts`의 `include`(`src/**/*.{ts,tsx}`)에서 테스트 도우미(`src/test/**`), 진입점(`src/main.tsx`), 타입 선언(`*.d.ts`), 테스트 파일을 뺍니다.
  - E2E(Playwright)와 부하 검사(k6)는 실제 서버를 HTTP로 부르므로 커버리지에 들어가지 않습니다.

**뮤테이션 테스트(PIT)**

- **범위**: R1~R15를 판정하거나 규칙의 오류 코드를 내는 백엔드 클래스 35개(선점·결제·취소·선물·좌석 알림·대기열·입장 처리 등). 단위 테스트와 통합 테스트(Testcontainers)를 모두 씁니다.
  점수가 93% 미만이면 실패합니다. 지금 점수는 98%(변이 817개 중 803개 감지)입니다([`docs/mutation-testing.md`](docs/mutation-testing.md)).
- **제외와 그 이유**
  - 프론트엔드: PIT는 Java 도구입니다. 화면의 규칙 처리는 프론트엔드 테스트와 E2E, 그리고 규칙 테스트의 되돌림 확인으로 봅니다.
  - 규칙을 판정하지 않는 백엔드 코드(조회 응답 조립, 설정, DTO, 로그 가리기 등): 대상을 고른 이유와 뺀 클래스는 결정 [0201](docs/decisions/0201-pit-target-classes.md)·[0453](docs/decisions/0453-pit-targets-r11.md)·[0712](docs/decisions/0712-check-in-tests-and-pit-targets.md) 등에 있습니다.
  - SQL(입장 코드 기본값, 마이그레이션)과 스프링이 시작할 때만 도는 코드(보안 설정): PIT가 바꾸지 못해 통합 테스트와 손으로 넣은 변이로 확인했습니다.
  - 실행 시간(30분 남짓) 때문에 PR CI에는 넣지 않고, 측정 대상 클래스를 바꾼 PR이 수동으로 돌려 PR 본문에 적습니다.

### 검증하지 않은 영역

- 실제 토스 결제창의 화면과 동작: 자동 검증은 가짜 토스와 가짜 결제창으로 하고, 진짜 결제창은 사람이 스테이징에서 몇 번 확인했습니다. 카드 결제의 일부 취소는 테스트 모드에서 확인하지 못했습니다.
- 실제 휴대폰 카메라의 QR 코드 읽기: E2E는 관객 화면이 그린 QR 코드 그림을 가짜 카메라 영상으로 넣어 실제 읽기 라이브러리로 읽습니다. 실제 카메라는 사람이 Android · Chrome에서만 확인했습니다.
- iPhone(Safari)과 다른 브라우저: E2E는 Chromium만 씁니다.
- 운영 서버의 부하: 부하 측정은 임시 환경(CI 러너, 이 Mac)과 스테이징 서버에서만 했고 운영 서버에는 부하를 걸지 않습니다. 지연 시간은 기록만 하고 판정하지 않습니다.
- 백엔드를 여러 대 띄운 구성: 좌석 알림 연결 한도는 백엔드 한 대 기준이고, 운영도 한 대입니다.

### CI

- 설정 위치: [`.github/workflows/ci.yml`](.github/workflows/ci.yml)(PR), [`.github/workflows/cd.yml`](.github/workflows/cd.yml)(develop·main push). 두 워크플로 모두 도구 설치와 캐시만 두고 `verify.sh`를 부릅니다.
- **CI**: PR을 열거나 커밋을 올릴 때마다 잡 `verify`가 전체 검증을 돌립니다(바꾼 파일이 모두 `docs/` 아래면 harness만). develop과 main은 `verify`를 통과해야 병합할 수 있습니다(GitHub 규칙).
- **CD**: develop push마다 `verify` 뒤 `deploy-staging`이 스테이징 서버에, main push마다 `verify` 뒤 `deploy`가 운영 서버에 배포합니다.
- 결과 보는 법
  - GitHub의 [Actions 화면](https://github.com/Rasit-NP/curtain-call/actions)에서 `CI`·`CD` 실행을 엽니다. 실행 화면의 요약(Job Summary)에 검증 요약과 실패 상세가 있습니다.
  - PR 화면 아래의 checks(`verify`), 또는 터미널에서 `gh pr checks <PR 번호>`, `gh run list --workflow CD --branch develop`, 실패하면 `gh run view <실행 id> --log-failed`.
  - 로그와 리포트(`.verify-logs/`, 테스트 리포트, Playwright 리포트·트레이스, 백엔드 로그)는 산출물로 7일 남습니다(`gh run download <실행 id>`).
- 수동 실행 워크플로: `Mutation`(뮤테이션 테스트), `Load`(k6 전체 측정, 대상은 임시 환경 또는 스테이징).

## 에이전트 개발 구조

### 사용한 에이전트와 도구

| 도구 | 버전 | 쓴 곳 |
|---|---|---|
| Claude Code(Anthropic) | 2.1.336(이 README를 쓸 때의 메인 세션 기준. 그 전 세션들의 판은 기록하지 않았습니다) | 모든 구현·테스트·문서·리뷰 |
| 모델 | Opus 계열(이 README는 Claude Opus 5.5가 썼습니다. 세션마다의 정확한 판은 기록하지 않았습니다) | |
| Orca | 1.4.287 | 로드맵 3의 Issue 세션: Issue마다 Orca의 git 워크트리 세션을 띄우고, 세션 간 메시지(리뷰 요청·답)는 Orca orchestration 명령으로 주고받음 |
| Claude Code 데스크톱 앱의 워크트리 세션 | 판은 기록하지 않음 | 로드맵 1·2의 Issue 세션(`.claude/worktrees/` 아래 워크트리, [진행 기록 0029](docs/history/0029-agent-workflow-rules.md)) |
| GitHub CLI(`gh`) | | Issue·PR·코멘트·CI 결과 확인 |
| Claude Code 서브에이전트 | | 명세를 규칙과 대조하는 독립 리뷰, 웹 문서 읽기 등 |

### 작업 지침 파일과 훅

- [`CLAUDE.md`](CLAUDE.md)(루트): 도메인 용어, 비즈니스 규칙 R1~R15, 오류 코드 표, 검증 명령, 작업 흐름(Issue → 브랜치 → 실패하는 테스트 먼저 → PR), 정책 결정을 사람에게 묻는 기준,
  실패 처리(같은 실패는 3번까지), 문서화, 금지 사항, 리뷰 강도, 완료 조건, 사람에게 넘기는 조건.
- 영역별 지침: [`backend/CLAUDE.md`](backend/CLAUDE.md), [`frontend/CLAUDE.md`](frontend/CLAUDE.md), [`e2e/CLAUDE.md`](e2e/CLAUDE.md), [`load/CLAUDE.md`](load/CLAUDE.md). 그 폴더에서 일하기 전에 먼저 읽습니다.
- 훅([`.claude/settings.json`](.claude/settings.json))
  - Stop 훅 [`.claude/hooks/stop-verify.sh`](.claude/hooks/stop-verify.sh): 에이전트가 작업을 끝내려 하면 `verify.sh quick`을 돌리고, 실패하면 한 번 막아 고치게 합니다.
  - PreToolUse 훅 [`.claude/hooks/guard-main-checkout.sh`](.claude/hooks/guard-main-checkout.sh): `Edit`·`Write`로 메인 체크아웃(원래 저장소 폴더)의 파일을 고치려 하면 막아, Issue 세션이 자기 워크트리에서만 일하게 합니다.
- 검증 하네스 [`scripts/verify.sh`](scripts/verify.sh)와 그 자체 테스트 [`scripts/harness.test.sh`](scripts/harness.test.sh): 검증 단일 진입점, 실패 요약, 워크플로·배포 스크립트·문서 목차 검사.
- 기록: [`docs/decisions/`](docs/decisions/README.md)(결정 하나에 파일 하나, 결정한 사람을 적음), [`docs/history/`](docs/history/README.md)(Issue마다 진행 기록), [`docs/agent-log.md`](docs/agent-log.md)(결함 한 줄씩).

### Issue에서 PR까지

1. **Issue(사람 승인)**: 메인 세션이 로드맵에서 지금 단계의 Issue 본문 초안(관련 규칙, 이미 정한 정책, 아직 정하지 않은 정책, 완료 조건)을 쓰고, 사람이 승인하면 등록합니다.
2. **세션**: Issue마다 별도 세션을 git 워크트리에서 띄웁니다. 브랜치는 develop에서 `<type>/<이슈번호>-<설명>`으로 가릅니다.
3. **정책 질문**: 화면 흐름·문구·API 계약·보안처럼 바깥에서 보이는 결정은 구현 전에 선택지·추천·근거를 붙여 사람에게 묻고, 답을 받기 전에는 그 부분을 만들지 않습니다.
4. **구현**: 완료 조건마다 실패하는 테스트를 먼저 쓰고 실패를 본 뒤 구현합니다. 규칙 테스트는 구현을 잠시 되돌려 실패하는지 확인합니다. 결정은 그때그때 `docs/decisions/`에 남깁니다.
5. **검증**: 작업 중 `verify.sh quick`, PR 전에 `verify.sh` 전체를 통과시킵니다.
6. **메인 세션 리뷰**: Issue 세션이 브랜치를 push하고 메인 세션에 리뷰를 요청하면, 메인 세션이 Claude Code의 `/code-review`로 PR 위험도에 맞는 강도(규칙 코드 `high`, 일반 기능 `medium`, 문서 `low`)로 리뷰합니다.
   지적을 모두 고치고 다시 검증한 뒤, 메인 세션이 '병합 준비됨'이라고 답해야 PR을 만듭니다.
7. **PR과 CI**: 템플릿([`.github/pull_request_template.md`](.github/pull_request_template.md))에 검증 결과, 실패와 수정 이력, 새 테스트가 잡는 결함을 채워 develop으로 PR을 만들고 CI `verify`를 확인합니다.
8. **병합(사람)**: 사람이 병합합니다. 에이전트는 develop·main에 직접 커밋하거나 푸시하지 않습니다.

### 자동화의 시작 조건과 재시도 제한

| 자동화 | 시작 조건 | 재시도·중복 방지 |
|---|---|---|
| Stop 훅(`verify.sh quick`) | 에이전트가 턴을 끝내려 할 때 | 실패하면 한 번 막고, 같은 턴에서는 다시 막지 않고 경고만 남깁니다(끝없이 막지 않게). 그때까지 못 고치면 에이전트가 직접 보고합니다 |
| 실패 처리(루트 `CLAUDE.md`) | 테스트·검증·CI가 실패할 때 | 실패 요약 → 원인 가설 한 문장 → 가장 작은 재현 → 고친 뒤 실패한 테스트 → quick → 영역 전체. **같은 실패는 3번까지** 고치고, 그래도 안 되면 멈추고 Issue에 코멘트와 `needs-human` 라벨 |
| CI `verify` | PR 열기·새 커밋(대상 브랜치와 관계없이) | 같은 PR에 새 커밋이 오면 이전 실행을 취소합니다. 단계 시간 제한 25분, 잡 30분 |
| CD `verify` → `deploy-staging` / `deploy` | develop push / main push | 같은 커밋의 `verify`를 통과해야 배포. 배포 뒤 서버 상태 확인이 실패하면 직전 배포로 되돌리고 잡이 실패합니다 |
| 메인 체크아웃 보호 훅 | 메인 체크아웃 파일을 `Edit`·`Write`로 고치려 할 때 | 막고 이유를 알림 |

### 사람의 개입 지점

- **정책 결정**: 화면 흐름·문구·API 계약·인증·보안, 명세가 맡긴 값, 규칙이 모호하거나 충돌할 때. 사람이 정한 결정은 `채택`, 에이전트가 정한 결정은 `에이전트 결정`으로 기록합니다.
- **Issue 승인**: 에이전트는 사람이 본문 초안을 승인한 Issue만 등록합니다.
- **병합과 릴리스**: PR 병합은 사람이 합니다. develop → main 릴리스 PR과 급한 수정 뒤 main을 develop에 합치는 PR은 사람이 만들거나 사람의 지시로 메인 세션이 만들고(릴리스 4의 #183), 병합은 사람이 합니다.
- **휴대폰과 실제 결제창 확인**: 스테이징에서 휴대폰 카메라 입장 처리(Android · Chrome), 토스 테스트 결제·일부 취소를 사람이 절차서대로 해 보고 결과를 알렸습니다.
- **서버·비밀값·외부 계정**: Lightsail 서버, DNS, GitHub 환경의 비밀값, 토스 테스트 키는 사람이 준비합니다([`docs/deploy.md`](docs/deploy.md)).
- **인계 조건**: 같은 실패를 3번 고쳐도 안 될 때, 테스트를 지우거나 기대값을 바꿔야만 통과할 것 같을 때, 병합된 마이그레이션을 바꿔야 할 때 등은 에이전트가 멈추고 사람에게 넘깁니다.

### 외부 스킬

실제로 쓴 스킬만 적습니다. 저장소에 스킬 파일을 두지 않았고, 어떤 스킬도 고치지 않았습니다.

| 스킬 | 출처 | 버전 | 쓴 곳 | 수정 |
|---|---|---|---|---|
| `/code-review` | Claude Code에 들어 있는 스킬 | Claude Code 판을 따름(README를 고칠 때 2.1.336) | PR 전 리뷰(강도 `low`·`medium`·`high`) | 없음 |
| `orca-cli`, `orchestration` | Orca가 설치하는 스킬. 실행 중인 Orca 실행 파일에서 그 판에 맞는 안내를 읽음 | Orca 1.4.287 | 로드맵 3의 세션 간 메시지(리뷰 요청·답, 질문) | 없음 |

### 오픈소스와 직접 만든 범위

- 코드는 이 저장소에서 에이전트가 새로 썼고, 다른 프로젝트의 코드를 옮겨 오지 않았습니다. 쓴 라이브러리는 `backend/build.gradle`, `frontend/package.json`, `e2e/package.json`에 있습니다.
  새 라이브러리마다 이유를 PR 본문과 결정 기록에 적었습니다(예: QR 코드 그리기 `qrcode.react`, 읽기 `@zxing/browser`, [결정 0720](docs/decisions/0720-qr-libraries.md)).
- 글꼴은 npm `pretendard`(SIL OFL)를 번들에 넣었고, 작품 포스터 SVG는 에이전트가 도형으로 그렸습니다([결정 0286](docs/decisions/0286-poster-files-impl.md)).

## 개발 과정과 검증 결과

### 로드맵

세 로드맵을 GitHub Issue로 관리했습니다. 각 단계는 명세 Issue → 백엔드 → 프론트엔드 → E2E Issue로 나눴고, Issue 하나에 진행 기록 하나가 있습니다([`docs/history/`](docs/history/README.md)).

| 로드맵 | 내용 |
|---|---|
| 로드맵 1 [#13](https://github.com/Rasit-NP/curtain-call/issues/13) | MVP(R1~R6): 검증 하네스, 명세와 대응표, 인증, 선점, 결제, 멱등 키, E2E |
| 로드맵 2 [#64](https://github.com/Rasit-NP/curtain-call/issues/64) | CI, 뮤테이션 테스트, 배포(Lightsail), 시작한 공연(R7), 회원가입(R8), 화면 개편, k6 부하 테스트, 예매 취소(R9), 선물(R10), 좌석 실시간 반영(R11) |
| 로드맵 3 [#140](https://github.com/Rasit-NP/curtain-call/issues/140) | develop 브랜치와 스테이징 서버, 토스 결제(테스트 모드), 대기열(R12·R13), 좌석 골라 선물하기, 입장 QR 코드와 직원 입장 처리(R14·R15), README. 무중단 배포 단계는 하지 않기로 했습니다([결정 0760](docs/decisions/0760-no-zero-downtime-roadmap-3-adopted.md)) |

로드맵 3의 기능별 Issue·PR: 토스 결제 [#145](https://github.com/Rasit-NP/curtain-call/issues/145)·[#147](https://github.com/Rasit-NP/curtain-call/issues/147)·[#148](https://github.com/Rasit-NP/curtain-call/issues/148)·[#150](https://github.com/Rasit-NP/curtain-call/issues/150)
(릴리스 [#152](https://github.com/Rasit-NP/curtain-call/pull/152)), 대기열 [#153](https://github.com/Rasit-NP/curtain-call/issues/153)·[#155](https://github.com/Rasit-NP/curtain-call/issues/155)·[#156](https://github.com/Rasit-NP/curtain-call/issues/156)·[#159](https://github.com/Rasit-NP/curtain-call/issues/159)
(릴리스 [#163](https://github.com/Rasit-NP/curtain-call/pull/163)), 좌석 골라 선물하기 [#164](https://github.com/Rasit-NP/curtain-call/issues/164)·[#166](https://github.com/Rasit-NP/curtain-call/issues/166)·[#167](https://github.com/Rasit-NP/curtain-call/issues/167)·[#170](https://github.com/Rasit-NP/curtain-call/issues/170)
(릴리스 [#172](https://github.com/Rasit-NP/curtain-call/pull/172)), 입장 QR 코드 [#173](https://github.com/Rasit-NP/curtain-call/issues/173)·[#175](https://github.com/Rasit-NP/curtain-call/issues/175)·[#176](https://github.com/Rasit-NP/curtain-call/issues/176)·[#179](https://github.com/Rasit-NP/curtain-call/issues/179)·[#181](https://github.com/Rasit-NP/curtain-call/issues/181)
(릴리스 [#183](https://github.com/Rasit-NP/curtain-call/pull/183)), README [#184](https://github.com/Rasit-NP/curtain-call/issues/184)·[#188](https://github.com/Rasit-NP/curtain-call/issues/188)과 로드맵 밖의 매일 23:55 회차 [#186](https://github.com/Rasit-NP/curtain-call/issues/186)(릴리스 [#190](https://github.com/Rasit-NP/curtain-call/pull/190)). 릴리스 PR 본문마다 운영에서 바뀐 것, 검증 결과, 알려진 문제가 있습니다.

### 브랜치와 배포 흐름(로드맵 3부터)

```
feature 브랜치 ──PR(CI verify)──▶ develop ──push(CD verify → deploy-staging)──▶ 스테이징 서버
                                     │
                              릴리스 PR(사람, 병합 커밋)
                                     ▼
                                   main ──push(CD verify → deploy)──▶ 운영 서버(curtain-call.cloud)
급한 수정: main에서 가름 → main으로 PR → 배포 뒤 main을 develop에 합침(사람)
```

- 기본 브랜치는 develop입니다. 기능 PR은 develop으로 보내고, 병합되면 CD가 전체 검증 뒤 스테이징 서버에 배포합니다. 사람이 스테이징에서 휴대폰·결제를 확인합니다.
- 큰 기능 하나가 develop에서 끝나면 사람이 develop → main 릴리스 PR을 병합 커밋으로 병합하고, CD가 전체 검증 뒤 운영에 배포합니다. 릴리스 전에 develop의 마지막 스테이징 배포가 성공했는지 봅니다.
- 급한 수정은 main에서 갈라 main으로 보내고, 배포된 뒤 사람이 main을 develop에 합칩니다. 급한 수정에는 DB 마이그레이션을 넣지 않습니다.
- 자세한 것은 [`docs/deploy.md`](docs/deploy.md)와 루트 `CLAUDE.md` '릴리스와 급한 수정'에 있습니다.

### 결함을 찾아 고친 사례

에이전트가 테스트·검증·리뷰 결과에서 결함을 찾아 고친 사례 100여 건이 [`docs/agent-log.md`](docs/agent-log.md)에 한 줄씩 있고, 경위는 Issue마다의 진행 기록에 있습니다. 그중 다섯입니다.

| 결함 | 찾은 경위 | 고친 것 |
|---|---|---|
| 명세의 결제 검사 순서대로 만들면, 같은 멱등 키로 동시에 온 결제가 저장 전 확인을 지나쳐 404를 받는다(R5 위반) | 구현 전에 서브에이전트가 명세를 규칙과 대조한 독립 리뷰 | 같은 키 요청을 먼저 잡고 기다린 뒤 저장된 응답을 확인하도록 명세를 고침([#4](https://github.com/Rasit-NP/curtain-call/pull/4)) |
| 토스 결제 취소의 멱등 키가 결제마다 하나라, 토스가 한 번 거절하면 다시 취소해도 처음 거절이 되풀이돼 '거절되면 다시 취소할 수 있다'를 지킬 수 없다(명세 단계의 설계 결함) | 토스의 멱등 동작을 그대로 흉내 낸 가짜 토스로 기존 R9 테스트를 돌리자 두 번째 취소도 402로 실패 | 결제 행에 거절 횟수를 두고 거절 뒤에는 새 멱등 키로 다시 취소([#149](https://github.com/Rasit-NP/curtain-call/pull/149)) |
| 운영 시연 직원 계정을 반복 마이그레이션으로 넣어, 배포가 실패해 직전 판으로 되돌리면 직전 판이 Flyway 검증에 실패해 뜨지 못한다(자동 되돌리기도 실패) | 되돌리기 동작을 문서에 쓰기 전에 직전 판의 Flyway를 새 판이 마이그레이션한 DB에 돌려 봄 | 버전 마이그레이션(V15.1)으로 바꾸고, 직전 판의 Flyway를 돌려 보는 테스트를 더함([#177](https://github.com/Rasit-NP/curtain-call/pull/177)) |
| 운영 웹 서버(Caddy)가 좌석 알림(SSE) 응답까지 압축한다. 명세는 실시간 알림이 압축기의 버퍼에 기대지 않도록 '압축하지 않음'을 정했다 | 운영 이미지 확인 스크립트에 먼저 더한 검사 'Content-Encoding 없음'이 `zstd`로 실패 | 압축할 응답 종류를 직접 적어 좌석 알림을 빼고, 다른 파일은 여전히 압축되는지도 검사에 더함([#123](https://github.com/Rasit-NP/curtain-call/pull/123)) |
| macOS 기본 bash 3.2가 UTF-8 로캘에서 `"$deployed가"`의 한글을 변수 이름으로 읽어 배포 스크립트가 멈춘다. 에이전트 셸(C 로캘)에서는 드러나지 않는다 | 사람의 터미널과 같은 UTF-8 로캘로 하네스를 돌리자 실패. 다른 스크립트에서 같은 실수가 다시 나옴 | 변수를 `${이름}`으로 감싸고, 같은 실수가 다시 들어오면 하네스가 실패하도록 검사를 더함([#78](https://github.com/Rasit-NP/curtain-call/pull/78), [#80](https://github.com/Rasit-NP/curtain-call/pull/80)) |

### 같은 환경을 작은 작업에 적용한 사례

릴리스 4 전 스테이징 휴대폰 확인에서, 직원 화면의 '다음 표 찍기'를 누르면 휴대폰 키패드가 떠 카메라 화면을 가리는 불편이 나왔습니다(사람이 Android · Chrome에서 발견).
작은 프론트엔드 수정이지만 같은 흐름으로 처리했습니다: Issue [#181](https://github.com/Rasit-NP/curtain-call/issues/181) → 워크트리 세션 → 고치기 전 코드에서 실패하는 단위 테스트 5개와 E2E 시나리오 16의 초점 확인 →
구현 → `verify.sh` 전체 → 메인 세션 리뷰 → PR [#182](https://github.com/Rasit-NP/curtain-call/pull/182) → CI → 사람 병합 → 스테이징 자동 배포 → 사람이 휴대폰으로 다시 확인해 정상(카메라를 켠 채 '다음 표 찍기'를 누르면 키패드가 뜨지 않고, 끈 채 누르면 예매번호 칸에 키패드가 뜸)([진행 기록 0181](docs/history/0181-check-in-next-ticket-focus.md)).

### 측정 결과

| 측정 | 결과 | 보고서 |
|---|---|---|
| 뮤테이션 테스트(PIT): 규칙 코드의 테스트가 코드를 조금 바꾼 변이를 잡는 비율 | 점수 **98%**(규칙 코드 35개 클래스의 변이 817개 중 803개 감지, 기준 93%). 2026-12-07, CI 러너, [실행 47695571132](https://github.com/Rasit-NP/curtain-call/actions/runs/47695571132). 새로 살아남은 변이 없음 | [`docs/mutation-testing.md`](docs/mutation-testing.md) |
| PR 정확성 검사(k6, PR마다) | 실제 HTTP 서버에 같은 좌석·같은 결제·같은 아이디·같은 예매·같은 회차 줄 서기·같은 표 입장 처리 동시 요청(R1·R5·R8·R9·R10·R12·R13·R15)을 보내 라운드마다 결과와 DB 최종 상태를 판정 | [`docs/load-testing.md`](docs/load-testing.md) |
| 부하 테스트(k6 전체 측정) 정합성 | 5xx, 정해지지 않은 응답, 끝난 뒤 불일치(중복 판매, 4석 초과) **0건**. 인기 공연 101석이 2.6초 만에 매진되고 판매 좌석 수가 정확히 101석(2026-12-01, CI 러너). 토스 결제(12-02)·대기열(12-03) 뒤에도 같은 시나리오의 정합성 확인 통과 | [`docs/load-testing.md`](docs/load-testing.md) |
| 부하 테스트 처리량과 지연 시간(기록만) | CI 러너(4코어)에서 선점·해제 반복이 초당 약 750건까지 p95 6.0ms, 초당 약 1,290건에서 포화(p95 538ms). 포화해도 정합성은 그대로 | [`docs/load-testing.md`](docs/load-testing.md) |
| 대기열 효과(k6, 스테이징 서버) | 회차마다 60명이 1초 안에 줄을 서도 입장 인원 초과·같은 좌석 두 번 잡힘·5xx **0건**, 모두 줄 선 순서대로 입장. 입장 인원 2명 회차는 선점 거절 5%·선점 p95 43ms, 50명 회차는 거절 53%·p95 363ms(2026-12-03) | [`docs/load-testing.md`](docs/load-testing.md) '대기열 효과 측정' |

### CI 검증 결과

- README를 고칠 때(2026-12-08)의 develop(`ab1a7f5`) CD: `verify` 성공, `deploy-staging` 성공([실행 47994892261](https://github.com/Rasit-NP/curtain-call/actions/runs/47994892261)).
- 릴리스 5(PR [#190](https://github.com/Rasit-NP/curtain-call/pull/190))의 PR CI `verify` 통과(10분 21초, [실행 48053791853](https://github.com/Rasit-NP/curtain-call/actions/runs/48053791853)),
  main 병합(`e99dca2`) 뒤 CD `verify`·`deploy` 성공([실행 48056833010](https://github.com/Rasit-NP/curtain-call/actions/runs/48056833010)).
- 모든 PR의 CI 결과는 각 PR의 checks와 [Actions 화면](https://github.com/Rasit-NP/curtain-call/actions)에서 볼 수 있습니다.

## 문서 안내

| 문서 | 내용 |
|---|---|
| [`docs/spec.md`](docs/spec.md) | 명세: 도메인 모델, 동시성, API, 화면 동작 |
| [`docs/test-matrix.md`](docs/test-matrix.md) | 규칙(R1~R15)과 테스트 대응표 |
| [`docs/agent-log.md`](docs/agent-log.md) | 에이전트가 결함을 찾아 고친 기록 |
| [`docs/history/`](docs/history/README.md) | Issue마다의 진행 기록: 배경, 판단과 근거, 실패와 수정, 리뷰, 배운 점 |
| [`docs/decisions/`](docs/decisions/README.md) | 결정 하나에 파일 하나. 사람이 정한 것(`채택`)과 에이전트가 정한 것(`에이전트 결정`)을 나눠 적음 |
| [`docs/mutation-testing.md`](docs/mutation-testing.md), [`docs/load-testing.md`](docs/load-testing.md) | 뮤테이션 테스트와 부하 테스트 보고서 |
| [`docs/deploy.md`](docs/deploy.md) | 배포 구성, 사람이 할 일, 운영과 되돌리기, 스테이징 서버 |

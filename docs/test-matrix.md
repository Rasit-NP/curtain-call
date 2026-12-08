# 규칙-테스트 대응표

R1~R15(루트 `CLAUDE.md`)마다 정상·실패·경계값 테스트를 어느 계층에서 검증할지 정한다.
동작의 기준은 [`spec.md`](spec.md)이고, 괄호 안의 숫자는 그 문서의 절 번호다.

현황(2026-12-07): 백엔드 첫 설정(#5)에서 공통 오류 응답, 상태 확인, 테스트 기반 테스트를 썼다. 프론트엔드 첫 설정(#6)에서 공통 API 클라이언트·토큰 저장·안내 문구 테스트와 R6 토큰 첨부 테스트(프론트)를 썼다. 인증 단계에서 백엔드(#27)는 로그인 API·토큰 검증·401 AUTH_REQUIRED·계정 시드 테스트를, 프론트엔드(#28)는 로그인 화면·인증 가드(테스트용 화면)·401 AUTH_REQUIRED 공통 처리 테스트를 썼다. 조회 단계에서 백엔드(#35)는 공연 목록·상세 API(공개 경로 R6 포함), 공연장별 좌석 배치, 공연·좌석 시드 테스트를, 프론트엔드(#36)는 공연 목록·내 예매 화면, 공통 헤더와 로그아웃, 내 예매 화면의 실제 경로로 R6 가드 테스트를 썼다. 선점 단계에서 프론트엔드(#42)는 공연 상세·선점 API 함수, 좌석 선택 화면(격자 배치, 4석 선택, 선점 요청의 응답별 처리), 좌석 선택 화면의 실제 경로로 R1·R2·R6 프론트 테스트를 썼다. 백엔드(#41)는 선점 생성 API(R1·R2·R3·R6), 같은 좌석·같은 사용자 동시 요청, 선점 스키마, 공연 상세의 만료 반영 테스트를 썼다. 3단계 뒤 점검 수정에서 백엔드(#45)는 경로 long 값의 엄격한 해석(공연 상세, 모든 경로)과 공연 상세·선점 응답의 좌석 row 정렬 통합 테스트를 썼다. 선점 조회·해제 단계에서 백엔드(#51)는 선점 조회·해제 API(R2·R3·R6), 같은 선점의 동시 해제, 만료된 선점의 해제와 다른 사용자의 선점이 겹치는 경우, 선점·좌석의 해제 상태 전이 테스트를 썼다. 결제 화면 단계에서 프론트엔드(#52)는 선점 조회·해제·결제 API 함수, 결제·예매 확인 화면(표시, 결제 응답별 처리, 멱등 키, 떠날 때의 해제), 결제 화면의 실제 경로로 R3·R4·R5·R6 프론트 테스트를 썼고, 로드맵에서 넘겨받은 정책(떠난 뒤 온 선점·로그인 성공, code 없는 502·503·504, AUTH_REQUIRED 문구)을 테스트로 고정했다. 결제 단계에서 백엔드(#55)는 결제 API(R4, R5의 Idempotency-Key 헤더 검증, R6), 모의 결제, 내 예매 API, 예매 좌석을 함께 세는 4석 한도(R2), 결제와 선점·해제가 겹치는 동시성, 결제된 선점의 조회·해제, 예매·결제 스키마 테스트를 썼다. 멱등 키 단계에서 백엔드(#56)는 R5의 멱등 기록(같은 키의 결과 저장·재사용, 같은 키 동시 요청, 500 미저장), 오류 표 3번의 자리, 멱등 기록 스키마, 모의 결제의 '다음 호출 실패' 테스트를 썼다. 마무리 단계의 정리(#61)에서 헤더의 AUTH_REQUIRED 테스트 2개에 `R6:`을 붙여 R6 행으로 옮겼다. 마무리 단계에서 E2E 첫 설정(#59)은 e2e 프로필의 데이터 초기화 API(등록 조건, 비우고 시드를 다시 넣음, 두 번 연달아, 빈 DB, 초기화 뒤 로그인·시드 조건), e2e 프로필의 DB 주소 없음, E2E 시나리오 1~4(기본 흐름, R1, R2, R6)를 썼다. 로드맵 2의 1단계에서 뮤테이션 테스트 기준선(#69)은 PIT로 살아남은 변이를 분류해, R6 토큰 검증(sub 값, 주입한 시계, exp 없음, 인코더·디코더) 단위 테스트, R6 `WWW-Authenticate` 통합 테스트, R1 선점 없는 HELD 좌석 판정, R5 저장 응답의 상태·code 일치와 응답 한 번만 채우기, 선점의 null 좌석 id, 공백뿐인 서명 키 테스트를 더했다. 2단계의 백엔드 배포 준비(#71)는 운영(prod) 프로필을 환경변수 이름으로 띄워 R6 초기화 경로(토큰 없이 401, 유효한 토큰이면 404), 운영 시연 데이터(시연 계정 demo1~demo5만, 공연장·배치만, 다시 실행해도 그대로), 나중에 더한 스키마 마이그레이션의 적용, 상태 확인 테스트를 더하고, 컨테이너 이미지 확인 스크립트를 두었다. 2단계(배포)의 프론트엔드 배포 준비(#72)는 R7(`409 PERFORMANCE_STARTED`)의 좌석 선택·결제 화면 처리, 시연 안내 배너, 운영 웹 이미지 확인 스크립트를 더했다. 2단계의 지난 공연과 공연 주기 생성(#73)은 R7의 백엔드 행(공연 목록·상세·선점·결제의 시작 1초 전과 시작 시각, 오류 검사 순서, 그대로인 선점 조회·해제와 내 예매, 판정 단위 테스트), 공연 주기 생성(일정, 생성기, 스케줄러 등록, 공연장·시작 시각 유니크 제약, prod에서 시작할 때 생성), 날짜가 지나도 시드 조건을 만족하는 시드·초기화 테스트를 더했다. 2단계의 배포 파이프라인(#74)은 배포 잡의 실행 조건과 비밀값 위치, 운영 Compose의 조건, 배포 스크립트(이미지 태그·순서 꼬임·빌드와 확인·되돌리기·공개 주소 확인) 하네스 테스트를 더했다. 2단계 뒤 환경 개선(#79)은 모든 셸 스크립트에서 한글 등 ASCII 밖 문자 바로 앞의 변수를 `${...}`로 감쌌는지 보는 하네스 테스트(검사기와 검사 목록 포함)를 더했다. CI와 CD 분리(#81)는 두 워크플로의 트리거와 잡, 두 verify 잡이 같은지, 이벤트별 검증 범위 하네스 테스트를 더하고 배포 잡·비밀값 테스트가 CD를 보게 고쳤다. 3단계의 회원가입 API와 닉네임, 공연 포스터 주소(#83)는 R8 행(같은 아이디·닉네임 동시 가입, 대소문자·NFC가 다른 같은 닉네임, 커밋하지 않은 같은 행을 기다리기), 회원가입 입력 규칙의 경계값 단위 테스트, 회원가입 API, 로그인 응답의 닉네임, 회원가입 공개 경로(R6), 사용자 스키마, 공연 응답의 posterUrl과 포스터 주소 제약, 시드·운영 시연 계정의 닉네임과 공연의 포스터(배포 서버에 이미 있는 행 포함), 새 오류 코드 문구 테스트를 더했다. 3단계의 UI 기반(#84)은 디자인 토큰의 대비(WCAG AA)와 '토큰만 쓰기' 검사, 대비 계산, 공통 컴포넌트(Button, TextField, Poster)와 포스터 파일 테스트, 360px 폭의 가로 스크롤·헤더 한 줄 E2E(시나리오 5), 운영 이미지의 포스터·글꼴 확인을 더했다. 4단계의 회원가입 화면(#87)은 R8의 프론트 행(중복 오류를 그 칸에 보여 주고 커서를 옮김), R6 행(회원가입 요청에 토큰을 붙이지 않음, 가입 뒤와 로그인·회원가입 화면을 오간 뒤 원래 화면으로 돌아옴, AUTH_REQUIRED로 닉네임도 지움), 회원가입 칸 검사의 경계값 단위 테스트, 회원가입 화면(검사 시점, 서버 오류 위치, 요청 중 막기, 늦게 온 성공), 회원가입 API 함수, 닉네임 저장과 헤더의 '회원가입' 링크·"OO님", 로그인 화면의 회원가입 링크와 닉네임 저장, 360px E2E의 회원가입 화면과 10자 닉네임 헤더를 더했다. 4단계의 화면 개편(#89)은 네 화면(공연 목록, 좌석 선택, 결제·예매 완료, 내 예매)의 포스터(posterUrl, 기본 이미지, 대체 글 없는 꾸밈 그림, posterUrl 항목이 없는 결제 응답), 360×640 E2E의 좌석 선택 아래 고정 바, 실제 백엔드의 posterUrl로 포스터를 불러오는 E2E(시나리오 6)를 더했다. 4단계의 E2E 회원가입 시나리오(#92)는 실제 백엔드로 R6 행(로그인 화면의 회원가입 링크로 화면에서 가입하면 원래 좌석 선택 화면으로 돌아와 예매까지), R8 행(이미 있는 아이디, 이미 있는 닉네임과 대소문자만 다른 닉네임의 문구를 그 칸 아래에 보여 주고 가입되지 않음), 화면으로 가입한 계정의 로그아웃 뒤 다시 로그인한 헤더 닉네임 E2E(시나리오 7)를 더했다. 4단계의 k6 부하 테스트(#91)는 실제 HTTP 서버에 동시 요청을 보내는 PR 정확성 검사(R1 한 좌석·반대 순서 묶음, R5 같은 키 동시 결제, R8 같은 아이디·닉네임 동시 가입), 수동 전체 측정의 끝난 뒤 정합성 확인(R1 중복 판매, R2 4석, R5 같은 키 재결제), 부하 실행기·모드·워크플로 하네스 테스트를 더했다. 4단계 다음의 작품별 공연 목록 백엔드(#96)는 R6 행(GET /api/works만 공개), R7 행(작품별 목록의 시작 1초 전·시작 시각 경계, 회차가 모두 시작한 작품 빼기), 작품별 목록의 모양·순서, 작품 스키마, 배포 서버의 회차를 작품으로 옮기는 마이그레이션, 작품을 쓰는 공연 주기 생성과 시드, 작품 포스터 파일 테스트를 더했다. 작품별 공연 목록 프론트엔드(#97)는 작품 목록 API 함수(R6 토큰 없음), 회차 선택 화면의 날짜·시간 형식과 한국 날짜 묶기, 공연 목록(서버 순서, 포스터·제목 카드가 작품 화면 링크), 작품 화면(날짜 띠, 고른 날의 시간 버튼, 장소·가격을 한 번 또는 시간마다, 접근성 이름, 없는 작품, R6 시간 버튼에서 로그인을 거쳐 그 회차로), 작품 카드 → 날짜 → 시간으로 공연을 고르는 E2E 시나리오 1·6과 360px 작품 카드·작품 화면 검사(시나리오 5), 실제 백엔드의 작품 카드·작품 화면 E2E(시나리오 8)를 더했다. 작품 화면에서 다른 작품 고르기(#100)는 위쪽 포스터 줄(서버 순서, 지금 작품, 화살표), 작품을 바꿔도 같은 날짜 유지·없으면 가장 이른 날, 주소의 날짜(`?date=`), 날짜 고르기·작품 바꾸기의 방문 기록과 뒤로가기 단위 테스트, 실제 백엔드로 포스터 줄에서 작품을 바꿔 그 날짜의 회차를 고르는 E2E(시나리오 9)와 360px 포스터 줄 검사(시나리오 5)를 더했다. 5단계의 예매 취소 명세(#102)는 R9 절(정상·실패·경계·동시성, 백엔드·프론트·E2E·k6)과 R1·R2·R5·R6·R7 절에 취소·예매 상세가 더하는 행, 규칙 밖 명세 동작의 예매 상세·예매번호·내 예매 링크·좌석 보기·선물하기 행을 `미작성`으로 더했다. 5단계의 예매 취소·예매 상세 API(#104)는 R9의 백엔드 행(취소 마감 판정 경계, 취소 정상·마감 경계·환불 거절·500 되돌림·이미 취소함·400·404·오류 순서, 같은 예매 동시 취소·앞 취소의 환불 거절·취소 중 선점·마감을 넘겨 끝나는 환불·잠금을 기다리는 동안 마감, 예매 상세의 cancellation, 예매·좌석·결제의 상태 전이)과 k6 R9 라운드, R1(취소로 풀린 좌석의 동시 선점)·R2(취소한 예매는 세지 않음)·R5(취소 뒤 같은 키)·R6(예매 상세·취소의 토큰)·R7(시작한 공연의 예매 상세·취소) 행, 예매 상세 API·내 예매에서 취소한 예매 빼기·예매번호(형식·한국 날짜·다시 뽑기·기존 예매 채우기)·예매 스키마(좌석 제약, 상태, REFUNDED)·모의 환불 행, 새 오류 코드 문구 테스트를 썼다. 5단계의 예매 상세 화면(#105)은 R6·R7·R9의 프론트 행(예매 상세 가드, 취소 요청의 토큰과 401, cancellation 세 값, 확인 창, 요청 중 막기와 같은 순간의 두 클릭, 응답별 처리(402·409 둘·404·그 밖의 오류), 기기 시계, 떠난 뒤 온 204)과 규칙 밖의 내 예매 카드 링크·취소 안내, 티켓 카드, 포스터 배경, 로딩·오류, 좌석 보기, 선물하기, 앱 안의 창 접근성, 예매 API 함수를 썼다. #104가 병합된 뒤 새 오류 코드 두 개(402 REFUND_FAILED, 409 CANCEL_DEADLINE_PASSED)의 응답별 처리 행도 썼다. 5단계의 E2E 예매 취소(#108)는 실제 백엔드로 R9 행(화면으로 예매 → 내 예매 카드 → 예매 상세의 티켓 카드·좌석 보기 → 확인 창으로 취소 → 내 예매의 취소 안내, 풀린 좌석을 다시 고르고 다른 사용자가 선점, 시나리오 10)과 360px 예매 상세·확인 창·공연장마다 좌석 보기 창 검사(시나리오 5)를 썼다. 예매 선물 명세(#110)는 R10 절(정상·실패·경계·동시성, 백엔드·프론트·E2E·k6)과 R2·R5·R6·R7·R9 절에 선물이 더하는 행, 규칙 밖 명세 동작의 내 예매·예매 상세·선물 창·API 함수·문구·360px 행을 `미작성`으로 더했다. 예매 선물하기 API(#112)는 R10의 백엔드 행(선물 전이, 받는 사람 4석 경계, 받는 사람 닉네임 규칙, 선물 정상·같은 닉네임·마감과 시작 1초 전·4석·다시 선물·없는 닉네임·나·400·404·이미 선물함·오류 순서, 같은 예매의 선물·취소·환불을 기다리는 선물·다섯에게 선물, 받는 사람의 선점·두 선물·결제가 만료를 넘겨 끝나는 동안의 선물)과 k6 R10 라운드 둘, R2(선물받은 예매는 받는 사람의 수에)·R5(선물 뒤 같은 키)·R6(선물의 토큰)·R7(시작한 공연의 선물, R7이 다시 선물보다 먼저)·R9(선물받은 예매의 취소와 결제한 사람에게 환불, 마감, 보낸 사람의 취소 404) 행, 내 예매의 MyReservation·순서, 예매 상세의 giftedBy, 예매 스키마(보낸 사람·선물한 시각, 기존 예매), 새 오류 코드 문구 행을 썼다. 예매 선물 화면(#113)은 R10의 프론트 행(선물 창 두 단계의 열기·닉네임 검사·이전·닫기·요청 중 막기와 같은 순간의 두 클릭, 응답별 처리(204·1단계로 돌아가는 셋·창을 닫는 셋·그 밖의 오류), 받은 예매의 꼬리표·막힌 '선물하기'·안내, 버튼 아래 안내 줄 쌓기, 기기 시계, 늦게 온 응답), R6(선물 요청의 토큰과 401)·R7(CLOSED의 두 버튼과 바뀐 문구, 선물 응답의 409)·R9(받은 예매의 확인 창과 취소 뒤 안내) 프론트 행, 내 예매의 꼬리표·선물 안내, 선물하기(준비 중 안내를 없앰, 아래 안내 네 줄), 선물 창의 접근성, 예매 API 함수(선물, giftedBy) 행을 썼다. 예매 선물의 E2E(#116)는 실제 백엔드로 R10 행(보낸 사람이 화면으로 예매해 선물 창 두 단계로 선물 → 내 예매의 선물 안내 → 받는 사람의 내 예매 카드·티켓 카드의 꼬리표, 막힌 '선물하기'와 다시 선물 안내 → 받는 사람의 취소와 결제한 사람에게 환불된다는 안내, 시나리오 11)과 360px 선물 창·꼬리표가 있는 카드·아래 안내 네 줄 검사(시나리오 5)를 썼다. 좌석 실시간 반영 명세(#118)는 R11 절(정상·실패·경계·동시성, 백엔드·프론트·E2E, k6는 해당 없음)과 R3(만료 알림)·R6(토큰 없는 연결)·R7(시작한 공연의 연결, started) 절에 알림이 더하는 행, 규칙 밖 명세 동작의 좌석 알림 API·좌석 선택 화면(끊김 안내)·문구·360px·운영 웹 이미지 행을 `미작성`으로 더했다. 좌석 알림 API(#120)는 R11의 백엔드 행(모아 보내기 1초·돌아온 좌석·새 연결 15초 경계, 알림 대상과 알리지 않는 것, 다른 공연, 새 연결의 바로잡기, LISTEN 다시 붙기, DB 연결을 잡지 않음, 커밋 전 알림 없음(래치·예매 테이블 잠금), 동시 변경 뒤 공연 상세와 일치)과 R3(만료 알림 넷)·R6(토큰 없는 연결, async dispatch)·R7(시작 1초 전·시작 시각의 연결, 없는 공연, started와 1초 규칙) 행, 규칙 밖의 좌석 알림 API(주석 줄, 연결 전 오류, 한도, 시간 제한 없음, SSE 글자, E2E 초기화가 알림 연결을 닫음) 행, 새 오류 코드 문구 행을 썼다. 선택 화면의 실시간 반영(#121)은 R11의 프론트 행(연결과 닫기, 연결마다 맞추기와 응답 전 알림의 순서, 늦게 온 먼저 보낸 응답, 고르지 않은 좌석, 잡힘 안내 쌓고 모으기, 선점 요청 중의 알림·맞추기, 다시 연결 간격·무작위·online·탭 보임·거절된 연결, 맞추기 실패), R6(토큰 없는 연결)·R7(started, 맞추기·선점·다시 불러오기의 409, 끊긴 동안 시작) 프론트 행, 규칙 밖의 끊김 안내 5초 경계·끊긴 동안 선점·맞추기 404·연결하지 않는 때·지난 연결의 맞추기, 좌석 알림 API 함수, 운영 웹 이미지의 좌석 알림 흘려보내기 행을 쓰고, E2E 시나리오 2를 실시간 반영이 끊긴 동안의 흐름으로 고쳤다. 좌석 실시간 반영의 E2E(#124)는 실제 백엔드와 Vite 프록시로 R11 행(좌석 화면에서 두 좌석을 고른 뒤 다른 사용자의 선점이 새로고침 없이 '선택 불가'·잡힘 안내·줄어든 합계로 보이고, 해제하면 '선택 가능', 남은 좌석으로 결제 화면, 시나리오 12)과 360px 끊김 안내·두 줄 안내 검사(시나리오 5)를 썼다. 작품 화면의 남은 좌석 수(#127)는 작품 화면의 프론트 행(시간 버튼마다 받은 값 그대로의 '76/100석'과 '매진', 이름의 남은·전체 풀이, 누를 수 있는 매진과 R6, 다시 불러오는 시점)과 E2E 시나리오 8(API 값과 같고 다른 사용자의 2석 선점 뒤 다시 열면 2 줄어듦)·시나리오 5(좌석 수가 붙은 시간 버튼)를 썼다. 회원가입·로그인의 문자열 항목 검사(#137)는 회원가입 세 항목·로그인 두 항목의 문자열이 아닌 값(숫자, 불리언, 배열, 객체), R8의 이미 있는 값을 숫자·불리언으로 보낸 400, 요청 본문의 모든 문자열 항목에 엄격한 역직렬화기가 붙었는지 보는 단위 테스트를 더했다. 로드맵 3 전환(#141)은 CD가 develop push에서도 돌고(배포 없음), develop push의 검증 범위를 push 전 커밋부터 정하며, 배포 잡의 조건이 main push 하나인지 보는 하네스 테스트로 고쳤다. 스테이징 서버(#143)는 develop push의 스테이징 배포 잡(조건·환경·동시 실행·운영과 같은 단계), 두 배포 잡만 쓰는 비밀값·환경 변수, 배포 스크립트의 대상 확인(대상·도메인·서버 종류)과 스테이징·운영 화면 종류 확인, 운영 Compose의 서버 종류, 부하 측정 대상 고르기(실행기·verify.sh·워크플로) 하네스 테스트와 스테이징 안내 배너 프론트 테스트, 운영 웹 이미지의 서버 종류 확인을 더했다. 로드맵 3의 2단계 토스 결제 명세(#145)는 결제 준비·승인, 토스 결제 취소, 주문 정리, 가짜 토스, 결제 화면 행을 `미작성`으로 더했다(결정 0575). 로드맵 3의 2단계 토스 결제 백엔드(#147)는 결제 준비·승인 API(R4·R5·R6·R7, 주문 번호 멱등, 결과 모름 502, 금액 불일치), 가짜 토스, 토스 테스트 모드 구현(가짜 HTTP 서버)과 키, 결제(주문) 스키마, 토스 결제 취소(R9·R10, 거절 뒤 새 토스 멱등 키, 예전 결제), 주문 정리, 결제창에 있는 동안의 R2·R3·R11, k6의 결제 준비 → 승인 테스트를 쓰고, `Idempotency-Key` 헤더·멱등 기록·모의 결제·모의 환불 테스트를 지우거나 바꿨다. 같은 단계의 토스 결제 프론트엔드(#148)는 결제 화면(테스트 결제 안내, 결제 준비 → 토스 결제창(SDK 흉내)·가짜 결제창, 결제창을 열지 못함, 돌아온 성공·실패 처리, 결과 모름의 '다시 시도', R4·R5·R6·R7, 떠날 때 해제하지 않는 이동)과 예매 취소의 502 테스트를 쓰고, 멱등 키 헤더·키 만들기 프론트 테스트를 바꿨으며, 결제하는 기존 E2E가 가짜 결제창의 '승인'을 거치게 고쳤다. 같은 단계의 E2E(#150)는 실제 백엔드(가짜 토스)로 가짜 결제창의 '결제 취소' → '카드 거절' → '승인'을 같은 선점으로 지나 예매가 하나 생기는 흐름(시나리오 13)을 썼다. 로드맵 3의 3단계 대기열 명세(#153)는 R12·R13 절과 R1~R4·R6·R7·R11 절의 대기열 행, 규칙 밖 명세 동작의 대기열 행, E2E 시나리오 14를 모두 미작성으로 더했다. 대기열 백엔드(#155)는 대기열 API·판정(R12), 선점의 입장 확인(R13), 결제 뒤 반납, 동시성, Redis 멈춤·다시 시작, 초기화, 입장 인원 시드, 기존 규칙과의 관계(R1~R4·R6·R7·R11) 백엔드 통합·단위 테스트와 k6 R12·R13 라운드를 썼다. 대기열 프론트엔드(#156)는 좌석 선택 화면의 줄 서기·대기 표시·순서 확인·입장이 끝났을 때·떠날 때의 반납(결제 화면·로그아웃 포함) 프론트 테스트를 쓰고, 선점하는 기존 E2E가 줄 서기를 거치게 했다(E2E 행은 그 뒤 Issue). 대기열 E2E·부하(#159)는 실제 백엔드로 줄을 건너뛴 선점 거절과 화면으로 기다리다 입장해 예매하는 흐름(시나리오 14), 360px 대기 표시(시나리오 5), 줄 서기·순서 확인 중 다른 탭에서 다시 로그인한 경우의 프론트 테스트, 스테이징 대기열 효과 측정(k6 수동, 입장 인원 초과·R1)을 썼다. 로드맵 3의 4단계 좌석 골라 선물하기 명세(#164)는 R10 절(나눠 선물, 받는 사람 4석, 좌석 목록 검사, 같은 좌석·다른 좌석 나눠 선물 동시성, 선물 창 1·2단계, 시나리오 15, k6)과 R9 절(나뉜 예매의 토스 일부 취소·예매마다의 토스 멱등 키, 같은 결제의 예매 동시 취소, 확인 창 좌석과 다른 취소), R2·R5·R7·R11·R13 절에 나눠 선물이 더하는 행, 규칙 밖 명세 동작의 내 예매·예매 상세·예매번호·예매 스키마·결제 승인·토스 연동·가짜 토스·화면 문구·API 함수·360px 행을 `미작성`으로 더했다. 프론트엔드(#167)는 선물 창의 좌석 고르기·2단계 두 줄, 나눠 선물 뒤 상세에 머묾, 선물·취소의 두 새 거절 뒤 다시 불러오기, 취소의 seatIds, 아래 안내 두 줄, 예매 API 함수의 프론트 행을 쓰고 바뀐 #102·#110 프론트 행을 고쳤으며, E2E 시나리오 11과 360px 선물 테스트를 새 선물 창에 맞췄다. E2E(#170)는 시나리오 15(3석 예매의 한 좌석 나눠 선물 → 받는 사람의 취소 → 남은 좌석 다시 선물)와 360px 선물 테스트의 4석 예매·나눠 선물(좌석 버튼 4개, 2단계 두 줄, 상세의 나눠 선물 안내) 행을 썼다. 로드맵 3의 5단계 입장 QR 코드와 직원용 입장 처리 명세(#173)는 R14 절(입장 코드 모양·고유함, 이미 있는 예매 채우기, 통째·나눠 선물의 코드 바꾸기와 지난 코드, 다시 보낸 선물·취소는 그대로, 티켓 화면의 QR 코드)과 R15 절(판정 순서의 각 거절, 입장 가능 시간 경계, 같은 표 동시 입장 처리, 맡은 공연장, 예매번호, 직원 화면, k6, 시나리오 16), R2·R6·R7·R9·R10·R11·R12·R13 절에 입장 처리가 더하는 행, 규칙 밖 명세 동작의 로그인 응답·회차 목록·예매 상세·스키마·시드·운영 시연 데이터·오류 code·로그인 저장·헤더·화면·API 함수·360px 행을 `미작성`으로 더했다. 백엔드 #175에서 R14·R15 절과 R2·R6·R7·R9·R10·R11·R12·R13 절의 백엔드·k6 행, 규칙 밖 명세 동작의 로그인 응답·회차 목록·예매 상세·스키마·시드·운영 시연 데이터·오류 code 행을 작성하고, 되돌리기 호환(직전 판의 Flyway)·입장 코드 로그·판정 단위 행을 더했다. 프론트엔드 #176에서 R6·R9·R10·R14·R15 절과 규칙 밖 명세 동작(로그인 저장·헤더·예매 상세 화면·직원 API 함수)의 프론트 행을 작성했다(360px 행과 시나리오 16은 E2E Issue). E2E #179에서 R14·R15 절의 E2E 행(시나리오 16)과 360px 행을 작성했다.

## 읽는 법

| 계층 | 도구 | 실행(각 폴더에서) |
|---|---|---|
| 백엔드 단위 | JUnit, AssertJ, `Clock.fixed`. 스프링 컨텍스트 없음 | `./gradlew test` |
| 백엔드 통합 | `@Tag("integration")`, `@SpringBootTest` + MockMvc, Testcontainers PostgreSQL, 시각을 옮길 수 있는 `Clock` 빈 | `./gradlew integrationTest` |
| 프론트 | Vitest, React Testing Library, user-event, MSW | `npm run test` |
| E2E | Playwright(Chromium), `e2e/CLAUDE.md`의 시나리오 1~15(16은 입장 처리 E2E Issue가 더한다). 실행마다 전용 백엔드(e2e 프로필, 임시 DB)·프론트엔드를 빈 포트에 띄운다(결정 0161·0162) | `npx playwright test` |
| 부하(k6) | k6 v2.4.0. 실행마다 전용 백엔드(e2e 프로필, 임시 DB)를 빈 포트에 띄우고 `http.batch`로 같은 자원에 동시 요청을 보낸다. 라운드마다 판정하고 지연 시간은 기록만 한다(결정 0310·0311) | 루트에서 `./scripts/verify.sh load` |
| 부하(k6, 수동 전체 측정) | 데우기 → 매진 경쟁(rush) → 선점·해제 반복(churn) 뒤 모든 좌석·예매를 읽어 정합성을 본다. PR마다 돌지 않는다(결정 0312·0313) | 루트에서 `./scripts/verify.sh load-full`, 워크플로 `Load` |

- 구분: 정상(규칙대로 허용), 실패(규칙대로 거부), 경계(만료 시각, 4석 같은 경계값).
- `(동시성)`: `CountDownLatch`로 여러 스레드를 동시에 출발시키고, 성공 개수와 DB 최종 상태를 모두 검증한다.
- 테스트 이름(또는 표시 이름)은 표의 이름으로 쓴다. 구현하며 다듬어도 규칙 번호로 시작하게 한다.
- 상태는 `미작성`, `작성`(파일 경로), `해당 없음` 중 하나다. 테스트를 추가하거나 바꾸는 PR에서 이 표를 같이 고친다.
- 규칙 테스트는 구현의 해당 부분을 잠시 되돌렸을 때 실패하는지 확인하고, PR 본문의 '규칙 테스트 되돌림 확인'에 적는다.
- 대기열(#153): R13으로 선점에 입장이 필요해진다. 선점을 만드는 기존 테스트(백엔드 통합, 프론트, E2E, k6)는 선점 전에 사용자를 입장시키도록 대기열 백엔드·프론트엔드 Issue가 고친다.
  판정하는 내용은 그대로라 기존 행은 바꾸지 않는다([결정 0614](decisions/0614-queue-test-matrix-and-docs.md)).
- 규칙 코드의 테스트가 결과를 검증하는지는 뮤테이션 테스트(PIT)로도 잰다. 점수, 살아남은 변이의 분류, PIT가 바꾸지 못하는 보장을 지키는 테스트는 [`mutation-testing.md`](mutation-testing.md)에 있다.

## R1. 같은 좌석을 동시에 선점하면 한 명만 성공

> 같은 좌석에 선점 요청이 동시에 들어오면 한 명만 성공한다. 나머지는 `409 SEAT_ALREADY_HELD`.

| 구분 | 테스트 | 계층 | 상태 |
|---|---|---|---|
| 정상 | R1: 유효한 선점이 없고 판매되지 않은 좌석만 선점할 수 있다고 판정한다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/hold/domain/SeatAvailabilityTest.java`) |
| 실패 | R1: HELD 좌석을 좌석을 잡은 선점 없이 판정하면 선점할 수 있다고 보지 않고 IllegalArgumentException을 던진다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/hold/domain/SeatAvailabilityTest.java`) |
| 정상 | R1: 선택 가능한 좌석 묶음을 선점하면 201을 받고 묶음의 모든 좌석이 HELD로 보인다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldApiTest.java`) |
| 실패 | R1: 같은 좌석에 선점 요청 10개가 동시에 오면 하나만 201이고 나머지는 409 SEAT_ALREADY_HELD다 | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/hold/HoldConcurrencyTest.java`) |
| 실패 | R1: 겹치는 묶음(A1·A2와 A2·A3)을 동시에 선점하면 하나만 성공하고, 실패한 쪽 좌석은 하나도 잡히지 않는다 | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/hold/HoldConcurrencyTest.java`) |
| 실패 | R1: 같은 두 좌석을 반대 순서로 담은 묶음([A1, A2]와 [A2, A1])을 동시에 선점하기를 50회 반복해도 매번 하나만 성공하고 500이 나지 않는다 | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/hold/HoldConcurrencyTest.java`) |
| 실패 | R1: 묶음 중 한 좌석이라도 이미 선점됐으면 409 SEAT_ALREADY_HELD이고 나머지 좌석도 선점되지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldApiTest.java`) |
| 실패 | R1: 판매된 좌석이나 내가 이미 선점한 좌석을 선점하면 409 SEAT_ALREADY_HELD다(보유 좌석 수는 한도 안에서) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldApiTest.java`) |
| 경계 | R1: 서로 다른 좌석을 동시에 선점하면 모두 성공한다 | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/hold/HoldConcurrencyTest.java`) |
| 실패 | R1: 선점됨·판매됨 좌석은 '선택 불가'로 보이고 누를 수 없다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 실패 | R1: 선점 요청이 409 SEAT_ALREADY_HELD면 안내 문구를 보여 주고, 고른 좌석을 비운 뒤 좌석 상태를 다시 불러와 그 좌석을 '선택 불가'로 보여 준다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 실패 | R1: 409 SEAT_ALREADY_HELD 뒤 다시 불러오는 동안 격자와 안내 문구를 그대로 두고 로딩 문구 없이 좌석을 막으며, 다시 불러오기가 실패하면 실패 문구를 함께 보여 준다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 경계 | R1: 모든 좌석이 팔렸으면 빈 상태가 아니라 '선택 불가' 좌석으로 격자를 보여 준다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 실패 | R1: 실시간 반영이 끊긴 동안(좌석 알림 경로를 막음, #121) 다른 사용자가 먼저 선점한 좌석을 고르면 안내 문구가 보이고, 결제 화면으로 넘어가지 않으며, 그 좌석이 '선택 불가'로 바뀐다(함께 고른 좌석도 선점되지 않음, 시나리오 2) | E2E | 작성(`e2e/tests/seat-conflict.spec.ts`) |
| 실패 | R1: 서로 다른 사용자 20명이 실제 HTTP 서버에 한 좌석을 동시에 선점하면 201은 1건, 나머지 19건은 409 SEAT_ALREADY_HELD, 5xx·연결 실패 0건이고, 이긴 선점 하나만 좌석을 잡는다(좌석 HELD, 이긴 사용자의 선점 조회에 그 좌석. 10라운드) | 부하(k6) | 작성(`load/check.js`) |
| 실패 | R1: 같은 두 좌석을 절반은 [a, b], 절반은 [b, a]로 담은 묶음 20개가 동시에 와도 201은 1건, 나머지는 409 SEAT_ALREADY_HELD이고 5xx(교착 상태)가 없다(5라운드) | 부하(k6) | 작성(`load/check.js`) |
| 실패 | R1: 전체 측정(매진 경쟁, 선점·해제 반복)이 끝난 뒤 한 좌석이 두 예매에 들어가지 않고, SOLD 좌석과 예매 좌석이 같다 | 부하(k6, 수동 전체 측정) | 작성(`load/full.js`) |
| 실패 | R1: 예매 취소(R9)로 풀린 좌석에 서로 다른 사용자의 선점 요청 10개가 동시에 오면 하나만 201이고 나머지는 409 SEAT_ALREADY_HELD다(#102) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/reservation/ReservationCancelConcurrencyTest.java`) |
| 정상 | R1: 같은 공연에 입장한 사용자들이 같은 좌석을 동시에 선점하면 한 명만 201이고 나머지는 409 SEAT_ALREADY_HELD다(대기열을 거쳐도 R1은 DB 잠금이 지킨다, spec 2.6, #153) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/queue/QueueConcurrencyTest.java`) |
| 정상 | R1: 입장한 사용자들이 같은 좌석을 동시에 선점해도 한 명만 성공한다(라운드마다 먼저 줄 서서 입장시킨 뒤 동시 선점, #153) | 부하(k6) | 작성(`load/check.js`) |

- 만료된 선점의 좌석을 다시 선점하는 경우는 R3에서 다룬다.
- 교착 상태 테스트는 좌석을 `id` 순으로 잠그는 부분(spec 2.4)을 되돌렸을 때 실패해야 한다. 겹치는 좌석이 하나뿐인 묶음으로는
  교착 상태가 생기지 않으므로 같은 두 좌석을 반대 순서로 담고, 한 번에 걸리지 않을 수 있으니 여러 번 반복한다.
  선점 생성(#41)은 좌석을 한 문장(`ORDER BY id ... FOR NO KEY UPDATE`)으로 잠근다. 그 문장에서 정렬만 빼면 두 요청이 같은 실행 계획으로 같은 순서로
  잠가 이 테스트가 실패하지 않았다. 요청 순서대로 한 좌석씩 잠그게 바꾸면 500으로 실패한다([결정 0073](decisions/0073-hold-concurrency.md)).
- 두 요청이 부딪히는 동시성 테스트(겹치는 묶음, R2 같은 사용자)도 공연을 새로 만들어 20회 반복한다. 잠금을 되돌렸을 때 경합을 놓치지 않기 위해서다.
- k6 정확성 검사(#91)는 좌석 잠금(`@Lock(PESSIMISTIC_WRITE)`)을 빼면 15라운드 모두 실패한다(라운드마다 201이 4~10건, [결정 0311](decisions/0311-load-pr-check.md)).

## R2. 한 공연에서 최대 4석

> 한 사용자는 공연 하나에서 최대 4석(만료되지 않은 선점 + 예매)까지 가진다. 넘으면 `409 HOLD_LIMIT_EXCEEDED`.

| 구분 | 테스트 | 계층 | 상태 |
|---|---|---|---|
| 정상 | R2: 보유 좌석이 없으면 4석 묶음을 선점할 수 있다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldApiTest.java`) |
| 경계 | R2: 보유 3석이면 1석은 허용하고 2석은 거부한다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/hold/domain/HoldLimitTest.java`) |
| 경계 | R2: 만료·해제된 선점은 보유 좌석 수에 넣지 않는다(결제된 선점의 좌석은 예매로 센다) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/hold/domain/HoldLimitTest.java`) |
| 경계 | R2: 보유 좌석 수는 유효한 선점의 좌석과 예매 좌석을 더한다(예매 2석과 선점 1석이면 1석만 더 선점할 수 있다) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/hold/domain/HoldLimitTest.java`) |
| 경계 | R2: 다른 공연의 선점은 보유 좌석 수에 넣지 않는다(다른 공연에 4석이 있어도 4석을 선점할 수 있다) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldApiTest.java`) |
| 경계 | R2: 유효한 선점이 여러 건이면 그 좌석을 모두 더해 센다(2석, 1석, 1석을 차례로 선점하면 그다음 1석은 409 HOLD_LIMIT_EXCEEDED) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldApiTest.java`) |
| 경계 | R2: 예매 2석이 있으면 2석은 선점할 수 있고 3석은 409 HOLD_LIMIT_EXCEEDED다(결제된 선점의 좌석은 예매로 한 번만 센다) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldApiTest.java`) |
| 경계 | R2: 4석 선점이 만료된 순간 새로 4석을 선점할 수 있다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldApiTest.java`) |
| 경계 | R2: 선점을 해제하면 그 좌석은 보유 좌석 수에서 빠져 다시 4석을 선점할 수 있다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldQueryAndReleaseApiTest.java`) |
| 경계 | R2: 취소한 예매의 좌석은 보유 좌석 수에 넣지 않는다(예매 2석을 취소했으면 4석을 허용한다, #102) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/reservation/domain/ReservationTest.java`) |
| 경계 | R2: 예매 4석을 취소하면 그 좌석은 보유 좌석 수에서 빠져 같은 공연에 다시 4석을 선점할 수 있다. 환불이 거절된 예매는 그대로 센다(#102) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationCancelApiTest.java`) |
| 경계 | R2: 선물받은 예매의 좌석은 받는 사람의 보유 좌석 수에 들고(2석을 받은 사람은 같은 공연에 3석이면 409 HOLD_LIMIT_EXCEEDED, 2석은 201), 선물한 예매의 좌석은 보낸 사람의 수에서 빠진다(4석 예매를 선물한 사람은 다시 4석을 선점할 수 있다, #110) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationGiftApiTest.java`) |
| 실패 | R2: 5석 묶음은 409 HOLD_LIMIT_EXCEEDED이고 아무 좌석도 선점되지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldApiTest.java`) |
| 실패 | R2: 같은 사용자가 서로 다른 좌석 3석 묶음 두 개를 동시에 선점하면 하나만 201이고 나머지는 409 HOLD_LIMIT_EXCEEDED다 | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/hold/HoldConcurrencyTest.java`) |
| 실패 | R2: 2석 선점의 결제가 만료 시각을 넘겨 끝나는 동안 같은 사용자가 같은 공연에 4석을 새로 선점하면 409 HOLD_LIMIT_EXCEEDED이고, 결제가 끝난 뒤 보유 좌석 수는 예매 2석이다(가짜 토스 승인을 래치로 멈춤) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/payment/PaymentConcurrencyTest.java`) |
| 경계 | R2: 4석까지는 고를 수 있고, 4석을 고른 뒤 5번째 좌석은 선택되지 않고 안내 문구가 보인다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 경계 | R2: 5번째 좌석을 눌러 뜬 안내 문구는 좌석을 취소하면 지우고, 5번째 좌석을 다시 누르면 다시 보인다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 경계 | R2: 선점 요청이 409 HOLD_LIMIT_EXCEEDED로 끝나 뜬 안내 문구는 좌석을 하나 더 고르면 지운다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 실패 | R2: 선점 요청이 409 HOLD_LIMIT_EXCEEDED면 안내 문구를 보여 주고 고른 좌석은 그대로 두며 좌석 상태를 다시 불러오지 않는다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 실패 | R2: 4석을 고른 뒤 5번째 좌석은 선택되지 않고 안내 문구가 보인다(시나리오 3) | E2E | 작성(`e2e/tests/seat-limit.spec.ts`) |
| 경계 | R2: 전체 측정이 끝난 뒤 사용자마다 공연 하나의 예매 좌석이 4석을 넘지 않는다 | 부하(k6, 수동 전체 측정) | 작성(`load/full.js`) |
| 경계 | R2: 결제 준비 뒤 결제창에 있는 동안에도 그 선점은 보유 좌석 수에 든다(같은 사용자가 같은 공연에 새로 선점해 4석을 넘으면 409 HOLD_LIMIT_EXCEEDED, spec 2.4, #145) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentPrepareApiTest.java`) |
| 경계 | R2: 입장해 있어도 보유 좌석 수 + 요청 좌석 수가 4를 넘으면 409 HOLD_LIMIT_EXCEEDED이고, 같은 입장 안에서 4석까지는 여러 번 선점할 수 있다(spec 2.6, #153) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/AdmissionHoldApiTest.java`) |
| 정상 | R2: 결제 승인으로 입장을 반납해도 예매 좌석은 보유 좌석 수에 들어, 다시 줄 서 입장한 뒤의 선점도 4석 한도를 따른다(#153) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/AdmissionHoldApiTest.java`) |
| 경계 | R2: 나눠 선물한 좌석만 받는 사람의 보유 좌석 수에 들고 보낸 사람의 수에서 빠진다(4석 예매에서 2석을 받은 사람은 같은 공연에 3석이면 409 HOLD_LIMIT_EXCEEDED·2석은 201, 2석을 보낸 사람은 2석은 201·3석은 409, spec 2.2, #164) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`) |
| 정상 | R2: 입장 처리는 보유 좌석 수를 바꾸지 않는다(입장한 예매의 좌석도 지금처럼 보유 좌석 수에 들어, 같은 공연에서 2석을 입장 처리한 사용자는 3석 선점이면 409 HOLD_LIMIT_EXCEEDED, spec 2.7, #173) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckInApiTest.java`) |

- 좌석 골라 선물하기(#164): 위 나눠 선물 행을 미작성으로 더했다. 백엔드 행은 백엔드 Issue가 쓴다([결정 0665](decisions/0665-gift-seats-test-matrix-and-docs.md)).
- 결제와 선점이 부딪히는 행(5단계)은 결제가 만료 1초 전에 판정을 통과한 뒤 토스 승인(가짜 토스, #147 전에는 모의 결제)을 래치로 멈추고, 시각을 만료 시각으로 옮긴 뒤 같은 사용자가 선점한다.
  선점 요청이 결제를 기다리는 것을 확인한 뒤 래치를 푼다. 결제의 사용자 행 잠금(spec 2.4)을 빼면 선점이 201이 되어 예매 2석 + 선점 4석 = 6석이 되므로,
  되돌림 확인에서 이 테스트가 실패해야 한다([결정 0100](decisions/0100-hold-concurrency-v2.md)). #55에서 확인했다: 결제의 사용자 행 잠금을 빼자 선점이 기다리지 않고 201이 됐다.
  선점이 결제를 기다리는지는 sleep이 아니라 PostgreSQL에서 잠금을 기다리는 연결로 확인한다([결정 0143](decisions/0143-payment-concurrency-test-latch.md)).
- 입장 QR 코드와 입장 처리(#173): 위 #173 행을 미작성으로 더했다. 백엔드 행은 백엔드 Issue, 프론트 행은 프론트엔드 Issue, E2E 행은 E2E Issue가 쓴다([결정 0705](decisions/0705-check-in-test-matrix-and-docs.md)).

## R3. 선점은 5분간 유효(지연 만료)

> 현재 시각이 `expiresAt`과 같거나 이후면 만료로 보고, 다른 사용자가 선점할 수 있다. 만료는 조회·선점 시점에 판정한다.
> 선점 만료로 상태를 바꾸는 스케줄러는 두지 않는다. 다만 좌석 알림(R11)을 위해 만료 시각에 좌석을 다시 판정해 알리는 예약은 둔다. 이 예약은 저장된 상태를 바꾸지 않는다.

좌석 알림이 더하는 행(#118)은 R11 절의 계층·방법을 따른다(spec 2.2, 6.16, [결정 0443](decisions/0443-r11-test-matrix.md)).

| 구분 | 테스트 | 계층 | 상태 |
|---|---|---|---|
| 정상 | R3: 선점의 만료 시각은 만든 시각 + 5분이다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/hold/domain/HoldTest.java`) |
| 경계 | R3: 현재 시각이 만료 시각 1초 전이면 유효하고, 같거나 이후면 만료로 판정한다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/hold/domain/HoldTest.java`) |
| 경계 | R3: 좌석의 API 상태는 저장 상태가 HELD라도 좌석을 잡은 선점이 만료됐으면 AVAILABLE이다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/hold/domain/SeatAvailabilityTest.java`) |
| 경계 | R3: 만료 시각 1초 전에는 다른 사용자가 선점할 수 없다(409 SEAT_ALREADY_HELD) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldApiTest.java`) |
| 경계 | R3: 만료 시각과 같은 순간에는 다른 사용자가 선점할 수 있다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldApiTest.java`) |
| 경계 | R3: 공연 상세는 만료 시각 1초 전까지 HELD, 만료 시각부터 AVAILABLE을 보여 준다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/PerformanceApiTest.java`) |
| 정상 | R3: 작품별 공연 목록의 남은 좌석 수에 빈 좌석과 만료된 선점의 좌석은 들고, 유효한 선점의 좌석과 판매된 좌석은 빠진다. 전체 좌석 수는 상태와 관계없다(#126) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/WorkRemainingSeatsApiTest.java`) |
| 경계 | R3: 작품별 공연 목록의 남은 좌석 수에서 선점의 좌석은 만료 시각 1초 전에는 빠지고, 만료 시각과 같은 시각부터 든다(#126) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/WorkRemainingSeatsApiTest.java`) |
| 실패 | R3: 만료된 선점의 좌석을 다른 사용자가 새로 선점하면 남은 좌석 수에서 다시 빠진다(#126) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/WorkRemainingSeatsApiTest.java`) |
| 경계 | R3: 작품별 공연 목록의 남은 좌석 수는 같은 시각의 공연 상세(6.3)에서 AVAILABLE인 좌석 수와 같고, 전체 좌석 수는 상세의 좌석 수와 같다(만료 1초 전·만료 시각을 두 선점에 대해, #126) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/WorkRemainingSeatsApiTest.java`) |
| 경계 | R3: 선점 조회는 만료 시각 1초 전까지 status ACTIVE이고, 만료 시각부터 status EXPIRED를 돌려준다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldQueryAndReleaseApiTest.java`) |
| 실패 | R3: 만료된 내 선점을 해제해도 그 좌석을 새로 선점한 다른 사용자의 선점은 유지된다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldQueryAndReleaseApiTest.java`) |
| 경계 | R3: 결제 화면은 시간을 세지 않는다. 기기 시계로 만료 시각이 지나도 선점이 ACTIVE로 왔으면 결제 버튼을 막지 않는다(만료는 서버만 판단, 결정 0130) | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 실패 | R3: 선점 조회 결과가 EXPIRED면 만료 안내를 보여 주고, 결제 버튼은 남기되 누를 수 없게 한다 | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 경계 | R3: 좌석 알림은 만료 시각 1초 전까지 그 좌석을 알리지 않고, 만료 시각에 다시 판정해 AVAILABLE을 알린다. 저장 상태(좌석 HELD, 선점 ACTIVE)는 그대로다(#118) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/seatevent/SeatEventNotificationTest.java`) |
| 정상 | R3: 알림 상태가 없는 서버(다시 시작한 뒤)에 첫 연결이 생기면, 그 전에 만든 선점의 만료 시각에 AVAILABLE을 알린다(#118) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/seatevent/SeatEventNotificationTest.java`) |
| 실패 | R3: 만료 시각 전에 결제·해제된 선점의 좌석은 만료 시각에 다시 알리지 않는다(결제는 SOLD, 해제는 AVAILABLE을 그때 한 번, #118) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/seatevent/SeatEventNotificationTest.java`) |
| 정상 | R3: 만료된 선점의 좌석을 새 선점이 덮어쓰면 저장 상태는 HELD 그대로지만 API 상태가 바뀌므로 HELD를 알린다(만료 알림 AVAILABLE 뒤, #118) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/seatevent/SeatEventNotificationTest.java`) |
| 경계 | R3: 좌석 알림의 만료 판정은 처음 읽을 때 HELD였던 좌석과 연결한 뒤 선점된 좌석 모두 만료 시각 1ms 전에는 알리지 않고 만료 시각에 AVAILABLE을 알리며, 1초 규칙을 지키고(마지막 알림 뒤 0.5초에 만료되면 1초가 될 때), 결제·해제된 좌석은 다시 알리지 않는다(#120) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/seatevent/application/SeatEventHubTest.java`) |
| - | 시간을 조작해야 하므로 E2E에서 다루지 않고 백엔드에서 검증한다(`e2e/CLAUDE.md`) | E2E | 해당 없음 |
| 경계 | R3: 결제 준비는 선점의 expiresAt을 늘리지 않고, 결제창에 있는 동안 만료 시각이 지나면 다른 사용자가 그 좌석을 선점할 수 있다(spec 2.4, #145) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentPrepareApiTest.java`) |
| 경계 | R3: 선점 5분과 입장 5분은 따로 센다: 18:00 입장·18:03 선점이면 입장이 끝난 18:05 뒤에도 선점은 18:08 전까지 유효하고(선점 조회 ACTIVE), 18:08에 만료된다(spec 2.6, #153) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/AdmissionHoldApiTest.java`) |

## R4. 만료된 선점으로는 결제할 수 없음

> 만료된 선점으로 결제하면 거부한다. `409 HOLD_EXPIRED`.

| 구분 | 테스트 | 계층 | 상태 |
|---|---|---|---|
| 경계 | R4: 만료 시각 1초 전에는 결제할 수 있고, 같은 순간부터는 결제할 수 없다고 판정한다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/hold/domain/HoldTest.java`) |
| 정상 | R4: 만료 시각 1초 전의 결제 승인는 201이고 예매가 생긴다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmApiTest.java`) |
| 경계 | R4: 만료 시각과 같은 순간의 결제 승인는 409 HOLD_EXPIRED다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmApiTest.java`) |
| 실패 | R4: 만료된 선점으로 결제하면 예매가 생기지 않고, 좌석이 판매되지 않으며, 토스 승인(가짜 토스)을 부르지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmApiTest.java`) |
| 실패 | R4: 만료 뒤 다른 사용자가 좌석을 선점했으면 원래 사용자의 결제는 409 HOLD_EXPIRED이고 다른 사용자의 선점은 그대로다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmApiTest.java`) |
| 경계 | R4: 결제를 처리하는 동안 만료 시각이 지나도 다른 사용자가 그 좌석을 선점하지 못한다 | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/payment/PaymentConcurrencyTest.java`) |
| 경계 | R4: 결제가 앞 요청의 잠금을 기다리는 동안 만료 시각이 지나면, 잠근 뒤의 현재 시각으로 판정해 409 HOLD_EXPIRED이고 토스 승인을 부르지 않는다(spec 2.4) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/payment/PaymentConcurrencyTest.java`) |
| 실패 | R4: 결제 준비 응답이 409 HOLD_EXPIRED면 결제창을 열지 않고 만료 안내를 보여 주며, 결제 버튼은 남기되 누를 수 없게 하고 '뒤로 가기'는 누를 수 있다(#148) | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| - | 시간을 조작해야 하므로 E2E에서 다루지 않는다(R3과 같음) | E2E | 해당 없음 |
| 경계 | R4: 결제창에서 돌아온 승인이 선점 만료 시각 1초 전이면 201이고, 같은 순간이면 409 HOLD_EXPIRED이며 토스 승인(가짜 토스)을 부르지 않는다(spec 6.7, #145) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmApiTest.java`) |
| 실패 | R4: 만료된 선점으로 결제를 준비하면 409 HOLD_EXPIRED이고 결제 행을 만들지 않는다(spec 6.7, #145) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentPrepareApiTest.java`) |
| 경계 | R4: 토스 승인을 처리하는 동안(가짜 토스를 멈춤) 만료 시각이 지나도 결제를 마치고, 그동안 다른 사용자는 그 좌석을 선점하지 못한다(spec 2.4, #145) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/payment/PaymentConcurrencyTest.java`) |
| 실패 | R4: 결제창에서 돌아온 승인이 409 HOLD_EXPIRED면 '좌석 선점 시간(5분)이 지나 결제하지 않았습니다. 좌석을 다시 선택해 주세요.'를 보여 주고 '결제하기'를 누를 수 없게 한다. 실패 주소로 돌아왔는데 선점이 이미 EXPIRED면 취소·거절 문구 대신 만료 안내다(spec 7.3, 결정 0570, #148) | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 정상 | R4: 입장이 끝난 뒤에도 유효한 선점으로 결제 준비·승인을 할 수 있다(18:00 입장, 18:03 선점, 18:06 승인 201, spec 2.6, #153) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/AdmissionHoldApiTest.java`) |
| 실패 | R4: 입장해 있어도 만료된 선점으로 결제하면 409 HOLD_EXPIRED다(입장은 결제를 살리지 않는다, #153) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/AdmissionHoldApiTest.java`) |

- 토스 결제(#147): '토스 승인을 부르지 않는다'는 가짜 토스의 승인 호출 횟수로 본다. 되돌림 확인: 승인의 만료 판정을 빼면 `PaymentConfirmApiTest` 4건, 결제 준비의 만료 판정을 빼면 `PaymentPrepareApiTest` 3건이 실패했다.

## R5. 같은 멱등 키로는 예매가 하나만 생김

> 같은 멱등 키로 결제를 여러 번 요청해도 예매는 하나만 생기고, 같은 결과를 돌려준다. 세부는 spec 6.7.1.

| 구분 | 테스트 | 계층 | 상태 |
|---|---|---|---|
| 정상 | R5: 같은 주문 번호로 승인을 두 번 요청하면 두 번 다 같은 201이고 예매는 하나이며, 토스 승인(가짜 토스)은 한 번만 부른다(같은 응답 = 상태·Content-Type·본문 문자열, spec 6.7.1, #147) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmIdempotencyApiTest.java`) |
| 실패 | R5: 같은 주문 번호의 승인 5개가 동시에 오면 예매는 하나이고 모두 같은 201이며, 토스 승인은 한 번이다(5회 반복, spec 2.4, #147) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/payment/PaymentConcurrencyTest.java`) |
| 경계 | R5: 같은 주문의 먼저 요청이 토스 승인 뒤 500으로 끝나면 기다리던 나중 요청은 같은 토스 멱등 키로 다시 불러 201이고, 토스에서 두 번 승인되지 않는다(#147) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/payment/PaymentConcurrencyTest.java`) |
| 실패 | R5: 402로 거절된 주문을 같은 주문 번호로 다시 보내면 토스를 다시 부르지 않고 같은 402이며, 그 사이 선점이 만료·해제돼도 같다(spec 6.7.1, #147) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmIdempotencyApiTest.java`) |
| 경계 | R5: 404·409로 끝난 주문도 저장해, 같은 주문 번호로 다시 보내면 토스 승인을 부르지 않고 같은 응답이다(그 사이 상황이 바뀌어도, spec 6.7.1, #147) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmIdempotencyApiTest.java`) |
| 실패 | R5: 같은 주문 번호에 저장한 요청과 다른 paymentKey(대소문자 포함)나 amount가 오면 400 INVALID_INPUT이고 아무것도 처리하지 않는다(spec 6.7.1, #147) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmIdempotencyApiTest.java`) |
| 경계 | R5: 400(검증 실패, 금액 불일치)은 저장하지 않아 같은 주문 번호를 맞는 값으로 다시 보내면 처음 온 요청처럼 처리한다(spec 6.7.1, #147) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmIdempotencyApiTest.java`, `backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmApiTest.java`) |
| 경계 | R5: 승인 결과를 모름(가짜 토스의 '토스에서는 승인됨, 응답 못 받음', 502 PAYMENT_GATEWAY_ERROR)으로 끝난 주문을 같은 주문 번호로 다시 보내면 같은 토스 멱등 키로 다시 부르고 예매가 하나 생긴다. '토스에서도 처리 안 됨'이면 처음처럼 처리한다(spec 6.7.1, #147) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmIdempotencyApiTest.java`) |
| 실패 | R5: 토스 승인 뒤 우리 쪽이 예외(500)로 끝나면 되돌려지고 저장하지 않아, 같은 주문 번호로 다시 보내면 예매가 하나 생기고 토스에서 두 번 승인되지 않는다(spec 6.7.1, 결정 0572) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmIdempotencyApiTest.java`) |
| 경계 | R5: 결과 모름(502) 뒤 다시 보내기 전에 선점이 만료되면 409 HOLD_EXPIRED이고 토스를 부르지 않는다(토스에서 승인된 결제는 주문 정리가 취소한다, spec 6.7.1) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmIdempotencyApiTest.java`) |
| 경계 | R5: 승인된 결제의 예매를 취소(R9)하거나 선물(R10)한 뒤 같은 주문 번호로 다시 승인을 요청하면 저장한 201을 그대로 주고, 예매가 다시 생기거나 좌석이 팔리지 않는다(spec 6.7.1) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmIdempotencyApiTest.java`) |
| 실패 | R5: 저장한 응답 확인(오류 표 3번)은 요청 검증(2번) 뒤, 선점 확인(4번) 앞이다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmIdempotencyApiTest.java`) |
| 정상 | R5: 한 선점을 두 주문으로 준비해 둘 다 승인을 요청하면 하나만 201이고 다른 하나는 404 NOT_FOUND이며 그 주문은 토스 승인을 부르지 않는다(5회 반복, spec 2.4, #147) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/payment/PaymentConcurrencyTest.java`) |
| 정상 | R5: 토스 승인·결제 취소 요청의 토스 멱등 키는 confirm-{orderId}, cancel-{결제 id}(거절 뒤에는 cancel-{결제 id}-2 …, 결정 0582)이고, 주소·Basic 인증·본문이 토스 문서대로다(가짜 HTTP 서버, 결정 0571) | 백엔드 단위, 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/infra/TossPaymentsClientTest.java`, `backend/src/test/java/com/curtaincall/payment/domain/PaymentTest.java`, `backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmApiTest.java`, `backend/src/test/java/com/curtaincall/reservation/api/ReservationCancelApiTest.java`) |
| 경계 | R5: 같은 요청이 토스에서 아직 처리 중이라는 응답(IDEMPOTENT_REQUEST_PROCESSING, ALREADY_PROCESSING_REQUEST)과 승인이 아닌 2xx는 거절이 아니라 결과를 모름(502, 저장하지 않음)이다(결정 0581) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/payment/infra/TossPaymentsClientTest.java`) |
| 경계 | R5: 결제 행의 승인 응답은 그 요청(결제 키, 금액)과 함께 한 번만 저장하고, 같은 요청인지 판정한다. 다시 저장하려 하면 IllegalStateException이고 처음 응답이 남는다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/payment/domain/PaymentTest.java`) |
| 경계 | R5: 저장한 응답의 상태 코드와 code가 맞지 않으면 다른 응답을 만들지 않고 IllegalStateException을 던진다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/payment/api/StoredPaymentResponsesTest.java`) |
| 경계 | R5: 주문 번호는 모든 결제에서 하나뿐이다(DB 유니크 제약. 같은 사용자의 승인은 사용자 행에서 한 줄로 서므로 SQL로 확인, 결정 0580) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/domain/TossPaymentSchemaTest.java`) |
| 정상 | R5: 화면은 멱등 키를 만들지 않는다. 결과를 받은 승인(402, 400)과 결제창 실패 뒤의 '결제하기'는 새 주문을 준비하고, 결과를 모르는 승인(502 PAYMENT_GATEWAY_ERROR, 500, 응답 없음, code 없는 502, 10초 시간 초과)은 '결제하기' 자리의 '다시 시도'가 같은 세 값을 다시 보낸다(#148) | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 정상 | R5: 결제 준비·승인('다시 시도' 포함) 요청 중에는 '결제하기'·'다시 시도'와 '뒤로 가기'를 누를 수 없고, 두 번 눌러도 요청은 한 번만 간다 | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 정상 | R5: 결제창에서 돌아오면 돌아온 값(orderId, paymentKey, amount)으로 승인을 한 번만 보내고(StrictMode에서도), 응답을 받지 못했거나 502면 '다시 시도'가 같은 값으로 다시 보내며 그동안 주소의 결과를 지우지 않는다(spec 7.3, #145) | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| - | 같은 키 재요청은 화면 조작으로 만들 수 없어 백엔드 통합 테스트가 맡는다 | E2E | 해당 없음 |
| 실패 | R5: 한 사용자가 실제 HTTP 서버에 결제 준비한 주문 하나의 승인을 같은 주문 번호로 동시에 10번 보내면 모두 201이고 응답(상태·Content-Type·본문)이 모두 같으며, 예매는 1건이고 그 좌석은 SOLD다(5라운드, 가짜 토스, #147) | 부하(k6, PR 검사) | 작성(`load/check.js`) |
| 정상 | R5: 전체 측정(임시 환경)의 결제는 결제 준비 → 승인이고, 승인의 30%를 같은 주문 번호로 다시 보내면 처음과 같은 201이다(#147). 스테이징 측정은 결제하지 않는다(결정 0570의 6번) | 부하(k6, 수동 전체 측정) | 작성(`load/full.js`) |
| 정상 | R5: 결제한 예매를 나눠 선물한 뒤 같은 주문 번호로 다시 승인을 요청해도 토스를 부르지 않고 저장한 201(결제할 때의 예매·좌석·금액)을 그대로 주며, 예매가 새로 생기거나 원래 예매·나눠 선물로 생긴 예매가 바뀌지 않는다(spec 6.7.1, #164) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`) |

- 좌석 골라 선물하기(#164): 나눠 선물 뒤에도 저장한 승인 응답이 그대로인지 보는 행을 미작성으로 더했다(spec 6.7.1). 백엔드 Issue가 쓴다.
- 토스 결제(#147): 멱등 키가 주문 번호가 되어 `Idempotency-Key` 헤더를 쓰던 백엔드 행(헤더 형식·길이·여러 개, 같은 키 다른 선점, 다른 사용자의 같은 키, 멱등 기록 스키마·한 번만 채우기)은 기능이 없어져 지우고 위 주문 번호 행으로 바꿨다(헤더 규칙 결정 0141은 0570이 대체, 0575의 3번).
  통과시키려고 지운 것이 아니다. 다른 사용자의 주문 번호는 R6 절이 본다. 프론트의 키 만들기 행(응답을 받으면 새 키, 못 받으면 같은 키)은 #148이 같은 자리의 '다시 시도' 행으로 바꿨다. 화면이 키를 만들지 않으므로 키 테스트는 없어졌다.
  되돌림 확인: 저장한 응답을 돌려주는 분기를 빼면 `PaymentConcurrencyTest`·`PaymentConfirmIdempotencyApiTest`의 10건이 실패했다(#147).

- k6 정확성 검사(#91)는 같은 키에 저장한 응답을 돌려주지 않고 다시 처리하게 바꾸면 5라운드 모두 실패했다(201 1건, 나머지 500, [결정 0311](decisions/0311-load-pr-check.md)). 토스 결제(#147) 뒤로는 같은 자리를 주문 번호로 본다.

## R6. 로그인하지 않으면 선점·결제를 할 수 없음

> 로그인하지 않은 사용자는 줄 서기(R12), 선점과 결제를 할 수 없다. `401 AUTH_REQUIRED`.

| 구분 | 테스트 | 계층 | 상태 |
|---|---|---|---|
| 정상 | R6: 유효한 토큰이면 선점을 할 수 있다(같은 요청에 토큰이 없으면 401 AUTH_REQUIRED) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldApiTest.java`) |
| 정상 | R6: 유효한 토큰이면 선점 조회·해제를 쓸 수 있다(같은 요청에 토큰이 없으면 401 AUTH_REQUIRED) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldQueryAndReleaseApiTest.java`) |
| 정상 | R6: 유효한 토큰이면 결제 준비·승인·내 예매를 쓸 수 있다(같은 요청에 토큰이 없으면 401 AUTH_REQUIRED) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmApiTest.java`) |
| 정상 | R6: 로그인 API로 받은 토큰으로 선점까지 할 수 있다(실제 흐름) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldApiTest.java`) |
| 정상 | R6: 로그인 API로 받은 토큰은 인증을 통과하고(등록되지 않은 비공개 경로가 404), 토큰이 없으면 401이다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/AuthenticationTest.java`) |
| 정상 | R6: 같은 키로 서명한 정상 토큰은 인증을 통과한다(등록되지 않은 비공개 경로가 404) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/AuthenticationTest.java`) |
| 실패 | R6: 토큰 없이 선점·선점 조회·해제·결제·내 예매·예매 상세·예매 취소·예매 선물을 부르면 401 AUTH_REQUIRED다(기능 경로가 없어도 보안 설정으로. 예매 상세·취소는 #104, 선물은 #112) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/AuthenticationTest.java`) |
| 실패 | R6: 서명이 다르거나 형식이 잘못된 토큰은 401 AUTH_REQUIRED다(다른 키, 서명·내용 변조, alg none, JWT 아님, exp 없음, sub 없음·숫자 아님·long 범위 밖) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/AuthenticationTest.java`) |
| 경계 | R6: sub가 long 최댓값인 토큰은 인증을 통과하고, 1 더 크면 401 AUTH_REQUIRED다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/AuthenticationTest.java`) |
| 정상 | R6: sub가 1 이상의 long을 부호·앞자리 0 없이 쓴 값이면 사용자 id로 받는다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/auth/infra/JwtConfigTest.java`) |
| 실패 | R6: sub가 없거나 0·음수·부호·앞자리 0·공백·소수·문자·long 범위 밖이면 사용자 id로 받지 않는다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/auth/infra/JwtConfigTest.java`) |
| 경계 | R6: 토큰 검증기는 주입한 시계로 만료를 판정한다(exp와 같은 시각은 허용, 1초 지나면 거부) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/auth/infra/JwtConfigTest.java`) |
| 실패 | R6: 토큰 검증기는 exp가 없는 토큰과 sub가 사용자 id가 아닌 토큰을 거부한다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/auth/infra/JwtConfigTest.java`) |
| 실패 | R6: 같은 키로 만든 인코더·디코더에서 정상 토큰은 통과하고, 서명이 맞아도 검증 규칙(sub, 만료)에 걸리면 거부한다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/auth/infra/JwtConfigTest.java`) |
| 실패 | R6: 401의 WWW-Authenticate는 토큰이 없으면 Bearer이고, 토큰이 잘못됐으면 Bearer error="invalid_token"이다(결정 0034) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/AuthenticationTest.java`) |
| 실패 | R6: 공개 경로에서 @CurrentUserId를 쓰면 토큰 없는 요청은 500이 아니라 401 AUTH_REQUIRED다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/api/CurrentUserIdTest.java`) |
| 실패 | R6: prod 프로필에서 POST /api/test-support/reset은 토큰이 없으면 401 AUTH_REQUIRED다(운영 설정 그대로 띄운 컨텍스트) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/ProdProfileTest.java`) |
| 정상 | R6: prod 프로필에서 POST /api/test-support/reset은 시연 계정으로 로그인한 유효한 토큰이 있어도 404 NOT_FOUND이고 데이터를 지우지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/ProdProfileTest.java`) |
| 실패 | R6: Bearer 뒤가 비었거나 Bearer가 아닌 인증 헤더는 토큰이 없는 것과 같이 401 AUTH_REQUIRED다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/AuthenticationTest.java`) |
| 경계 | R6: exp 1초 전과 exp와 같은 시각의 토큰은 허용하고, exp 1초 뒤 토큰은 401 AUTH_REQUIRED다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/AuthenticationTest.java`) |
| 경계 | R6: 공연 목록과 공연 상세는 토큰 없이 200이다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/PerformanceApiTest.java`) |
| 경계 | R6: 인증 없이 열리는 경로(POST 로그인, POST 회원가입, GET 공연, GET health)는 토큰 없이 인증 검사를 지나고, 공개 경로라도 정해진 메서드가 아니면 401 AUTH_REQUIRED다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/AuthenticationTest.java`) |
| 정상 | R6: 작품별 공연 목록(GET /api/works)은 토큰 없이 200이다(#96) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/WorkApiTest.java`) |
| 경계 | R6: GET /api/works만 공개다. 다른 메서드(POST·PUT·PATCH·DELETE)와 그 아래 경로(GET /api/works/1)는 토큰 없이 401 AUTH_REQUIRED다(#96, 결정 0332) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/WorkApiTest.java`) |
| 정상 | R6: 좌석 알림(GET /api/performances/{id}/seat-events)은 토큰 없이 연결된다(공개 경로 GET /api/performances/**, 비동기로 이어지는 응답도 인증 검사에 막히지 않는다, #118) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/seatevent/api/SeatEventApiTest.java`) |
| 실패 | R6: 작품별 공연 목록에 잘못되거나 만료된 토큰을 붙이면 401 AUTH_REQUIRED다(spec 3.1) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/WorkApiTest.java`) |
| 정상 | R6: 유효한 토큰이면 예매 상세·예매 취소를 쓸 수 있다(같은 요청에 토큰이 없으면 401 AUTH_REQUIRED이고 취소되지 않는다, #102) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationCancelApiTest.java`) |
| 정상 | R6: 유효한 토큰이면 예매를 선물할 수 있다(같은 요청에 토큰이 없으면 401 AUTH_REQUIRED이고 예매가 옮겨지지 않는다, #110) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationGiftApiTest.java`) |
| 실패 | R6: 로그인하지 않고 내 예매 화면에 들어가면 로그인 화면으로 보내고, 로그인하면 내 예매 화면으로 돌아온다(실제 경로) | 프론트 | 작성(`frontend/src/pages/reservations/MyReservationsPage.test.tsx`) |
| 실패 | R6: 로그인 전에 헤더의 내 예매를 누르면 로그인 화면으로 가고, 로그인하면 내 예매 화면으로 온다 | 프론트 | 작성(`frontend/src/components/Header.test.tsx`) |
| 실패 | R6: 내 예매 요청이 401 AUTH_REQUIRED면 화면이 따로 처리하지 않아도 공통 처리로 로그인 화면에 가고, 로그인하면 내 예매로 돌아온다 | 프론트 | 작성(`frontend/src/pages/reservations/MyReservationsPage.test.tsx`) |
| 실패 | R6: 로그인하지 않고 예매 상세 화면에 들어가면 로그인 화면으로 보내고, 로그인하면 예매 상세 화면으로 돌아온다(실제 경로, #102) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 실패 | R6: 취소 요청이 401 AUTH_REQUIRED면 화면이 따로 처리하지 않아도 공통 처리로 로그인 화면에 가고, 로그인하면 예매 상세로 돌아온다(#102) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 실패 | R6: 선물 요청이 401 AUTH_REQUIRED면 화면이 따로 처리하지 않아도 공통 처리로 로그인 화면에 가고, 로그인하면 예매 상세로 돌아온다(#110) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 실패 | R6: 로그인하지 않고 좌석 선택 화면에 들어가면 로그인 화면으로 보내고, 로그인하면 좌석 선택 화면으로 돌아온다(실제 경로) | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 실패 | R6: 선점 요청이 401 AUTH_REQUIRED면 화면이 따로 처리하지 않아도 공통 처리로 로그인 화면에 가고, 로그인하면 좌석 선택 화면으로 돌아온다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 실패 | R6: 로그인하지 않고 결제 화면에 들어가면 로그인 화면으로 보내고, 로그인하면 결제 화면으로 돌아온다(실제 경로) | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 실패 | R6: 결제 준비가 401 AUTH_REQUIRED면 해제 요청 없이 로그인 화면으로 가고, 다시 로그인하면 결제 화면으로 돌아와 같은 선점으로 결제할 수 있다. 돌아온 승인이 401이면 다시 로그인한 뒤 결과가 붙은 주소로 돌아와 같은 세 값으로 승인을 다시 보낸다(#148) | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 실패 | R6: 토큰 없이 로그인이 필요한 화면에 들어가면 로그인 화면으로 보내고, 로그인하면 원래 경로(쿼리 포함)로 돌아온다(가드 아래 테스트용 화면) | 프론트 | 작성(`frontend/src/auth/RequireAuth.test.tsx`) |
| 경계 | R6: 가드가 보낸 로그인 화면에서 한 번 실패해도, 다시 로그인하면 원래 경로로 돌아온다 | 프론트 | 작성(`frontend/src/auth/RequireAuth.test.tsx`) |
| 정상 | R6: 토큰이 있으면 로그인이 필요한 화면을 그대로 보여 준다 | 프론트 | 작성(`frontend/src/auth/RequireAuth.test.tsx`) |
| 실패 | R6: API가 401 AUTH_REQUIRED를 주면 토큰을 지우고 로그인 화면으로 보내며 로그인이 필요하다는 문구를 보여 준다 | 프론트 | 작성(`frontend/src/auth/AuthRequiredRedirect.test.tsx`, `frontend/src/api/client.test.ts`) |
| 실패 | R6: AUTH_REQUIRED로 토큰이 지워지면 헤더가 바로 로그인으로 바뀐다(로그인 화면에 있어 화면 이동이 없어도) | 프론트 | 작성(`frontend/src/components/Header.test.tsx`) |
| 실패 | R6: AUTH_REQUIRED로 로그인 화면에 온 뒤 로그인하면 원래 화면(쿼리 포함)으로 돌아온다 | 프론트 | 작성(`frontend/src/auth/AuthRequiredRedirect.test.tsx`) |
| 경계 | R6: 요청 두 개가 AUTH_REQUIRED를 받고 두 번째가 로그인 화면에 온 뒤에 끝나도, 로그인하면 원래 화면으로 돌아온다 | 프론트 | 작성(`frontend/src/auth/AuthRequiredRedirect.test.tsx`) |
| 경계 | R6: 인증이 필요한 API의 다른 401(INVALID_CREDENTIALS)에는 토큰을 지우거나 화면을 옮기지 않는다 | 프론트 | 작성(`frontend/src/auth/AuthRequiredRedirect.test.tsx`, `frontend/src/api/client.test.ts`) |
| 경계 | R6: 인증이 필요한 API의 다른 오류(500)에는 토큰을 지우거나 화면을 옮기지 않는다 | 프론트 | 작성(`frontend/src/auth/AuthRequiredRedirect.test.tsx`) |
| 경계 | R6: 다시 로그인한 뒤에 끝난 이전 요청의 AUTH_REQUIRED는 새 토큰을 지우거나 로그인 화면으로 다시 보내지 않는다(보낸 토큰과 지금 토큰 비교) | 프론트 | 작성(`frontend/src/auth/AuthRequiredRedirect.test.tsx`, `frontend/src/api/client.test.ts`) |
| 경계 | R6: 토큰 없이 보낸 요청이 AUTH_REQUIRED를 받으면 알리고, 그 사이 로그인했으면 알리지 않는다 | 프론트 | 작성(`frontend/src/api/client.test.ts`) |
| 경계 | R6: 로그인 화면 경로 끝에 /가 붙어 있어도(/login/) 늦게 온 AUTH_REQUIRED가 돌아갈 경로를 덮지 않는다 | 프론트 | 작성(`frontend/src/auth/AuthRequiredRedirect.test.tsx`) |
| 경계 | R6: 요청이 AUTH_REQUIRED로 끝나도 결제·좌석 선택·내 예매 화면에는 '로그인이 필요합니다.'를 그리지 않는다(로그인 화면에만 보인다. 다시 로그인한 뒤에 끝난 이전 요청으로 확인, 결정 0132) | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`, `frontend/src/pages/seat/SeatSelectPage.test.tsx`, `frontend/src/pages/reservations/MyReservationsPage.test.tsx`) |
| 경계 | R6: 로그인 실패(401 INVALID_CREDENTIALS)는 토큰을 지우거나 화면을 옮기지 않고 안내 문구만 보여 준다 | 프론트 | 작성(`frontend/src/pages/login/LoginPage.test.tsx`) |
| 정상 | R6: 로그인 요청에는 저장된 토큰이 있어도 Authorization 헤더를 붙이지 않는다 | 프론트 | 작성(`frontend/src/api/auth.test.ts`) |
| 정상 | R6: 회원가입 요청에는 저장된 토큰이 있어도 Authorization 헤더를 붙이지 않는다(공개 API, spec 6.11) | 프론트 | 작성(`frontend/src/api/auth.test.ts`) |
| 정상 | R6: 돌아갈 화면이 있으면 가입한 뒤 그 화면(쿼리 포함)으로 간다 | 프론트 | 작성(`frontend/src/pages/signup/SignupPage.test.tsx`) |
| 정상 | R6: 가드가 보낸 로그인 화면에서 회원가입 링크로 가서 가입하면 원래 화면(쿼리 포함)으로 돌아온다 | 프론트 | 작성(`frontend/src/pages/signup/SignupPage.test.tsx`) |
| 경계 | R6: 로그인 → 회원가입 → 로그인 링크로 돌아와 로그인해도, 헤더의 회원가입·로그인 링크로 오가도(지금 화면 링크를 다시 눌러도) 돌아갈 화면을 잃지 않는다 | 프론트 | 작성(`frontend/src/pages/signup/SignupPage.test.tsx`) |
| 경계 | R6: AUTH_REQUIRED로 온 로그인 화면의 '로그인이 필요합니다.' 안내는 회원가입 화면으로 넘기지 않고, 돌아온 로그인 화면에도 다시 보이지 않는다 | 프론트 | 작성(`frontend/src/pages/signup/SignupPage.test.tsx`) |
| 실패 | R6: AUTH_REQUIRED를 받으면 닉네임도 지우고 헤더의 "OO님"이 사라진다 | 프론트 | 작성(`frontend/src/components/Header.test.tsx`) |
| 정상 | R6: 작품 목록 요청(GET /api/works)에는 저장된 토큰이 있어도 Authorization 헤더를 붙이지 않는다(API 함수, 공연 목록 화면, 작품 화면, #97) | 프론트 | 작성(`frontend/src/api/works.test.ts`, `frontend/src/pages/performances/PerformanceListPage.test.tsx`, `frontend/src/pages/works/WorkPage.test.tsx`) |
| 정상 | R6: 로그인하지 않아도 공연 목록을 볼 수 있다 | 프론트 | 작성(`frontend/src/pages/performances/PerformanceListPage.test.tsx`) |
| 정상 | R6: 로그인하지 않고 작품 화면의 시간 버튼을 누르면 로그인 화면으로 가고, 로그인하면 그 회차의 좌석 선택 화면으로 돌아온다(#97) | 프론트 | 작성(`frontend/src/pages/works/WorkPage.test.tsx`) |
| 정상 | R6: 로그인하지 않아도 작품 화면(회차 선택)을 볼 수 있다(#97) | 프론트 | 작성(`frontend/src/pages/works/WorkPage.test.tsx`) |
| 정상 | R6: 내 예매 요청(GET /api/reservations)에는 저장된 토큰을 Bearer로 붙인다 | 프론트 | 작성(`frontend/src/api/reservations.test.ts`) |
| 정상 | R6: 예매 상세(GET /api/reservations/{id})와 예매 취소(POST /api/reservations/{id}/cancel) 요청에는 저장된 토큰을 Bearer로 붙인다(API 함수와 화면, #102) | 프론트 | 작성(`frontend/src/api/reservations.test.ts`, `frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 정상 | R6: 예매 선물 요청(POST /api/reservations/{id}/gift)에는 저장된 토큰을 Bearer로 붙인다(API 함수와 화면, #110) | 프론트 | 작성(`frontend/src/api/reservations.test.ts`, `frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 정상 | R6: 공연 상세 요청에는 저장된 토큰이 있어도 Authorization 헤더를 붙이지 않는다(API 함수와 좌석 선택 화면) | 프론트 | 작성(`frontend/src/api/performances.test.ts`, `frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 정상 | R6: 선점 요청(POST /api/holds)에는 저장된 토큰을 Bearer로 붙인다(API 함수와 좌석 선택 화면) | 프론트 | 작성(`frontend/src/api/holds.test.ts`, `frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 정상 | R6: 선점 조회·해제와 결제 준비·승인 요청에는 저장된 토큰을 Bearer로 붙인다(API 함수와 결제 화면) | 프론트 | 작성(`frontend/src/api/holds.test.ts`, `frontend/src/api/payments.test.ts`, `frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 정상 | R6: 공개 API 요청에는 저장된 토큰이 있어도 붙이지 않는다 | 프론트 | 작성(`frontend/src/api/client.test.ts`) |
| 정상 | R6: 좌석 알림 연결은 저장된 토큰이 있어도 토큰 없이 같은 출처의 `/api/performances/{id}/seat-events`로 연다(주소에도 토큰을 넣지 않는다, #118) | 프론트 | 작성(`frontend/src/api/seatEvents.test.ts`, `frontend/src/pages/seat/SeatSelectPage.realtime.test.tsx`) |
| 정상 | R6: 인증이 필요한 요청에는 저장된 토큰을 Bearer로 붙인다 | 프론트 | 작성(`frontend/src/api/client.test.ts`) |
| 경계 | R6: 인증이 필요한 요청이라도 저장된 토큰이 없으면 헤더 없이 보낸다 | 프론트 | 작성(`frontend/src/api/client.test.ts`) |
| 실패 | R6: 로그인하지 않고 좌석 선택 화면에 들어가면 로그인 화면으로 이동하고, 로그인하면 그 화면으로 돌아온다(시나리오 4) | E2E | 작성(`e2e/tests/auth-guard.spec.ts`) |
| 정상 | R6: 로그인하지 않고 좌석 선택 화면에 들어가 로그인 화면의 회원가입 링크로 가입하면, 그 화면으로 돌아와 헤더에 닉네임이 보이고 예매까지 할 수 있다(시나리오 7, 실제 서버) | E2E | 작성(`e2e/tests/signup.spec.ts`) |
| 정상 | R6: 로그인하지 않고 공연 목록의 작품 카드 → 작품 화면의 날짜 → 시간을 고르면 로그인 화면을 거쳐 그 회차의 좌석 선택 화면이 열린다(시나리오 8, 실제 서버, #97) | E2E | 작성(`e2e/tests/works-list.spec.ts`) |
| 실패 | R6: 토큰 없이 결제 준비·결제 승인을 부르면 401 AUTH_REQUIRED다(spec 6.7, #145) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentPrepareApiTest.java`, `backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmApiTest.java`) |
| 실패 | R6: 다른 사용자의 주문 번호로 승인을 요청하면 404 NOT_FOUND이고 토스 승인을 부르지 않으며 그 주문에 아무것도 저장하지 않는다(spec 6.7.1, #145) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmApiTest.java`) |
| 실패 | R6: 결제 준비·승인 요청에는 저장된 토큰을 Bearer로 붙이고 Idempotency-Key 헤더는 보내지 않는다(spec 6.7.1, #145) | 프론트 | 작성(`frontend/src/api/payments.test.ts`, `frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 실패 | R6: 토큰 없이 줄 서기·순서 확인·나가기를 부르면 401 AUTH_REQUIRED다(대기열의 GET은 공개 경로 GET /api/performances/**에서 빠진다, spec 6.17, #153) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/QueueApiTest.java`) |
| 정상 | R6: 대기열을 더해도 공연 상세(6.3)와 좌석 알림(6.16)은 토큰 없이 된다(#153) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/QueueApiTest.java`, `backend/src/test/java/com/curtaincall/seatevent/api/SeatEventApiTest.java`) |
| 정상 | R6: 줄 서기·순서 확인·나가기는 저장된 토큰을 붙여 보낸다(#153) | 프론트 | 작성(`frontend/src/api/queue.test.ts`, `frontend/src/pages/seat/SeatSelectPage.queue.test.tsx`) |
| 실패 | R6: 로그인하지 않은 회차 목록·입장 처리(GET /api/staff/performances, POST /api/staff/performances/{id}/check-ins)는 401 AUTH_REQUIRED이고 입장을 기록하지 않는다(spec 6.18, #173) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/StaffAuthorizationApiTest.java`) |
| 실패 | R6: 직원이 아닌 회원의 회차 목록·입장 처리는 403 FORBIDDEN(본문이 잘못돼도 403, 401 다음)이고 입장을 기록하지 않는다(spec 3.4, 6.18, #173) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/StaffAuthorizationApiTest.java`) |
| 실패 | R6: 직원 계정의 줄 서기·순서 확인·나가기, 선점, 결제 준비·승인은 401 다음에 403 FORBIDDEN이고 Redis·토스를 부르지 않으며 줄·선점·주문이 생기지 않는다(시작한 공연·없는 공연이어도 403, spec 3.4, 6.4, 6.7, 6.17, #173) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/StaffAuthorizationApiTest.java`) |
| 정상 | R6: 직원 행을 지우면 이미 발급한 토큰의 다음 입장 처리부터 403이고, 직원 행을 더하면 다시 로그인하지 않아도 입장 처리가 된다(역할을 요청마다 DB에서 읽음, 결정 0702의 6번, #173) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/StaffAuthorizationApiTest.java`) |
| 정상 | R6: 직원 화면(/staff, /staff/performances/:performanceId)은 로그인하지 않으면 /login으로 가고 로그인하면 돌아오며, 직원이 아니면 요청 없이 '직원만 쓸 수 있는 화면입니다.'만 보인다(요청이 403이어도 같은 문구, spec 7.14, #173) | 프론트 | 작성(`frontend/src/pages/staff/StaffPerformancesPage.test.tsx`, `frontend/src/pages/staff/CheckInPage.test.tsx`) |
| 정상 | R6: 직원으로 로그인하면 /staff로 가고, 직원이 좌석 선택 화면에 들어가면 줄 서기를 보내지 않고 '직원 계정으로는 예매할 수 없습니다.'를 보인다(spec 7.1, 7.2, #173) | 프론트 | 작성(`frontend/src/pages/login/LoginPage.test.tsx`, `frontend/src/pages/seat/SeatSelectPage.staff.test.tsx`) |

토큰 검증(서명, 형식, 만료) 테스트는 실제로 서명한 토큰으로 요청한다. `spring-security-test`의 `jwt()`는 토큰 해석을 건너뛰어
이 경우를 검증하지 못한다. `backend/CLAUDE.md`가 말하는 '로그인부터 토큰 사용까지의 실제 흐름' 통합 테스트에 해당한다.
- 입장 QR 코드와 입장 처리(#173): 위 #173 행을 미작성으로 더했다. 백엔드 행은 백엔드 Issue, 프론트 행은 프론트엔드 Issue, E2E 행은 E2E Issue가 쓴다([결정 0705](decisions/0705-check-in-test-matrix-and-docs.md)).

## R7. 시작한 공연은 예매할 수 없음

> 현재 시각이 공연 `startsAt`과 같거나 이후면 시작한 공연이다. 시작한 공연은 공연 목록에 나오지 않고,
> 공연 상세와 좌석 조회·선점·결제는 `409 PERFORMANCE_STARTED`로 거절한다. 내 예매(목록·상세)와 내 선점 조회·해제는 그대로다.
> 시작한 공연의 예매 취소(R9)와 선물(R10)은 `409 PERFORMANCE_STARTED`로 거절한다.
> 좌석 알림(R11) 연결도 `409 PERFORMANCE_STARTED`로 거절하고, 연결 중에 공연이 시작하면 그것을 알린다.
> 시작한 공연에는 줄을 설 수 없고(R12, `409 PERFORMANCE_STARTED`), 기다리는 중에 공연이 시작하면 줄에서 뺀다.

백엔드 통합 테스트는 `StartedPerformanceApiTest` 한 파일에 모았다(목록·상세·선점·결제가 같은 공연·같은 경계를 쓴다). 오류 검사 순서는 결정 0231, 해제는 결정 0232다.

| 구분 | 테스트 | 계층 | 상태 |
|---|---|---|---|
| 정상 | R7: 시작 1초 전에는 시작하지 않은 공연이다(1나노초 전, 한참 전 포함) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/performance/domain/PerformanceTest.java`) |
| 경계 | R7: 현재 시각이 시작 시각과 같으면 시작한 공연이고, 그 뒤에도 시작한 공연이다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/performance/domain/PerformanceTest.java`) |
| 정상 | R7: 시작 1초 전에는 공연 목록에 나온다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 경계 | R7: 시작 시각과 같으면 공연 목록에 나오지 않고, 아직 시작하지 않은 공연만 시작 시각 순서대로 나온다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 실패 | R7: 모든 공연이 시작했으면 공연 목록은 빈 목록이다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 경계 | R7: 작품별 공연 목록에서 시작 1초 전인 회차는 나오고, 시작 시각이 된 회차는 빠진다(같은 작품의 다른 회차는 남는다, #96) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/WorkApiTest.java`) |
| 실패 | R7: 모든 회차가 시작한 작품은 작품별 공연 목록에서 빠지고, 작품 순서는 남은 회차로 정한다(#96) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/WorkApiTest.java`) |
| 실패 | R7: 모든 회차가 시작했으면 작품별 공연 목록은 빈 목록이다(#96) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/WorkApiTest.java`) |
| 정상 | R7: 시작 1초 전에는 공연 상세와 좌석을 200으로 준다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 경계 | R7: 시작 시각과 같거나 이후면(0초, 1초, 하루) 공연 상세와 좌석은 409 PERFORMANCE_STARTED다(좌석을 주지 않는다) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 실패 | R7: 없는 공연은 시작 시각과 상관없이 404 NOT_FOUND다(404가 먼저) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 정상 | R7: 시작 1초 전에는 선점할 수 있다(201) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 경계 | R7: 시작 시각과 같거나 이후면(0초, 1초, 하루) 선점은 409 PERFORMANCE_STARTED이고 어떤 좌석도 선점되지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 실패 | R7: 시작한 공연이어도 그 공연의 좌석이 아닌 것이 있으면 404 NOT_FOUND다(404가 R7보다 먼저) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 실패 | R7: 시작한 공연에 4석 한도를 넘는 선점을 요청하면 HOLD_LIMIT_EXCEEDED가 아니라 409 PERFORMANCE_STARTED다(R7이 R2보다 먼저) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 실패 | R7: 시작 전에 다른 사용자가 선점한 좌석을 시작한 뒤 선점하면 SEAT_ALREADY_HELD가 아니라 409 PERFORMANCE_STARTED다(R7이 R1보다 먼저) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 정상 | R7: 시작 전에 만든 선점은 시작 1초 전에 결제할 수 있다(201) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 경계 | R7: 유효한 선점이어도 공연이 시작했으면(0초, 1초) 결제 준비는 409 PERFORMANCE_STARTED이고 결제 행을 만들지 않으며, 결제창에서 돌아온 승인도 409이고 토스 승인을 부르지 않으며 선점·좌석은 그대로이고 그 주문에 409를 저장한다(#147) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 실패 | R7: 공연이 시작한 뒤 같은 키로 다시 결제해도 저장한 409 PERFORMANCE_STARTED를 그대로 돌려준다(R5) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 실패 | R7: 공연이 시작하기 전에 같은 키에 저장한 응답(402)이 있으면 시작한 뒤에도 그 응답을 돌려준다(저장된 응답이 R7보다 먼저) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 실패 | R7: 공연이 시작한 뒤 다른 사용자의 선점을 결제하면 404 NOT_FOUND다(404가 R7보다 먼저) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 실패 | R7: 선점이 만료되고 공연도 시작했으면 HOLD_EXPIRED가 아니라 409 PERFORMANCE_STARTED다(R7이 R4보다 먼저) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 실패 | R7: 공연이 시작했으면 토스가 거절할 차례여도 402가 아니라 409 PERFORMANCE_STARTED다(토스 승인을 부르지 않는다) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 정상 | R7: 공연이 시작해도 내 선점 조회는 200이고 공연 정보를 그대로 담는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 정상 | R7: 공연이 시작해도 내 선점 해제는 204이고 좌석을 되돌린다(결정 0232) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 정상 | R7: 공연이 시작해도 내 예매는 그 공연의 예매를 공연 정보와 함께 준다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 정상 | R7: 공연이 시작해도 내 예매 상세는 200이고 공연 정보와 seatMap을 그대로 담으며 cancellation은 CLOSED다(#102) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 경계 | R7: 공연이 시작했으면(0초, 1초, 하루) 예매 취소는 409 PERFORMANCE_STARTED이고, 토스 결제 취소를 부르지 않으며 예매·좌석·결제는 그대로다(시작 1초 전은 R9의 CANCEL_DEADLINE_PASSED, #102) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 경계 | R7: 공연이 시작했으면(0초, 1초, 하루) 예매 선물은 409 PERFORMANCE_STARTED이고 예매는 보낸 사람의 것 그대로다(시작 1초 전은 204, #110) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 실패 | R7: 시작한 공연의 선물받은 예매를 받는 사람이 선물하면 REGIFT_NOT_ALLOWED가 아니라 409 PERFORMANCE_STARTED다(R7이 먼저, #110) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 경계 | R7: 시드 파일의 고정 일시가 모두 지난 뒤(2028년)에도 시드(시드 파일 + 공연 주기 생성)를 넣으면 시작 전 공연으로 spec 2.5 최소 조건을 만족한다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/PerformanceSeedTest.java`) |
| 경계 | R7: 시드 파일의 고정 일시가 모두 지난 뒤(2028년)에 E2E 초기화를 해도 공연 목록에 시작 전 공연이 나오고 시드 조건(2.5)을 만족한다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/testsupport/TestDataResetApiTest.java`) |
| 실패 | R7: 시작한 공연이면(409 PERFORMANCE_STARTED) 좌석 선택 화면은 안내 문구와 '공연 목록' 링크만 보여 주고 좌석은 보여 주지 않는다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 실패 | R7: 선점 요청이 409 PERFORMANCE_STARTED면 안내 문구와 '공연 목록' 링크를 보여 주고, 고른 좌석을 비운 뒤 모든 좌석을 '선택 불가'로 바꿔 막으며 다시 불러오지 않는다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 실패 | R7: 409 SEAT_ALREADY_HELD 뒤 다시 불러오기가 409 PERFORMANCE_STARTED면 두 문구와 '공연 목록' 링크를 보여 주고 모든 좌석을 '선택 불가'로 막는다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 실패 | R7: 결제 준비·승인 응답이 409 PERFORMANCE_STARTED면 안내 문구와 '공연 목록' 링크를 보여 주고, '결제하기'는 남기되 누를 수 없으며 '뒤로 가기'는 누를 수 있다(#148) | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 실패 | R7: 409 PERFORMANCE_STARTED 뒤 '공연 목록' 링크를 누르면 해제 요청을 보낸 뒤 공연 목록으로 간다 | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 경계 | R7: 409 PERFORMANCE_STARTED가 아닌 결제 오류에는 '공연 목록' 링크를 보여 주지 않는다 | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 실패 | R7: 예매 상세의 cancellation이 CLOSED면 '예매 취소'는 남기되 누를 수 없고 CLOSED 안내를 보여 주며, '좌석 보기'는 열 수 있다(기기 시계로는 시작 전이어도, #102. 안내 문구와 '선물하기'는 #113에서 아래 #110 행대로 고쳤다) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 실패 | R7: 취소 응답이 409 PERFORMANCE_STARTED면 확인 창을 닫고 CLOSED와 같이 보여 주며 '이미 시작된 공연이라 예매할 수 없습니다.'는 보여 주지 않는다(초점은 안내 문구로, #102) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 실패 | R7: cancellation이 CLOSED면 '예매 취소'·'선물하기'를 모두 남기되 누를 수 없고 '시작한 공연은 취소하거나 선물할 수 없습니다.' 하나만 보여 준다(선물받은 예매여도. 위 두 행의 CLOSED 문구를 이것으로 고친다, #110) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 실패 | R7: 선물 응답이 409 PERFORMANCE_STARTED면 선물 창을 닫고 CLOSED와 같이 보여 준다(#110) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 정상 | R7: 시작 1초 전에는 좌석 알림에 연결된다(200 text/event-stream, #118) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/seatevent/api/SeatEventApiTest.java`) |
| 경계 | R7: 시작 시각과 같거나 이후면(0초, 1초) 좌석 알림 연결은 409 PERFORMANCE_STARTED이고 ProblemDetail로 응답한다(Accept: text/event-stream이어도, #118) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/seatevent/api/SeatEventApiTest.java`) |
| 실패 | R7: 없는 공연의 좌석 알림 연결은 시작 시각과 상관없이 404 NOT_FOUND다(404가 R7보다 먼저, #118) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/seatevent/api/SeatEventApiTest.java`) |
| 경계 | R7: 연결 중에 시작 1초 전에는 started를 보내지 않고, 시작 시각이 되면 started(data `{}`)를 보낸 뒤 연결을 닫는다. 그때 모아 둔 좌석 변화는 보내지 않는다(#118) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/seatevent/SeatEventNotificationTest.java`) |
| 경계 | R7: 마지막 좌석 알림을 보낸 지 1초가 지나지 않아 시작 시각이 되면 started는 1초가 지날 때 간다(#118) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/seatevent/application/SeatEventHubTest.java`) |
| 실패 | R7: 연결 수가 한도여도 시작한 공연의 좌석 알림 연결은 409 PERFORMANCE_STARTED다(409가 503보다 먼저, #120) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/seatevent/api/SeatEventApiTest.java`) |
| 경계 | R7: 요청 검사(409) 뒤 좌석 알림 서버에 등록하는 사이에 시작 시각이 지났으면 연결하고 곧바로 started를 보낸 뒤 닫는다(연결 중에 시작한 것과 같다). 시작 시각이 지났는데 아직 started를 보내기 전에 받은 좌석 변화·다시 맞추기와, started가 1초를 기다리는 동안의 만료는 보내지 않는다(#120) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/seatevent/application/SeatEventHubTest.java`) |
| 실패 | R7: 화면을 열 때 공연 상세가 409 PERFORMANCE_STARTED면 좌석 알림에 연결하지 않는다(#118) | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.realtime.test.tsx`) |
| 실패 | R7: started 알림을 받으면 시작 안내와 '공연 목록' 링크를 보여 주고, 고른 좌석을 비운 뒤 모든 좌석을 '선택 불가'로 막으며, 떠 있던 안내와 끊김 안내를 지우고 연결을 닫아 다시 연결하지 않는다(#118) | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.realtime.test.tsx`) |
| 실패 | R7: 선점 요청 중에 받은 started는 응답을 처리한 뒤 반영한다(201이면 결제 화면으로 간다, #118) | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.realtime.test.tsx`) |
| 실패 | R7: 맞추려고 다시 불러온 공연 상세가 409 PERFORMANCE_STARTED면 started와 같이 보여 주고, 선점 요청이 409 PERFORMANCE_STARTED여도 연결을 닫고 다시 연결하지 않는다(#118) | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.realtime.test.tsx`) |
| 실패 | R7: 끊긴 동안 공연이 시작해 다시 연결이 거절되면 끊김 안내가 남고 다시 연결을 계속하며, 이유를 알려고 공연 상세를 불러오지 않는다('좌석 선택 완료'를 누르면 409 PERFORMANCE_STARTED 처리, #118 세션에서 사람이 정함) | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.realtime.test.tsx`) |
| 경계 | R7: 결제창에서 돌아온 승인이 공연 시작 시각과 같은 순간이면 409 PERFORMANCE_STARTED이고(선점이 만료됐어도 이것이 먼저) 토스 승인을 부르지 않는다(spec 6.7, #145) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 실패 | R7: 시작한 공연의 선점으로 결제를 준비하면 409 PERFORMANCE_STARTED이고 결제 행을 만들지 않는다(spec 6.7, #145) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`, `backend/src/test/java/com/curtaincall/payment/api/PaymentPrepareApiTest.java`) |
| 실패 | R7: 시작한 공연의 예매 취소는 409 PERFORMANCE_STARTED이고 토스 결제 취소를 부르지 않는다(spec 6.13, #145) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/StartedPerformanceApiTest.java`) |
| 경계 | R7: 시작 1초 전의 줄 서기는 200이고, 시작한 공연(같은 시각 포함)에 줄을 서면 409 PERFORMANCE_STARTED다(spec 6.17, #153) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/QueueApiTest.java`) |
| 경계 | R7: 기다리는 중에 공연이 시작하면 순서 확인이 409 PERFORMANCE_STARTED이고 그 사용자는 줄에서 빠진다(시작 1초 전의 확인은 200, #153) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/QueueApiTest.java`) |
| 실패 | R7: 시작한 공연의 선점은 입장해 있어도, 입장하지 않았어도 409 PERFORMANCE_STARTED다(공연 확인이 입장 확인보다 먼저, spec 6.4, #153) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/AdmissionHoldApiTest.java`) |
| 실패 | R7: 대기 표시 중 순서 확인이 409 PERFORMANCE_STARTED면 확인을 멈추고 대기 표시 대신 시작한 공연 안내와 '공연 목록' 링크를 보여 주며, 줄 서기가 409면 공연 상세의 409와 같이 보여 준다(spec 7.2, 7.13, #153) | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.queue.test.tsx`) |
| 경계 | R7: 공연 시작 직전에 확인을 통과한 선점도 사용자 행 잠금을 기다리는 사이 공연이 시작하면 잠근 뒤의 현재 시각으로 409 PERFORMANCE_STARTED이고 좌석을 잡지 않는다(#156, 결정 0632. 좌석 잠금을 기다리는 사이는 결제가 막는다, 결정 0636) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/queue/QueueConcurrencyTest.java`) |
| 경계 | R7: 공연이 시작했으면 나눠 선물(seatIds 있음)과 seatIds를 담은 예매 취소도 409 PERFORMANCE_STARTED이고 예매는 그대로이며 토스를 부르지 않는다(시작 1초 전 나눠 선물은 204, spec 6.13·6.15, #164) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`) |
| 정상 | R7: 공연이 시작한 뒤에도 입장 가능 시간(그날) 안이면 입장 처리가 200이다(시작 시각과 같은 시각, 시작 1시간 뒤, spec 2.7, #173) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckInApiTest.java`) |
| 정상 | R7: 시작한 공연의 입장한 예매를 취소·선물하면 409 PERFORMANCE_STARTED다(공연 시작이 입장한 예매보다 먼저, 결정 0703의 7번, #173) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckedInReservationApiTest.java`) |
- 입장 QR 코드와 입장 처리(#173): 위 #173 행을 미작성으로 더했다. 백엔드 행은 백엔드 Issue, 프론트 행은 프론트엔드 Issue, E2E 행은 E2E Issue가 쓴다([결정 0705](decisions/0705-check-in-test-matrix-and-docs.md)).

## R8. 같은 아이디·닉네임으로 동시에 가입하면 한 명만 성공

> 같은 아이디나 같은 닉네임으로 가입 요청이 동시에 들어오면 한 명만 성공한다. 나머지는 `409 USERNAME_TAKEN` 또는 `409 NICKNAME_TAKEN`.
> 닉네임은 한글을 표준 형태(NFC)로 바꾸고 대소문자를 무시해 같은지 판정한다. 아이디와 닉네임이 둘 다 겹치면 `USERNAME_TAKEN`이다.

중복은 DB 유니크 제약(아이디, `lower(nickname)`)과 `INSERT … ON CONFLICT DO NOTHING`으로 판정한다(결정 0271). 동시성 테스트는 10건을 동시에 보내기를 5회 반복하고,
경합 순서를 시간에 기대지 않고 만드는 테스트(다른 연결이 커밋하지 않은 같은 행을 넣은 채로 가입 요청을 보내 그 요청이 기다리는 것을 확인)를 함께 둔다.
화면은 서버가 판정한 `409 USERNAME_TAKEN`·`NICKNAME_TAKEN`을 그 칸 아래에 보여 준다(#87, spec 7.10). 동시성은 서버만 판정하므로 프론트 행은 오류를 보여 주는 곳만 본다.
E2E 행(#92)은 실제 서버가 준 409를 화면이 그 칸 아래에 보여 주고(칸의 설명으로 확인) 계정이 생기지 않는지(로그인 API 401) 본다. 동시 가입은 E2E에 없다.

| 구분 | 테스트 | 계층 | 상태 |
|---|---|---|---|
| 정상 | R8: 아이디와 닉네임이 모두 다르면 이미 있는 계정과 상관없이 가입된다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/api/SignupApiTest.java`) |
| 정상 | R8: 아이디와 닉네임이 모두 다른 가입 요청 10개가 동시에 오면 모두 201이다 | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/auth/SignupConcurrencyTest.java`) |
| 실패 | R8: 이미 있는 아이디로 가입하면 409 USERNAME_TAKEN이고 계정이 늘지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/api/SignupApiTest.java`) |
| 실패 | R8: 이미 있는 닉네임으로 가입하면 409 NICKNAME_TAKEN이고 계정이 늘지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/api/SignupApiTest.java`) |
| 실패 | R8: 아이디와 닉네임이 둘 다 겹치면 409 USERNAME_TAKEN 하나만 준다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/api/SignupApiTest.java`) |
| 실패 | R8: 이미 있는 아이디·닉네임과 같은 값을 문자열이 아닌 JSON 값(true, 1234)으로 보내면 409가 아니라 400 INVALID_INPUT이다(#137) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/api/SignupApiTest.java`) |
| 실패 | R8: 같은 아이디로 가입 요청 10개가 동시에 오면 201은 1건, 나머지는 409 USERNAME_TAKEN이고 500은 없다(5회 반복) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/auth/SignupConcurrencyTest.java`) |
| 실패 | R8: 아이디는 다르고 닉네임이 대소문자만 다르거나 같은 가입 요청 10개가 동시에 오면 201은 1건, 나머지는 409 NICKNAME_TAKEN이다(5회 반복) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/auth/SignupConcurrencyTest.java`) |
| 실패 | R8: 아이디와 닉네임이 모두 같은 가입 요청 10개가 동시에 와도 201은 1건이고, 나머지는 둘 다 겹치므로 409 USERNAME_TAKEN이다(5회 반복) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/auth/SignupConcurrencyTest.java`) |
| 실패 | R8: 같은 아이디의 행을 넣은 다른 트랜잭션이 커밋하지 않았으면 가입 요청은 기다리고, 그쪽이 커밋하면 500이 아니라 409 USERNAME_TAKEN이다 | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/auth/SignupConcurrencyTest.java`) |
| 실패 | R8: 대소문자만 다른 닉네임의 행을 넣은 다른 트랜잭션이 커밋하지 않았으면 가입 요청은 기다리고, 그쪽이 커밋하면 409 NICKNAME_TAKEN이다 | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/auth/SignupConcurrencyTest.java`) |
| 정상 | R8: 같은 아이디·닉네임의 행을 넣은 다른 트랜잭션이 되돌려지면 기다리던 가입 요청은 201로 가입된다 | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/auth/SignupConcurrencyTest.java`) |
| 경계 | R8: 닉네임은 대소문자를 무시하고 같은지 판정한다(Kim이 있으면 kim·KIM·kIm은 409 NICKNAME_TAKEN) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/api/SignupApiTest.java`) |
| 경계 | R8: 닉네임은 DB에서 대소문자를 무시하고 유일하다(Kim이 있으면 kim·KIM도 넣을 수 없다) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/domain/UserSchemaTest.java`) |
| 경계 | R8: NFC가 아닌 형태(첫가끝 자모로 나눈 한글)의 닉네임은 NFC로 바꿔 받는다. 같은 닉네임 판정과 저장은 이 값으로 한다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/auth/domain/NewAccountTest.java`) |
| 경계 | R8: NFC가 아닌 형태로 보낸 한글 닉네임은 NFC로 저장하고, NFC 닉네임과 같은 닉네임으로 판정한다(어느 쪽이 먼저여도 409 NICKNAME_TAKEN) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/api/SignupApiTest.java`) |
| 경계 | R8: 아이디는 다르고 한글 닉네임을 NFC·NFD 형태로 섞은 가입 요청 10개가 동시에 오면 201은 1건, 나머지는 409 NICKNAME_TAKEN이다(5회 반복) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/auth/SignupConcurrencyTest.java`) |
| 실패 | R8: 409 USERNAME_TAKEN이면 아이디 칸 아래에 문구를 보여 주고 커서를 아이디 칸으로 옮긴다. 다른 칸을 고치거나 칸을 떠나도 남고, 아이디를 고치면 사라진다 | 프론트 | 작성(`frontend/src/pages/signup/SignupPage.test.tsx`) |
| 실패 | R8: 409 NICKNAME_TAKEN이면 닉네임 칸 아래에 문구를 보여 주고 커서를 닉네임 칸으로 옮기며, 닉네임을 고치면 사라진다 | 프론트 | 작성(`frontend/src/pages/signup/SignupPage.test.tsx`) |
| 실패 | R8: 이미 있는 아이디로 가입하면 아이디 칸 아래에 문구가 보이고 가입되지 않으며(로그인 401, 먼저 있던 계정은 그대로), 아이디를 고쳐 다시 가입하면 가입된다(시나리오 7, 실제 서버) | E2E | 작성(`e2e/tests/signup.spec.ts`) |
| 경계 | R8: 이미 있는 닉네임이나 대소문자만 다른 닉네임으로 가입하면 닉네임 칸 아래에 문구가 보이고 가입되지 않는다(로그인 401, 시나리오 7, 실제 서버) | E2E | 작성(`e2e/tests/signup.spec.ts`) |
| 실패 | R8: 실제 HTTP 서버에 같은 아이디로 가입 10건이 동시에 오면 201은 1건, 나머지는 409 USERNAME_TAKEN이다(3라운드) | 부하(k6) | 작성(`load/check.js`) |
| 경계 | R8: 실제 HTTP 서버에 아이디는 다르고 닉네임이 대소문자·NFC/NFD만 다른 가입 10건이 동시에 오면 201은 1건, 나머지는 409 NICKNAME_TAKEN이다(3라운드) | 부하(k6) | 작성(`load/check.js`) |

## R9. 예매는 공연 시작 20분 전까지 취소할 수 있음

> 예매는 공연 시작 20분 전까지 예매 단위로 취소할 수 있고(예매 안의 좌석 일부만 취소하지는 않는다), 그 예매의 금액을 환불한다(토스 결제 취소, 나뉜 예매는 토스 일부 취소).
> 현재 시각이 `startsAt` 20분 전과 같거나 이후면 거절한다.
> 시작 전이면 `409 CANCEL_DEADLINE_PASSED`, 시작했으면 `409 PERFORMANCE_STARTED`. 환불이 승인되면 그 좌석은 곧바로 다른 사용자가 선점할 수 있고 보유 좌석 수(R2)에서 빠진다.
> 같은 예매에 취소 요청이 동시에 또는 여러 번 들어와도 환불은 한 번만 하고 모두 같은 결과를 받는다. 환불이 승인되지 않으면 예매와 좌석은 그대로다(`402 REFUND_FAILED`).
> 한 결제에서 나뉜 예매들을 각각 취소하면 예매마다 한 번씩 그 예매의 금액만 환불하므로, 한 결제의 환불 합계는 결제 금액을 넘지 않는다.

명세 Issue #102에서 행을 정했다(spec 2.2~2.4, 6.7.3, 6.13, 7.12, [결정 0363](decisions/0363-r9-test-matrix.md)). 백엔드 단위·통합·k6 행은 백엔드 Issue가, 프론트 행은 프론트엔드 Issue가, E2E 행은 E2E Issue가 쓴다.
경계는 R3·R7처럼 '1초 전'과 '같은 시각'을 함께 본다(19:00 공연이면 18:39:59, 18:40:00, 18:59:59, 19:00:00). 시작한 공연의 취소(`PERFORMANCE_STARTED`)는 R7 절에 둔다.
동시성 행은 토스 결제 취소(가짜 토스, #147 전에는 모의 환불)를 래치로 멈추고(spec 6.7.2), 기다림은 sleep이 아니라 PostgreSQL에서 잠금을 기다리는 연결로 확인한다(R2의 결제 동시성과 같다, [결정 0143](decisions/0143-payment-concurrency-test-latch.md)).

| 구분 | 테스트 | 계층 | 상태 |
|---|---|---|---|
| 정상 | R9: 시작 20분 1초 전에는 AVAILABLE(취소할 수 있음)로 판정한다(한참 전 포함) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/reservation/domain/CancellationTest.java`) |
| 경계 | R9: 시작 20분 전과 같은 시각부터 시작 1초 전까지는 ON_SITE, 시작 시각과 그 뒤는 CLOSED로 판정한다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/reservation/domain/CancellationTest.java`) |
| 정상 | R9: 시작 20분 1초 전에 취소하면 204이고, 예매는 내 예매에서 빠지며 좌석은 AVAILABLE, 결제는 REFUNDED이고 토스 결제 취소(전액)를 한 번 부른다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationCancelApiTest.java`) |
| 정상 | R9: 취소로 풀린 좌석은 곧바로 다른 사용자가 선점할 수 있다(201) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationCancelApiTest.java`) |
| 정상 | R9: 취소한 예매의 좌석은 작품별 공연 목록의 남은 좌석 수에 다시 든다(#126) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/WorkRemainingSeatsApiTest.java`) |
| 경계 | R9: 시작 20분 전과 같은 시각과 시작 1초 전의 취소는 409 CANCEL_DEADLINE_PASSED이고, 토스 결제 취소를 부르지 않으며 예매·좌석·결제는 그대로다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationCancelApiTest.java`) |
| 실패 | R9: 토스가 결제 취소를 거절하면 402 REFUND_FAILED이고 예매·좌석·결제는 그대로이며(내 예매에 남고 좌석은 SOLD), 다시 취소하면 새 토스 멱등 키로 보내 승인될 수 있다(결정 0582) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationCancelApiTest.java`) |
| 실패 | R9: 토스 결제 취소 뒤 우리 쪽이 예상하지 못한 오류로 끝나면 500이고 되돌려져 예매·좌석·결제는 그대로다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationCancelApiTest.java`) |
| 정상 | R9: 이미 취소한 예매를 다시 취소하면 토스 결제 취소를 부르지 않고 204다(그 뒤 마감이 지났거나 공연이 시작했어도) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationCancelApiTest.java`) |
| 실패 | R9: reservationId가 정수가 아니면 400 INVALID_INPUT, 없는 예매와 다른 사용자의 예매는 404 NOT_FOUND이고, 토스 결제 취소를 부르지 않으며 다른 사용자의 예매는 그대로다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationCancelApiTest.java`) |
| 실패 | R9: 오류 검사 순서는 404 → 이미 취소함(204) → 409 PERFORMANCE_STARTED → 409 CANCEL_DEADLINE_PASSED → 402 REFUND_FAILED다(다른 사용자의 예매는 시작한 공연이어도 404, 마감이 지났으면 토스가 거절할 차례여도 409) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationCancelApiTest.java`) |
| 실패 | R9: 같은 예매에 취소 요청 10개가 동시에 오면 모두 204이고 토스 결제 취소는 한 번만 부른다(5회 반복) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/reservation/ReservationCancelConcurrencyTest.java`) |
| 경계 | R9: 앞 취소의 토스 결제 취소가 거절되면 그 예매를 기다리던 나중 취소는 보통처럼 처리돼 204이고 토스 결제 취소는 두 번(새 토스 멱등 키) 부른다(앞 요청을 래치로 멈춤) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/reservation/ReservationCancelConcurrencyTest.java`) |
| 경계 | R9: 취소가 토스 결제 취소를 기다리는 동안 다른 사용자가 그 좌석을 선점하면 취소가 끝날 때까지 기다렸다가, 환불이 승인되면 201, 거절되면 409 SEAT_ALREADY_HELD다 | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/reservation/ReservationCancelConcurrencyTest.java`) |
| 경계 | R9: 시작 20분 1초 전에 판정을 통과한 취소는 토스 결제 취소가 마감 시각을 넘겨 끝나도 204로 마친다(래치로 멈추고 시각을 옮김) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/reservation/ReservationCancelConcurrencyTest.java`) |
| 경계 | R9: 취소가 앞 요청의 잠금을 기다리는 동안 마감 시각이 지나면, 잠근 뒤의 현재 시각으로 판정해 409 CANCEL_DEADLINE_PASSED이고 토스 결제 취소를 부르지 않는다(spec 2.4) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/reservation/ReservationCancelConcurrencyTest.java`) |
| 정상 | R9: 선물받은 예매를 받는 사람이 시작 20분 1초 전에 취소하면 204이고, 토스 결제 취소는 결제한 사용자(보낸 사람)의 결제로 전액 한 번 부르며 그 결제가 REFUNDED다(#110) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationCancelApiTest.java`) |
| 경계 | R9: 선물받은 예매의 취소도 마감이 같다(시작 20분 전과 같은 시각이면 409 CANCEL_DEADLINE_PASSED, #110) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationCancelApiTest.java`) |
| 실패 | R9: 선물한 예매를 보낸 사람이 취소하면 404 NOT_FOUND이고 토스 결제 취소를 부르지 않는다(#110) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationCancelApiTest.java`) |
| 정상 | R9: 선물받은 예매도 받는 사람이 취소할 수 있다(예매의 취소 전이는 선물과 상관없다, #112) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/reservation/domain/ReservationTest.java`) |
| 정상 | R9: 예매 상세의 cancellation은 응답을 만들 때의 서버 시각으로 판정한다(시작 20분 1초 전 AVAILABLE, 20분 전과 시작 1초 전 ON_SITE, 시작 시각 CLOSED, #104) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationDetailApiTest.java`) |
| 정상 | R9: 취소하면 예매는 CANCELED가 되고 취소 시각을 가지며(좌석 목록·금액·예매번호는 그대로), 이미 취소한 예매는 다시 취소할 수 없다(#104) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/reservation/domain/ReservationTest.java`) |
| 정상 | R9: 취소가 승인되면 판매한 좌석(SOLD)은 AVAILABLE이 되고 holdId는 비어 있다. SOLD가 아닌 좌석(AVAILABLE, HELD)은 판매를 취소할 수 없다(#104) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/performance/domain/SeatTest.java`) |
| 정상 | R9: 승인된 결제(SUCCEEDED)를 환불하면 REFUNDED가 되고 예매·금액은 그대로다. 거절된 결제와 이미 환불한 결제는 환불할 수 없다(환불은 한 번, #104) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/payment/domain/PaymentTest.java`) |
| 정상 | R9: cancellation이 AVAILABLE이면 '예매 취소'로 앱 안의 확인 창(공연 제목, 일시·장소, 좌석, 환불 금액)을 열고, 창의 '예매 취소'가 취소 요청(본문은 아래 #164 seatIds 행, #167에서 고침)을 보내며, 204면 내 예매로 기록을 바꿔(replace) 옮긴다 | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 정상 | R9: 확인 창의 '닫기'는 요청 없이 창만 닫고, 초점을 '예매 취소' 버튼으로 돌려준다 | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 정상 | R9: 취소 요청 중에는 확인 창의 두 버튼을 누를 수 없고 '예매를 취소하는 중입니다.'를 보여 주며 Esc로도 닫히지 않고, 두 번 눌러도(버튼이 막히기 전의 같은 순간 포함) 요청은 한 번만 간다 | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 실패 | R9: cancellation이 ON_SITE면 '예매 취소'는 남기되 누를 수 없고 현장 취소 안내를 보여 주며, '좌석 보기'·'선물하기'는 누를 수 있다 | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 실패 | R9: 취소 응답이 409 CANCEL_DEADLINE_PASSED면 확인 창을 닫고 ON_SITE와 같이 보여 준다(버튼을 누를 수 없고 현장 취소 안내) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 실패 | R9: 취소 응답이 402 REFUND_FAILED면 확인 창을 닫고 문구를 보여 주며, 다시 '예매 취소'로 취소할 수 있다(이전 문구는 지운다) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 실패 | R9: 취소 응답이 404면 확인 창을 닫고 문구와 '내 예매' 링크를, 그 밖의 오류(500, 400, code 없는 500·502, 응답 없음)면 문구를 보여 주고 다시 취소할 수 있다(다시 누르면 문구를 지운다) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 경계 | R9: 화면은 기기 시계로 마감을 판단하지 않는다. 기기 시계로 공연이 시작했어도 cancellation이 AVAILABLE이면 '예매 취소'로 확인 창을 연다 | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 경계 | R9: 취소 요청 중에 화면을 떠나는 것은 막지 않고, 떠난 뒤 204가 오면 화면을 옮기지 않는다(결정 0132) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 정상 | R9: 선물받은 예매의 확인 창에 '환불은 결제한 {보낸 사람 닉네임}님에게 됩니다.'를 더하고, 204면 내 예매에 '예매를 취소했습니다. 결제한 {보낸 사람 닉네임}님에게 …원이 환불됩니다.'를 보여 준다(#110) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`, `frontend/src/pages/reservations/MyReservationsPage.test.tsx`) |
| 정상 | R9: 예매한 뒤 내 예매 → 예매 상세 → '예매 취소' → 확인 창의 '예매 취소'를 누르면 내 예매로 돌아와 취소 안내가 보이고 그 예매가 없으며, 그 공연의 좌석 선택 화면에서 그 좌석을 다시 고를 수 있고 다른 사용자의 선점이 201이다(R1, 실제 서버, 시나리오 10) | E2E | 작성(`e2e/tests/reservation-cancel.spec.ts`) |
| - | 마감·시작 경계와 환불 거절은 시간을 조작하거나 가짜 토스의 결제 취소를 지정해야 하므로 E2E에서 다루지 않고 백엔드·프론트에서 검증한다(`e2e/CLAUDE.md`) | E2E | 해당 없음 |
| 실패 | R9: 실제 HTTP 서버에 같은 예매의 취소 10건이 동시에 오면 모두 204이고 5xx·연결 실패가 없으며, 예매는 내 예매에서 빠지고 좌석은 AVAILABLE이다(라운드) | 부하(k6) | 작성(`load/check.js`) |
| 정상 | R9: 토스 결제의 예매를 취소하면 그 결제의 paymentKey로 토스 결제 취소(전액, cancelAmount 없음)를 한 번 부르고 204이며 결제는 REFUNDED다(spec 6.7.3, #145) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationCancelApiTest.java`) |
| 실패 | R9: 토스가 결제 취소를 거절하면 402 REFUND_FAILED이고 예매·좌석·결제는 그대로다(spec 6.13, #145) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationCancelApiTest.java`) |
| 실패 | R9: 토스 결제 취소의 결과를 모르면 502 PAYMENT_GATEWAY_ERROR이고 예매·좌석·결제는 그대로이며, 다시 취소하면 같은 토스 멱등 키로 불러 204가 된다(spec 6.13, #145) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationCancelApiTest.java`) |
| 경계 | R9: 토스가 '이미 취소된 결제'라고 하면 환불 승인으로 보고 204다(spec 6.7.3, 결정 0571) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationCancelApiTest.java`, `backend/src/test/java/com/curtaincall/payment/infra/TossPaymentsClientTest.java`) |
| 정상 | R9: 예전 결제(orderId·paymentKey 없음)의 예매를 취소하면 토스를 부르지 않고 204이며 결제는 REFUNDED다(spec 6.7.3, 결정 0570) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationCancelApiTest.java`) |
| 실패 | R9: 같은 예매에 취소가 동시에 와도 토스 결제 취소는 한 번이고 모두 204다(가짜 토스 래치, spec 2.4, #145) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/reservation/ReservationCancelConcurrencyTest.java`) |
| 실패 | R9: 예매 취소 응답이 502 PAYMENT_GATEWAY_ERROR면 그 문구를 보여 주고 예매 상세에 머물러 다시 취소할 수 있다(spec 6.13, 7.6, #145) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 정상 | R9: 예매의 환불은 예매 금액이 결제 금액과 같으면(나뉜 적 없음) 전액 취소(cancelAmount 없음), 다르면 그 예매의 금액만이다. 토스 멱등 키는 원래 예매면 cancel-{결제 id}(거절 n번 뒤 -{n+1}, 결제의 거절 횟수), 나눠 선물로 생긴 예매면 cancel-{결제 id}-r{예매 id}(거절 n번 뒤 -{n+1}, 그 예매의 거절 횟수)다(spec 6.7.3, 결정 0662) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/reservation/domain/ReservationTest.java`) |
| 정상 | R9: 4석(120,000원) 중 2석을 나눠 선물한 뒤 원래 예매(남은 2석)를 취소하면 204이고, 토스 결제 취소를 cancelAmount 60,000으로 한 번 부르며 결제는 SUCCEEDED 그대로, 받는 사람의 예매와 그 좌석(SOLD)은 그대로다(#164) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`) |
| 정상 | R9: 나눠 선물로 받은 예매를 받는 사람이 취소하면 결제한 사람의 결제(paymentKey)로 cancelAmount 60,000 일부 취소를 키 cancel-{결제 id}-r{예매 id}로 부르고, 같은 결제의 남은 예매까지 취소하면 결제가 REFUNDED다. 두 취소의 cancelAmount 합은 결제 금액(120,000원)이다(#164) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`) |
| 정상 | R9: 나뉜 적 없는 예매(통째로 선물받은 예매 포함)는 지금처럼 cancelAmount 없이 전액 취소하고 키는 cancel-{결제 id}다(#164) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`) |
| 경계 | R9: 나눠 선물로 생긴 예매의 토스 취소가 거절되면 402 REFUND_FAILED이고 그 예매의 거절 횟수만 올라 다음 취소는 cancel-{결제 id}-r{예매 id}-2로 승인될 수 있으며, 원래 예매의 다음 키(cancel-{결제 id})는 그대로다(결정 0662) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`) |
| 경계 | R9: 나뉜 예매의 일부 취소 결과를 모르면(가짜 토스: 토스에서는 처리됨) 502이고 예매는 그대로이며, 다시 취소하면 같은 토스 멱등 키로 불러 토스가 처음 결과를 주어 204가 되고 가짜 토스가 새로 처리한 일부 취소는 한 번이다(결정 0662의 근거 3번) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`) |
| 경계 | R9: 토스가 ALREADY_CANCELED_PAYMENT·ALREADY_REFUND_PAYMENT로 답하면 환불 승인(204), NOT_CANCELABLE_PAYMENT면 결제를 조회해 남은 금액이 0일 때(상태 CANCELED 또는 balanceAmount 0, PARTIAL_CANCELED여도)만 204이고 남은 금액이 있으면 402 REFUND_FAILED, 조회 결과를 모르면 502다(spec 6.7.3) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`, `backend/src/test/java/com/curtaincall/payment/infra/TossPaymentsClientTest.java`) |
| 실패 | R9: 남은 금액보다 큰 일부 취소를 토스가 거절하면(가짜 토스 NOT_CANCELABLE_AMOUNT) 402 REFUND_FAILED이고 예매·좌석은 그대로다(환불 합계는 결제 금액을 넘지 않는다) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`) |
| 실패 | R9: 취소 요청의 seatIds가 이 예매의 좌석과 다르면(다른 창에서 먼저 나눠 선물함) 409 RESERVATION_CHANGED이고 토스를 부르지 않으며 예매·좌석은 그대로다. 같으면 보통처럼 204, seatIds가 없으면 지금처럼 남은 좌석의 예매를 취소한다(spec 6.13, #164) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`) |
| 경계 | R9: 이미 취소한 예매는 seatIds가 없거나 그 예매의 좌석과 같으면 204이고, 다르면 409 RESERVATION_CHANGED(시작한 공연이면 409 PERFORMANCE_STARTED)다(spec 6.13, 결정 0664의 6번) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`) |
| 실패 | R9: 취소 요청의 본문이 올바른 JSON이 아니거나, seatIds가 배열이 아니거나 비었거나 5개 이상이거나 양의 정수가 아닌 값·같은 값이 있으면 400 INVALID_INPUT이고, seatIds가 null이면 없는 것과 같다(spec 6.13) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`) |
| 실패 | R9: 취소의 오류 검사 순서는 404 → 이미 취소함(204) → 409 PERFORMANCE_STARTED → 409 RESERVATION_CHANGED → 409 CANCEL_DEADLINE_PASSED → 402 REFUND_FAILED다(마감이 지났어도 좌석이 다르면 RESERVATION_CHANGED, spec 6.13) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`, `backend/src/test/java/com/curtaincall/reservation/api/ReservationCancelApiTest.java`) |
| 실패 | R9: 같은 결제에서 나뉜 두 예매(보낸 사람의 남은 예매, 받은 사람의 예매)의 취소가 동시에 오면 결제 행에서 한 줄로 서서 토스 일부 취소가 겹치지 않고(앞 취소를 래치로 멈추면 나중 취소는 잠금을 기다림), 둘 다 204이며 결제는 REFUNDED다(20회 반복, spec 2.4) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/reservation/ReservationSplitGiftConcurrencyTest.java`) |
| 경계 | R9: 앞 예매의 일부 취소가 거절되면 같은 결제의 다른 예매 취소는 보통처럼 처리되고, 마지막 예매의 취소가 승인될 때만 결제가 REFUNDED다(결제 행을 잠근 뒤 남은 예매로 판정, spec 2.3·2.4) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/reservation/ReservationSplitGiftConcurrencyTest.java`) |
| 정상 | R9: 확인 창의 '예매 취소'는 seatIds(확인 창이 보여 준 좌석)를 담은 취소 요청을 보낸다(본문 없는 요청을 보던 위 행을 #167에서 이것으로 고쳤다, spec 7.12) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`, `frontend/src/api/reservations.test.ts`) |
| 실패 | R9: 취소 응답이 409 RESERVATION_CHANGED면 확인 창을 닫고 상세를 다시 불러와 지금 좌석·금액을 보여 주며, 버튼 아래에 '예매 내용이 바뀌었습니다. 좌석을 다시 확인해 주세요.'를 보여 주고 초점은 그 문구다. 다시 불러오는 동안은 카드·버튼 대신 '불러오는 중입니다.'이고 문구는 그 위, 다시 불러오기가 실패하면(500, 404) 불러오기 실패처럼 보이고 문구는 그 위다. ON_SITE로 바뀌었으면 현장 취소 안내 아래에 더하고, 다시 취소하면 지금 좌석을 보낸다(spec 7.12, 결정 0680) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 실패 | R9: 실제 HTTP 서버에 같은 결제에서 나뉜 두 예매(보낸 사람의 남은 예매, 받은 사람의 예매)의 취소를 각각 5건씩 동시에 보내면 모두 204이고 5xx·연결 실패가 없으며, 두 예매 모두 내 예매에서 빠지고 네 좌석이 AVAILABLE이다(라운드) | 부하(k6) | 작성(`load/check.js`) |
| 실패 | R9: 입장한 예매를 취소하면 409 RESERVATION_CHECKED_IN이고 토스를 부르지 않으며 예매·좌석·결제는 그대로다(취소 마감 전, spec 6.13, #173) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckedInReservationApiTest.java`) |
| 실패 | R9: 취소의 오류 순서: 이미 취소한 예매는 204, 공연 시작은 입장한 예매보다 먼저, 입장한 예매는 좌석 목록이 다름(RESERVATION_CHANGED)·취소 마감보다 먼저다(spec 6.13의 5-1번, #173) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckedInReservationApiTest.java`) |
| 실패 | R9: 같은 예매에 취소와 입장 처리가 동시에 오면 하나만 된다. 취소가 토스 결제 취소를 기다리는 동안 온 입장 처리는 기다렸다가 409 TICKET_CANCELED이고, 환불이 거절되면 입장 처리가 200이다. 입장 처리가 먼저면 취소는 409 RESERVATION_CHECKED_IN이고 토스를 부르지 않는다(가짜 토스를 늦춤, 결정 0703의 4번, #173) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckInConcurrencyTest.java`) |
| 실패 | R9: 예매 상세의 취소가 409 RESERVATION_CHECKED_IN이면 상세를 다시 불러와 입장한 예매로 보인다(입장 완료, 두 버튼을 누를 수 없음, spec 7.12, #173) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |

- 좌석 골라 선물하기(#164): 위 나뉜 예매·일부 취소·좌석 목록(seatIds) 행을 미작성으로 더했다(spec 2.3, 2.4, 6.7.3, 6.13, 7.12, [결정 0665](decisions/0665-gift-seats-test-matrix-and-docs.md)).
  백엔드 단위·통합·k6 행은 백엔드 Issue가, 프론트 행은 프론트엔드 Issue가 쓴다. 본문 없는 취소 요청을 보는 프론트 행은 프론트엔드 Issue가 seatIds 행으로 고친다(화면이 보내는 요청이 바뀐다).
  되돌림 확인 계획: 나뉜 예매에도 cancelAmount 없이 전액 취소하면 일부 취소 행이, 예매마다의 키 대신 결제 하나의 키를 쓰면 두 번째 예매의 취소가 저장된 응답을 받아 가짜 토스의 새 처리 횟수 행이,
  취소의 결제 행 잠금을 빼면 같은 결제의 동시 취소 행(토스 호출이 겹침)이, seatIds 비교를 빼면 RESERVATION_CHANGED 행이 실패해야 한다.
  #166에서 확인했다(단위·통합 721개를 돌림, 되돌린 뒤 원래대로 복구): 전액 취소로 바꾸면 7개(단위 1, 통합 4, 동시성 2: cancelAmount가 null, 토스의 남은 금액이 0이 되어 남은 금액보다 큰 일부 취소가 204),
  결제 하나의 키로 바꾸면 8개(두 번째 예매의 취소가 첫 취소의 저장된 결과를 받아 토스의 새 처리가 1번, 결과 모름 뒤 다른 키로 두 번 빠짐), 결제 행 잠금을 일반 조회로 바꾸면 동시성 4개
  (결제가 REFUNDED가 되지 않음, 잠금 대기가 없음, 기존 `ReservationCancelConcurrencyTest`의 거절 뒤 나중 취소가 낡은 거절 횟수로 같은 키를 보내 402), seatIds 비교를 빼면 3개(동시성 1, 통합 2)가 실패했다.
  k6의 같은 결제 동시 취소 라운드는 결제 행 잠금을 빼도 통과한다(HTTP로 보이지 않는 결함, [결정 0672](decisions/0672-k6-split-gift-rounds.md)).
- 토스 결제(#147): '모의 환불'을 가짜 토스의 결제 취소로 바꿨다. k6의 같은 예매 동시 취소 라운드는 임시 환경의 가짜 토스로 그대로 돈다.
  되돌림 확인: 토스 결제 취소를 부르지 않게 하면 `ReservationCancelApiTest`·`ReservationCancelConcurrencyTest`의 16건, 거절 뒤에도 같은 토스 멱등 키를 쓰면 3건이 실패했다.

- 되돌림 확인 계획: 예매 행 잠금을 빼면 같은 예매의 동시 취소 테스트에서 모의 환불(지금은 토스 결제 취소)이 두 번 이상 불려야 하고, '이미 취소함 → 204'를 빼면 다시 취소 테스트가 실패해야 한다.
  마감 비교를 '이후'(같은 시각 제외)로 바꾸면 경계 테스트가, 좌석을 잠근 뒤가 아니라 앞에서 현재 시각을 읽으면 '잠금을 기다리는 동안 마감' 테스트가 실패해야 한다.
  #104에서 넷 모두 확인했다(예매 행 잠금을 빼면 동시 취소가 204 대신 500으로 끝났다). 결과와 그 밖의 되돌림은 [결정 0373](decisions/0373-r9-cancel-impl.md)에 있다.
- R9를 판정하거나 R9의 오류 코드를 내는 `Cancellation`과 `ReservationCancelService`를 뮤테이션 측정 대상에 더했다([결정 0374](decisions/0374-pit-targets-r9.md)).
- 입장 QR 코드와 입장 처리(#173): 위 #173 행을 미작성으로 더했다. 백엔드 행은 백엔드 Issue, 프론트 행은 프론트엔드 Issue, E2E 행은 E2E Issue가 쓴다([결정 0705](decisions/0705-check-in-test-matrix-and-docs.md)).

## R10. 예매는 공연 시작 전까지 닉네임으로 선물할 수 있음

> 예매는 공연 시작 전까지 다른 사용자에게 닉네임으로 선물할 수 있다. 선물할 좌석은 1석부터 그 예매의 모든 좌석까지 고른다.
> 일부를 고르면 예매를 나눠, 고른 좌석은 받는 사람의 새 예매가 되고 나머지는 내 예매로 남는다. 모두 고르면 예매가 그대로 받는 사람의 것이 된다.
> 선물은 되돌릴 수 없다. 선물받은 예매는 다시 선물할 수 없지만, 내 예매에 남은 좌석은 다시 골라 선물할 수 있다. 결제 수단 때문에 일부 취소가 안 되는 결제의 예매는 통째로만 선물한다.
> 받는 사람의 보유 좌석 수(R2)가 4를 넘게 되면 `409 HOLD_LIMIT_EXCEEDED`. 선물받은 예매를 취소하면(R9) 그 예매의 금액을 결제한 사람에게 환불한다.
> 같은 예매에 선물·취소 요청이 동시에 들어와도 하나만 처리되고, 받는 사람의 선점과 선물이 동시에 들어와도 받는 사람은 4석을 넘지 않는다.

명세 Issue #110에서 행을 정했다(spec 2.1~2.4, 6.15, 7.4, 7.12, [결정 0403](decisions/0403-r10-test-matrix.md)). 백엔드 단위·통합·k6 행은 백엔드 Issue가, 프론트 행은 프론트엔드 Issue가, E2E 행은 E2E Issue가 쓴다.
경계는 받는 사람의 4석(받는 사람의 보유 좌석 수 + 예매 좌석 수가 4면 허용, 5면 거절)과 취소 마감(시작 20분 전과 같은 시각에도 선물할 수 있음)이다. 시작한 공연의 선물(`PERFORMANCE_STARTED`)은 R7 절,
선물받은 예매의 취소·환불은 R9 절, 선물이 보유 좌석 수에 주는 영향은 R2 절에 둔다. 동시성 행은 기다림을 sleep이 아니라 PostgreSQL에서 잠금을 기다리는 연결로 확인한다([결정 0143](decisions/0143-payment-concurrency-test-latch.md)).
#102가 쓴 '선물하기'(준비 중 안내) 행과 R7의 CLOSED 문구 행은 프론트엔드 Issue가 이 절과 R7 절의 새 행으로 바꾼다.

| 구분 | 테스트 | 계층 | 상태 |
|---|---|---|---|
| 정상 | R10: 예매를 선물하면 주인이 받는 사람으로 바뀌고 보낸 사람·선물한 시각이 남으며(예매번호·금액·좌석·reservedAt은 그대로), 선물받은 예매(보낸 사람에게 돌려주기 포함)와 취소한 예매는 선물할 수 없고 나에게는 선물할 수 없다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/reservation/domain/ReservationTest.java`) |
| 경계 | R10: 받는 사람의 보유 좌석 수 + 예매 좌석 수가 4면 허용하고 5면 거절한다(받는 사람 2석 + 2석 허용, 3석 + 2석 거절) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/hold/domain/HoldLimitTest.java`) |
| 실패 | R10: 받는 사람 닉네임도 가입 닉네임 규칙(NFC로 바꾼 뒤 완성형 한글·영문 대소문자·숫자 2~10자)으로 받고, 1자·11자·공백·자음만·특수문자는 받지 않는다(#112, 규칙 한 곳 `Nickname`) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/auth/domain/NicknameTest.java`) |
| 정상 | R10: 시작 1시간 전에 다른 사용자의 닉네임으로 선물하면 204이고, 받는 사람의 내 예매에 giftedBy(보낸 사람 닉네임)와 함께 나오고 보낸 사람의 내 예매에서 빠지며, 좌석은 SOLD·결제는 SUCCEEDED·선점은 PAID 그대로다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationGiftApiTest.java`) |
| 정상 | R10: 선물한 뒤 받는 사람의 예매 상세는 200이고 giftedBy가 보낸 사람의 닉네임이며, 보낸 사람의 예매 상세는 404 NOT_FOUND다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationGiftApiTest.java`) |
| 경계 | R10: 받는 사람은 같은 닉네임 판정(NFC, 대소문자 무시)으로 찾는다(닉네임 'Bob'인 사용자에게 'bob'으로, '캐롤'에게 나눈 형태로 선물할 수 있다) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationGiftApiTest.java`) |
| 경계 | R10: 취소 마감과 같은 시각(시작 20분 전)과 시작 1초 전에도 선물할 수 있다(204) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationGiftApiTest.java`) |
| 경계 | R10: 받는 사람의 보유 좌석 수가 2석(유효한 선점 포함)이면 2석 예매를 선물할 수 있고, 3석이면 409 HOLD_LIMIT_EXCEEDED이며 예매는 그대로다. 받는 사람의 만료된 선점과 다른 공연의 좌석은 세지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationGiftApiTest.java`) |
| 실패 | R10: 선물받은 예매를 받는 사람이 다시 선물하면(보낸 사람에게 돌려주기 포함) 409 REGIFT_NOT_ALLOWED이고 예매는 그대로다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationGiftApiTest.java`) |
| 실패 | R10: 없는 닉네임이면 404 RECIPIENT_NOT_FOUND, 내 닉네임(대소문자만 다른 것 포함)이면 400 GIFT_TO_SELF이고 예매는 그대로다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationGiftApiTest.java`) |
| 실패 | R10: reservationId가 정수가 아니거나, recipientNickname이 없거나(null 포함) 문자열이 아니거나(숫자·불리언·배열) 닉네임 규칙에 맞지 않으면(1자, 11자, 빈 값, 공백, 특수문자, 자음만), 본문이 올바른 JSON·JSON 형식이 아니면 400 INVALID_INPUT이다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationGiftApiTest.java`) |
| 실패 | R10: 없는 예매, 다른 사용자의 예매, 취소한 예매, 다른 사람에게 이미 선물한 예매(다른 받는 사람으로 다시 보냄)는 404 NOT_FOUND이고 아무것도 바뀌지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationGiftApiTest.java`) |
| 정상 | R10: 같은 받는 사람에게 이미 선물한 예매를 보낸 사람이 다시 선물하면 다시 옮기지 않고 204다(그 뒤 받는 사람이 취소했거나 공연이 시작했어도) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationGiftApiTest.java`) |
| 실패 | R10: 좌석 목록(seatIds)이 없는 선물(통째 선물)의 오류 검사 순서는 400 → 이미 선물함(204) → 404 → 409 PERFORMANCE_STARTED → 409 REGIFT_NOT_ALLOWED → 404 RECIPIENT_NOT_FOUND → 400 GIFT_TO_SELF → 409 HOLD_LIMIT_EXCEEDED다(취소한 예매는 받는 사람이 없어도 404, 받는 사람이 4석을 넘어도 시작한 공연이면 409 PERFORMANCE_STARTED). 좌석 목록이 없으면 RESERVATION_CHANGED·SPLIT_GIFT_NOT_ALLOWED가 나올 수 없어 그대로이고, 좌석 목록이 있는 순서는 아래 #164 행이다(#166) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationGiftApiTest.java`) |
| 실패 | R10: 같은 예매에 선물과 보낸 사람의 취소가 동시에 오면 하나만 처리된다(선물이 먼저면 취소는 404이고 토스 결제 취소를 부르지 않으며, 취소가 먼저면 선물은 404. 20회 반복) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/reservation/ReservationGiftConcurrencyTest.java`) |
| 경계 | R10: 취소가 토스 결제 취소를 기다리는 동안 같은 예매의 선물은 기다렸다가, 환불이 승인되면 404, 거절되면 204로 옮겨진다(토스 결제 취소를 래치로 멈춤) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/reservation/ReservationGiftConcurrencyTest.java`) |
| 실패 | R10: 같은 예매를 서로 다른 받는 사람 다섯에게 동시에 선물하면 하나만 204이고 나머지는 404이며, 같은 받는 사람에게 다섯 번 보내면 모두 204이고 예매는 한 번만 옮겨진다(5회 반복) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/reservation/ReservationGiftConcurrencyTest.java`) |
| 실패 | R10: 받는 사람의 3석 선점과 그 사람에게 오는 2석 예매 선물이 동시에 오면 하나만 성공하고 나머지는 409 HOLD_LIMIT_EXCEEDED이며 받는 사람은 4석을 넘지 않는다(20회 반복) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/reservation/ReservationGiftConcurrencyTest.java`) |
| 실패 | R10: 서로 다른 두 사람이 한 사람에게 2석·3석 예매를 동시에 선물하면 하나만 204이고 나머지는 409 HOLD_LIMIT_EXCEEDED다(20회 반복) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/reservation/ReservationGiftConcurrencyTest.java`) |
| 경계 | R10: 받는 사람의 2석 선점 결제가 만료 시각을 넘겨 끝나는 동안 3석 예매를 그 사람에게 선물하면 결제를 기다렸다가 409 HOLD_LIMIT_EXCEEDED이고, 결제가 끝난 뒤 받는 사람은 예매 2석이다(토스 승인를 래치로 멈춤) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/reservation/ReservationGiftConcurrencyTest.java`) |
| 경계 | R10: 나에게 보내는 선물은 내 사용자 행을 잠그지 않는다(내 결제가 토스 승인에서 멈춘 동안에도 기다리지 않고 400 GIFT_TO_SELF, 토스 승인을 래치로 멈춤, #112. 뮤테이션 측정에서 살아남은 변이로 찾음) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/reservation/ReservationGiftConcurrencyTest.java`) |
| 정상 | R10: giftedBy가 null이고 cancellation이 AVAILABLE·ON_SITE면 '선물하기'로 선물 창 1단계(제목 '예매 선물하기', '받는 분 닉네임' 칸과 회색 안내, '다음'·'닫기')를 열고 초점은 닉네임 칸이다(#167부터 1석 예매로 본다. 2석 이상은 아래 #164 좌석 행) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 실패 | R10: 1단계에서 빈칸이면 '받는 분 닉네임을 입력해 주세요.'를, 규칙에 맞지 않으면(1자, 11자, 공백, 특수문자, 자음만) 안내 글자를 빨간색으로 바꾸고 요청 없이 머물며, 고치는 동안 다시 검사해 맞으면 문구가 사라진다 | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 정상 | R10: 규칙에 맞는 닉네임으로 '다음'을 누르면 요청 없이 2단계('{닉네임}님에게 선물할까요?', 공연 제목, 일시·장소, 보내는 좌석, 안내 두 줄(#167에서 아래 #164 행대로 고침), 초점은 '이전')로 가고, '이전'은 입력을 둔 채 1단계로 돌아간다 | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 정상 | R10: 2단계의 '선물하기'가 recipientNickname(NFC로 바꾼 값)과 seatIds(#167에서 더함) 본문으로 선물 요청을 보내고, 모든 좌석을 보낸 204면 내 예매로 기록을 바꿔(replace) 옮겨 '{닉네임}님에게 예매를 선물했습니다.'를 보여 준다 | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`, `frontend/src/pages/reservations/MyReservationsPage.test.tsx`) |
| 정상 | R10: 선물 요청 중에는 창의 두 버튼을 누를 수 없고 '예매를 선물하는 중입니다.'를 보여 주며 Esc로도 닫히지 않고, 두 번 눌러도(버튼이 막히기 전의 같은 순간 포함) 요청은 한 번만 간다 | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 실패 | R10: 선물 응답이 RECIPIENT_NOT_FOUND·GIFT_TO_SELF·HOLD_LIMIT_EXCEEDED면 입력을 둔 1단계로 돌아가 칸 아래에 문구(HOLD_LIMIT_EXCEEDED는 '받는 분이 … 넘어 선물할 수 없습니다.')를 보여 주고, 칸을 고치면 문구가 사라진다 | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 실패 | R10: 선물 응답이 REGIFT_NOT_ALLOWED면 창을 닫고 '선물하기'를 막고 다시 선물 안내를, 404면 창을 닫고 문구와 '내 예매' 링크를 보여 준다 | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 실패 | R10: 선물 응답이 그 밖의 오류(500, 400, code 없는 500·502, 응답 없음)면 창 2단계에 머물러 창 안에 문구를 보여 주고 '선물하기'를 다시 누를 수 있다(다시 누르면 문구를 지운다) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 실패 | R10: giftedBy가 있으면 티켓 카드에 '{보낸 사람 닉네임}님이 보낸 선물'을 보여 주고 '선물하기'는 남기되 누를 수 없으며 다시 선물 안내를 보여 준다(ON_SITE면 현장 취소 안내와 두 줄, '예매 취소'는 cancellation대로) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 경계 | R10: 선물 요청 중에 화면을 떠나는 것은 막지 않고, 떠난 뒤 204가 오면 화면을 옮기지 않는다(결정 0132) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 경계 | R10: 화면은 기기 시계로 선물할 수 있는지 판단하지 않는다(기기 시계로 공연이 시작했어도 cancellation이 AVAILABLE이고 giftedBy가 null이면 선물 창을 연다, #113) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 정상 | R10: 1단계 칸에서 Enter는 '다음'과 같고, '다음'을 누르기 전(칸을 떠날 때)에는 검사하지 않으며, 2단계의 그 밖의 오류 문구는 '이전'으로 1단계에 가면 지우고, 그 오류 뒤 초점은 '이전'이다(#113, 결정 0420) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 실패 | R10: 버튼 아래 안내는 줄마다 쌓는다. ON_SITE에서 선물 응답이 404면 현장 취소 안내와 문구 두 줄과 '내 예매' 링크, 선물받은 예매의 취소 응답이 402면 다시 선물 안내와 문구 두 줄이고, '선물하기'를 다시 누르면 이전 응답의 문구와 링크를 지운다(#113, 결정 0420) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 정상 | R10: 409 HOLD_LIMIT_EXCEEDED로 1단계에 돌아온 뒤 다른 받는 분으로 다시 '다음'·'선물하기'를 누르면 선물할 수 있다(#113) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 정상 | R10: 보낸 사람이 화면으로 예매 → 예매 상세 → '선물하기' → 받는 분 닉네임 → '다음' → '선물하기'를 누르면 내 예매에 선물 안내가 보이고 그 예매가 없으며, 받는 사람으로 로그인하면 내 예매 카드와 예매 상세에 '{보낸 사람}님이 보낸 선물'이 보이고 '선물하기'를 누를 수 없고, 받는 사람이 취소하면 결제한 보낸 사람에게 환불된다는 안내가 보인다(실제 서버, 시나리오 11, #116) | E2E | 작성(`e2e/tests/reservation-gift.spec.ts`) |
| - | 시작·4석 경계와 동시 요청은 시간을 조작하거나 요청을 동시에 보내야 하므로 E2E에서 다루지 않고 백엔드·k6에서 검증한다(`e2e/CLAUDE.md`) | E2E | 해당 없음 |
| 실패 | R10: 실제 HTTP 서버에 같은 예매의 선물(서로 다른 받는 사람 5건)과 보낸 사람의 취소 5건이 동시에 오면 선물 하나만 204이고 나머지가 모두 404이거나, 선물이 모두 404이고 취소가 모두 204이며, 5xx·연결 실패가 없고 끝난 뒤 예매는 한 사람의 내 예매에만 있거나 아무에게도 없다(라운드) | 부하(k6) | 작성(`load/check.js`) |
| 실패 | R10: 실제 HTTP 서버에 서로 다른 5명이 한 사람에게 2석 예매를 동시에 선물하면 204는 2건이고 나머지 3건은 409 HOLD_LIMIT_EXCEEDED, 5xx가 없으며 받는 사람의 내 예매는 받은 2건(4석)뿐이다(라운드. 받는 사람이 0석에서 시작하므로 '2건 이하'가 아니라 '2건', 결정 0411) | 부하(k6) | 작성(`load/check.js`) |
| 정상 | R10: 선물받은 토스 결제 예매를 받는 사람이 취소하면 결제한 사람의 결제(paymentKey)로 토스 결제 취소를 부르고, 그 결제가 REFUNDED가 된다(spec 6.7.3, #145) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationCancelApiTest.java`) |
| 정상 | R10: 선물은 토스를 부르지 않고 결제와 저장한 승인 응답을 바꾸지 않는다(spec 2.3, #145) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationGiftApiTest.java`) |
| 정상 | R10: 예매를 나누면 고른 좌석과 그 금액(1석 가격 × 고른 좌석 수)으로 받는 사람의 새 예매가 생기고(보낸 사람·선물한 시각, reservedAt·결제는 원래 예매의 것, 원래 예매를 가리킴), 원래 예매는 남은 좌석과 줄어든 금액으로 남는다(예매번호·reservedAt·주인 그대로). 빈 좌석, 모든 좌석, 이 예매에 없는 좌석으로는 나누지 않는다(spec 2.3, 결정 0661) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/reservation/domain/ReservationTest.java`) |
| 정상 | R10: 4석(120,000원) 예매에서 A3·A4를 시작 1시간 전에 나눠 선물하면 204이고, 받는 사람의 내 예매에 A3·A4(60,000원)가 새 예매번호(앞 8자리는 결제한 날짜)·giftedBy와 함께 나오며, 보낸 사람의 예매는 같은 예매번호로 A1·A2(60,000원)만 남는다. 좌석은 SOLD·선점은 PAID·결제는 SUCCEEDED(저장한 승인 응답 그대로)이고 토스를 부르지 않는다(#164) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`) |
| 정상 | R10: seatIds에 예매의 모든 좌석을 담거나 seatIds가 없으면 지금처럼 예매를 그대로 넘긴다(예매번호 그대로, 새 예매 없음, #164) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`) |
| 정상 | R10: 나눠 선물하고 남은 좌석은 다시 골라 선물할 수 있고(A3를 바다에게 보낸 뒤 A4도 바다에게 보내면 바다의 예매는 따로 둘), 나눠 선물로 받은 예매를 다시 선물하면 409 REGIFT_NOT_ALLOWED다(#164) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`) |
| 경계 | R10: 받는 사람의 4석은 고른 좌석 수로 센다(받는 사람의 보유 좌석이 2석이면 4석 예매에서 2석 나눠 선물은 204, 3석은 409 HOLD_LIMIT_EXCEEDED이고 예매는 그대로). 취소 마감과 같은 시각에도 나눠 선물할 수 있다(#164) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`) |
| 실패 | R10: 선물 요청의 seatIds가 배열이 아니거나 비었거나 5개 이상이거나 양의 정수가 아닌 값·같은 값이 있으면 400 INVALID_INPUT이고, seatIds가 null이면 없는 것과 같다(spec 6.15) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`) |
| 실패 | R10: seatIds에 이 예매에 없는 좌석(다른 창에서 먼저 선물해 나간 좌석, 다른 예매의 좌석)이 있으면 409 RESERVATION_CHANGED이고 아무것도 바뀌지 않는다(spec 6.15) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`) |
| 실패 | R10: 일부 취소가 안 되는 결제(승인 때 isPartialCancelable false)의 예매를 나눠 선물하면 409 SPLIT_GIFT_NOT_ALLOWED이고, 모든 좌석을 고르면 통째 선물로 204다. 값이 없는 결제(예전 결제, 저장 전의 토스 결제)는 나눌 수 있다(spec 6.15, 결정 0662) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`) |
| 정상 | R10: 같은 나눠 선물을 다시 보내면(같은 받는 사람, 같은 좌석 묶음) 다시 나누지 않고 204다(그 뒤 받는 사람이 취소했거나 원래 예매를 취소했어도). 좌석이 일부만 겹치거나 다른 받는 사람이면 409 RESERVATION_CHANGED다(spec 6.15, 결정 0664의 4번) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`) |
| 실패 | R10: 선물의 오류 검사 순서는 400 → 이미 선물함(204) → 404 → 409 PERFORMANCE_STARTED → 409 REGIFT_NOT_ALLOWED → 409 RESERVATION_CHANGED → 409 SPLIT_GIFT_NOT_ALLOWED → 404 RECIPIENT_NOT_FOUND → 400 GIFT_TO_SELF → 409 HOLD_LIMIT_EXCEEDED다(위 #110 순서 행을 이것으로 고친다, spec 6.15) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`) |
| 실패 | R10: 같은 예매의 나눠 선물과 확인 창 좌석을 담은 보낸 사람의 취소가 동시에 오면 하나만 처리된다(나눠 선물이 먼저면 취소는 409 RESERVATION_CHANGED이고 토스를 부르지 않으며, 취소가 먼저면 선물은 404. 20회 반복, spec 2.4) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/reservation/ReservationSplitGiftConcurrencyTest.java`) |
| 실패 | R10: 같은 예매에서 같은 좌석을 고른 나눠 선물이 서로 다른 받는 사람 다섯에게 동시에 오면 하나만 204이고 나머지는 409 RESERVATION_CHANGED이며 그 좌석은 한 번만 옮겨진다. 서로 다른 좌석을 고른 나눠 선물 둘은 둘 다 204다(5회 반복, spec 2.4) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/reservation/ReservationSplitGiftConcurrencyTest.java`) |
| 경계 | R10: 같은 결제의 다른 예매 취소가 토스 일부 취소에서 멈춘 동안에도 나눠 선물은 기다리지 않고 204다(나눠 선물은 결제 행을 잠그지 않음, 토스 결제 취소를 래치로 멈춤, spec 2.4) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/reservation/ReservationSplitGiftConcurrencyTest.java`) |
| 실패 | R10: 받는 사람의 3석 선점과 그 사람에게 오는 2석 나눠 선물이 동시에 오면 하나만 성공하고 나머지는 409 HOLD_LIMIT_EXCEEDED이며 받는 사람은 4석을 넘지 않는다(20회 반복) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/reservation/ReservationSplitGiftConcurrencyTest.java`) |
| 정상 | R10: 선물할 수 있는 2석 이상 예매(splittable true)의 선물 창 1단계는 '선물할 좌석' 묶음(좌석마다 버튼, aria-pressed, 처음에는 아무것도 고르지 않음)과 닉네임 칸을 함께 보여 주고, 버튼을 누르면 고름·풂이 바뀐다(spec 7.12). 초점은 첫 좌석 버튼이고 묶음은 닉네임 칸 위다. 닫았다가 다시 열면 아무것도 고르지 않은 1단계다 | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 실패 | R10: 좌석을 고르지 않고 '다음'을 누르면 '선물할 좌석을 골라 주세요.'를 보여 주고 요청 없이 머물며 초점은 첫 좌석 버튼이다(닉네임도 틀렸으면 두 문구 모두). 좌석을 하나 고르면 문구가 사라진다(spec 7.12). 좌석을 골랐고 닉네임만 틀리면 닉네임 문구만이고 초점은 닉네임 칸이다 | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 정상 | R10: 일부를 고르고 '다음'을 누르면 2단계에 '보내는 좌석 A3, A4'·'내게 남는 좌석 A1, A2'와 안내 두 줄('선물한 좌석은 내 예매에서 빠지고 되돌릴 수 없습니다.'·'받는 분이 취소하면 그 좌석의 금액은 내게 환불됩니다.')을 보여 주고, 모두 고르면 '내게 남는 좌석' 줄이 없다. '이전'으로 돌아가면 고른 좌석과 닉네임이 그대로다(위 2단계 행을 #167에서 이것으로 고쳤다, spec 7.12). 좌석은 누른 순서와 관계없이 API 순서다 | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 정상 | R10: 1석 예매는 좌석 자리 없이 지금 그대로이고, 2석 이상이어도 splittable이 false면 좌석 버튼 대신 '이 예매는 결제 수단 때문에 좌석을 나눠 선물할 수 없어 예매 전체를 선물합니다.'를 보여 준다. 둘 다 모든 좌석을 seatIds로 보낸다(spec 7.12). 나눌 수 없는 결제면 초점은 닉네임 칸이다 | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 정상 | R10: '선물하기'는 recipientNickname과 seatIds(고른 좌석)를 보내고, 일부를 고른 204면 창을 닫고 상세를 다시 불러와 남은 좌석을 보여 주며 버튼 아래에 '{닉네임}님에게 A3, A4를 선물했습니다.'(role="status")를 보여 준다. 모두 고른 204는 지금처럼 내 예매로 옮긴다(위 선물 요청 행을 #167에서 이것으로 고쳤다, spec 7.12). 초점은 그 안내이고, '을/를'은 마지막 좌석 번호의 소리로 고른다(A1, A3을, 결정 0680의 4번). 다시 불러오는 동안은 카드·버튼 대신 '불러오는 중입니다.'이고 안내는 그 위다. 요청 중에 떠난 뒤 온 204로는 다시 불러오지 않는다 | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 실패 | R10: 선물 응답이 409 RESERVATION_CHANGED·SPLIT_GIFT_NOT_ALLOWED면 1단계로 돌아가 상세를 다시 불러오고, 고른 좌석은 비우고 닉네임은 둔 채 좌석 자리 아래에 그 code의 문구를 보여 주며 다시 불러온 좌석으로 버튼을 다시 그린다. 다시 불러오기가 404면 창을 닫고 404 처리, 그 밖의 실패면 창을 닫고 불러오기 오류다(spec 7.12). 다시 불러오는 동안 좌석 자리는 '불러오는 중입니다.'이고 '다음'을 누를 수 없으며, 불러온 뒤 초점은 첫 좌석 버튼(없으면 닉네임 칸)이다. 나눌 수 없다는 거절 뒤 좌석 자리에 같은 문장이 있으면 다시 보이지 않고, 1석이 되면 문구는 닉네임 칸 위다(결정 0680). 문구는 다시 고른 좌석으로 2단계에 가면 지운다(결정 0681) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 경계 | R10: 선물 거절 뒤 다시 불러오는 동안 Esc로 선물 창을 닫으면 불러온 뒤 새로 그린 '선물하기'에 초점을 둔다. 다시 불러오는 동안 닉네임 칸을 고쳐 쓰면 불러온 뒤에도 초점을 좌석 버튼으로 옮기지 않는다. 나눌 수 없다는 거절로 다시 불러왔을 때만 좌석 자리의 안내가 알림(role="alert")이고 처음 열 때는 아니다(결정 0683) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 정상 | R10: 보낸 사람이 화면으로 3석 예매의 한 좌석을 나눠 선물하면 상세에 남은 두 좌석과 선물 안내가 보이고, 받는 사람의 내 예매·예매 상세에 그 좌석이 새 예매번호와 '{보낸 사람}님이 보낸 선물'로 보이며, 받는 사람이 취소하면 결제한 보낸 사람에게 1석 금액이 환불된다는 안내가 보이고, 보낸 사람은 남은 좌석을 다시 골라 선물할 수 있다(시나리오 15, 실제 서버) | E2E | 작성(`e2e/tests/reservation-split-gift.spec.ts`) |
| 실패 | R10: 실제 HTTP 서버에 같은 예매에서 같은 좌석을 고른 나눠 선물(서로 다른 받는 사람 5건)이 동시에 오면 204는 1건이고 나머지는 409 RESERVATION_CHANGED, 5xx·연결 실패가 없으며 그 좌석은 한 사람의 내 예매에만 있고 보낸 사람의 예매는 남은 좌석뿐이다(라운드) | 부하(k6) | 작성(`load/check.js`) |
| 실패 | R10: 입장한 예매를 통째 선물·나눠 선물하면 409 RESERVATION_CHECKED_IN이고 예매·입장 코드는 그대로다(spec 6.15, #173) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckedInReservationApiTest.java`) |
| 실패 | R10: 선물의 오류 순서: 이미 선물함은 204, 공연 시작·다시 선물이 입장한 예매보다 먼저, 입장한 예매는 좌석 목록이 다름·나눠 선물할 수 없는 결제·받는 사람 조건보다 먼저다(spec 6.15의 6-1번, #173) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckedInReservationApiTest.java`) |
| 실패 | R10: 받는 분 닉네임이 규칙에 맞는 닉네임의 직원 계정이면 없는 회원과 같이 404 RECIPIENT_NOT_FOUND이고(대소문자·NFC가 달라도) 예매는 그대로다. 시연용 직원의 닉네임('입장 직원')은 400 INVALID_INPUT이다(결정 0701의 1번, 0702의 8번, #173) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckedInReservationApiTest.java`) |
| 실패 | R10: 같은 예매에 선물과 입장 처리가 동시에 오면 하나만 된다. 선물이 먼저면 선물 전 입장 코드의 입장 처리는 409 TICKET_REPLACED, 입장 처리가 먼저면 선물은 409 RESERVATION_CHECKED_IN이다(통째·나눠 선물 각각, 결정 0703의 4번, #173) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckInConcurrencyTest.java`) |
| 실패 | R10: 선물 창의 선물이 409 RESERVATION_CHECKED_IN이면 창을 닫고 상세를 다시 불러와 입장한 예매로 보인다(spec 7.12, #173) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 실패 | R10: 선물 거절(좌석이 바뀜, 나눌 수 없음) 뒤 다시 불러온 예매가 입장한 예매면 선물 창을 닫고 입장한 예매 안내 하나와 막힌 두 버튼을 보인다(결정 0725의 7번, 리뷰 지적, #176) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 정상 | R10: 입장한 예매(checkedInAt 있음)의 상세는 시작 전이어도 '예매 취소'·'선물하기'를 누를 수 없고 안내가 '입장한 예매는 취소하거나 선물할 수 없습니다.' 하나다(시작한 공연이어도 이 안내, spec 7.12, #173) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |

- 좌석 골라 선물하기(#164): 위 나눠 선물 행을 미작성으로 더했다(spec 2.1~2.4, 6.15, 7.12, [결정 0665](decisions/0665-gift-seats-test-matrix-and-docs.md)).
  백엔드 단위·통합·k6 행은 백엔드 Issue가, 프론트 행은 프론트엔드 Issue가(백엔드 PR이 먼저 병합된 뒤 따로, 결정 0660의 8번), E2E 행(시나리오 15)은 E2E Issue가 쓴다.
  recipientNickname만 담은 선물 요청과 2단계의 좌석·안내 문구를 보는 #110 프론트 행은 프론트엔드 Issue가 새 행대로 고친다(요청과 문구가 바뀐다). #167에서 고쳤다. #110의 오류 검사 순서 행은 백엔드 Issue(#166)가 좌석 목록이 없는 선물의 순서로 고쳤다.
  되돌림 확인 계획: 이미 나간 좌석 검사를 빼면 같은 좌석 나눠 선물 동시성 행이, 예매 행 잠금을 빼면 나눠 선물·취소 동시성 행이, 4석을 예매 전체 좌석 수로 세면 4석 경계 행이,
  일부 취소 가능 여부 검사를 빼면 SPLIT_GIFT_NOT_ALLOWED 행이, 같은 묶음 비교를 빼면 다시 보낸 나눠 선물 행이 실패해야 한다.
  #166에서 확인했다(되돌린 뒤 원래대로 복구): 이미 나간 좌석 검사를 빼면 3개(같은 좌석 동시성 1, 통합 2: 고른 좌석 수가 남은 좌석 수와 같으면 남은 예매를 통째로 넘겨 204)와 k6 같은 좌석 3라운드,
  4석을 예매 전체 좌석 수로 세면 1개(4석 경계), 일부 취소 가능 여부 검사를 빼면 2개(SPLIT_GIFT_NOT_ALLOWED 행, 오류 순서 행)가 실패했다.
- 되돌림 확인 계획: 선물의 받는 사람 사용자 행 잠금을 빼면 받는 사람의 선점·결제·다른 선물과 겹치는 동시성 테스트가, 예매 행 잠금을 빼면 같은 예매의 선물·취소와 선물·선물 테스트가 실패해야 한다.
  '이미 선물함 → 204'를 빼면 다시 선물 테스트가, 4석 비교를 '넘음'에서 '같거나 넘음'으로 바꾸면 경계 테스트가, 모의 환불에 결제한 사용자 대신 취소를 요청한 사용자를 넘기면 R9의 선물받은 예매 취소 테스트가 실패해야 한다.
- 뮤테이션 측정 대상에 R10의 `ReservationGiftService`와 함께 쓰는 `Nickname`·`OwnedSeats`를 더했다(#112, 결정 [0413](decisions/0413-pit-targets-r10.md)). 되돌림 확인 결과는 결정 [0411](decisions/0411-r10-gift-impl.md)에 있다.
- 입장 QR 코드와 입장 처리(#173): 위 #173 행을 미작성으로 더했다. 백엔드 행은 백엔드 Issue, 프론트 행은 프론트엔드 Issue, E2E 행은 E2E Issue가 쓴다([결정 0705](decisions/0705-check-in-test-matrix-and-docs.md)).

## R11. 좌석 선택 화면에 좌석 상태 변화를 알림

> 좌석 선택 화면에 연결한 사용자에게 그 공연의 좌석 상태 변화(선점, 해제, 결제, 취소, 만료)를 알린다. 커밋된 변경만 알리고, 한 연결에 알림은 1초에 한 번을 넘지 않는다.
> 알림을 놓쳐도 다시 연결하면 화면의 좌석 상태가 서버와 같아진다. 선물(R10)은 좌석 상태를 바꾸지 않으므로 알리지 않는다.

명세 Issue #118에서 행을 정했다(spec 2.2~2.4, 6.16, 7.2, 7.9, [결정 0443](decisions/0443-r11-test-matrix.md)). 백엔드 단위·통합 행은 백엔드 Issue가, 프론트 행은 프론트엔드 Issue가, E2E 행은 E2E Issue가 쓴다.
만료 알림은 R3 절, 시작한 공연의 연결과 `started`는 R7 절, 토큰 없는 연결은 R6 절에 둔다.
경계는 모아 보내기 1초(마지막 알림 뒤 0.999초와 1초)와 새 연결 15초(14.999초와 15초)다. 백엔드는 시각을 옮길 수 있는 `Clock`으로 모아 보내기와 예약을 확인하고,
커밋 전후는 토스 승인·결제 취소(가짜 토스, #147 전에는 모의 결제·모의 환불)를 래치로 멈춰 확인한다([결정 0143](decisions/0143-payment-concurrency-test-latch.md)). 알림이 오지 않음은 sleep이 아니라, 뒤에 일으킨 다른 변경의 알림이 먼저 오는지로 확인한다.

| 구분 | 테스트 | 계층 | 상태 |
|---|---|---|---|
| 정상 | R11: 마지막 알림을 보낸 지 1초가 지났으면 바뀐 좌석을 바로 보낸다(혼자 바뀜) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/seatevent/domain/SeatEventTimingTest.java`, `backend/src/test/java/com/curtaincall/seatevent/application/SeatEventHubTest.java`) |
| 경계 | R11: 마지막 알림 뒤 0.999초의 변경은 모았다가 1초가 될 때 한 번에 보내고, 1초 뒤의 변경은 바로 보낸다(시각을 옮겨 확인) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/seatevent/domain/SeatEventTimingTest.java`, `backend/src/test/java/com/curtaincall/seatevent/application/SeatEventHubTest.java`) |
| 실패 | R11: 모으는 동안 바뀌었다가 마지막으로 알린 상태로 돌아온 좌석은 보내지 않고, 보낼 좌석이 없으면 알림이 없다(A5를 선점했다가 해제) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/seatevent/application/SeatEventHubTest.java`) |
| 경계 | R11: 연결한 지 14.999초인 연결에는 돌아온 좌석도 지금 상태로 보내고, 15초가 된 연결에는 보내지 않는다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/seatevent/domain/SeatEventTimingTest.java`, `backend/src/test/java/com/curtaincall/seatevent/application/SeatEventHubTest.java`) |
| 정상 | R11: 연결한 뒤 다른 사용자가 선점하면 그 좌석이 HELD로 온다(seats 이벤트, 좌석 id와 API 상태만, 좌석 순서, 사용자·선점 없음) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/seatevent/SeatEventNotificationTest.java`) |
| 정상 | R11: 해제하면 AVAILABLE, 결제가 승인되면 SOLD, 예매를 취소하면 AVAILABLE이 온다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/seatevent/SeatEventNotificationTest.java`) |
| 실패 | R11: 되돌려진 선점(409 SEAT_ALREADY_HELD, 409 HOLD_LIMIT_EXCEEDED), 결제 거절(402), 환불 거절(402), 선물(R10)은 알리지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/seatevent/SeatEventNotificationTest.java`) |
| 실패 | R11: 다른 공연의 좌석 변화는 오지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/seatevent/SeatEventNotificationTest.java`) |
| 경계 | R11: 결제·취소가 토스 승인·결제 취소를 기다리는 동안(커밋 전)에는 알림이 없고, 커밋되면 SOLD·AVAILABLE이 온다(래치로 멈춤) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/seatevent/SeatEventConcurrencyTest.java`) |
| 실패 | R11: 여러 사용자가 한 공연의 여러 좌석을 동시에 선점·해제·결제해도, 받은 알림을 차례로 반영한 좌석 상태가 모두 끝난 뒤의 공연 상세(6.3)와 같다(반복) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/seatevent/SeatEventConcurrencyTest.java`) |
| 경계 | R11: 새 연결이 공연 상세를 읽은 뒤 같은 1초 안에 원래 상태로 돌아온 좌석은, 그 연결에는 돌아온 상태로 오고 오래된 연결에는 오지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/seatevent/SeatEventNotificationTest.java`) |
| 경계 | R11: LISTEN 연결이 끊겼다 다시 붙으면 그동안 바뀐 좌석을 다시 읽어 보낸다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/seatevent/SeatEventNotificationTest.java`) |
| 실패 | R11: 좌석 알림 연결은 열려 있는 동안 DB 연결을 잡지 않는다(DB 연결 풀보다 많은 알림 연결이 열려 있어도 선점·조회가 된다) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/seatevent/api/SeatEventApiTest.java`) |
| 경계 | R11: 좌석을 바꾼 트랜잭션의 NOTIFY는 그 트랜잭션 안에서 보내 커밋된 뒤에 전해진다: 결제가 좌석을 팔고 커밋 직전(예매 INSERT가 테이블 잠금을 기다림)에 멈춘 동안 다른 변경의 알림에 그 좌석이 없고, 커밋되면 SOLD가 온다(#120) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/seatevent/SeatEventConcurrencyTest.java`) |
| 정상 | R11: 새 연결에는 바뀌지 않은 좌석도 묶음의 모든 좌석을 지금 상태로, 오래된 연결에는 바뀐 좌석만 보내고, 한 번에 받은 여러 알림은 좌석 순서(A2, A10, B1)의 한 이벤트로 보낸다(#120) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/seatevent/application/SeatEventHubTest.java`) |
| 실패 | R11: 다른 공연의 변화는 그 공연의 연결에만 가고, 알림 연결이 없는 공연의 알림은 DB를 읽지 않고 버리며, 마지막 연결이 닫히면 그 공연의 상태를 지운다(#120) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/seatevent/application/SeatEventHubTest.java`) |
| 경계 | R11: LISTEN을 다시 붙인 뒤 모든 좌석을 다시 읽어 바뀐 좌석을 보내고, 보낼 때 DB를 읽지 못하면 모은 좌석을 잃지 않고 1초 뒤 다시 읽는다(#120) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/seatevent/application/SeatEventHubTest.java`) |
| 정상 | R11: 좌석 선택 화면을 열면 공연 상세를 불러와 그리고 좌석 알림에 연결하며, 화면을 떠나면(결제 화면으로 가는 것 포함) 연결을 닫는다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.realtime.test.tsx`) |
| 정상 | R11: 연결이 열릴 때마다 공연 상세를 다시 불러와 맞추고(로딩 문구 없음, 좌석·버튼을 막지 않음), 그 응답 전에 받은 알림은 응답을 반영한 뒤 받은 순서대로 반영한다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.realtime.test.tsx`) |
| 정상 | R11: seats 알림을 받으면 고르지 않은 좌석의 상태와 접근성 이름이 바뀌고 문구는 없다 | 프론트 | 작성(`frontend/src/api/seatEvents.test.ts`, `frontend/src/pages/seat/SeatSelectPage.realtime.test.tsx`) |
| 실패 | R11: 고른 좌석이 HELD·SOLD가 되면 그 좌석만 선택에서 빼고 합계를 다시 세며 '{좌석} 좌석을 다른 고객이 먼저 선택해 선택에서 뺐습니다.'를 보여 주고, 다음 행동을 하면 지운다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.realtime.test.tsx`) |
| 실패 | R11: 다른 안내가 떠 있으면 지우지 않고 그 아래 줄에 더하고, 잡힘 안내가 떠 있는 동안 또 잡히면 좌석을 더해 그 줄을 고친다('A3, A5 좌석을…', 좌석 순서, #118 세션에서 사람이 정함) | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.realtime.test.tsx`) |
| 경계 | R11: '좌석 선택 완료' 요청 중에는 고른 좌석의 알림으로 선택을 빼지 않고, 201이면 잡힘 안내 없이 결제 화면으로 가며, 그 밖의 응답(409 SEAT_ALREADY_HELD 제외)이면 응답을 처리한 뒤 잡힌 좌석을 빼고 안내를 응답 문구 아래에 더한다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.realtime.test.tsx`) |
| 실패 | R11: 연결이 끊기거나 서버가 연결을 거절하면 1·2·4·8초, 그 뒤 15초 간격(간격마다 0~1초 무작위)으로 다시 연결하고, online이 되거나 탭이 다시 보이면 바로 다시 연결하며, 다시 연결되면 공연 상세로 맞춘다(그사이 잡힌 고른 좌석은 빼고 안내) | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.realtime.test.tsx`) |
| 실패 | R11: 맞추려고 불러온 공연 상세가 그 밖의 오류나 응답 없음이면 문구 없이 연결을 닫고 다시 연결한다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.realtime.test.tsx`) |
| 정상 | R11: 좌석 화면에서 두 좌석을 고른 뒤 다른 사용자(`request` 픽스처)가 그중 하나와 고르지 않은 좌석 하나를 선점하면, 새로고침 없이 두 좌석이 '선택 불가'가 되고 고른 좌석은 선택에서 빠지며 잡힘 안내와 줄어든 합계가 보인다. 다른 사용자가 해제하면 다시 '선택 가능'이 된다(실제 서버, Vite 프록시) | E2E | 작성(`e2e/tests/realtime-seats.spec.ts`) |
| - | 1초 모아 보내기, 만료·시작 알림, 새 연결 15초, 끊김 안내 5초, 다시 연결 간격은 시간을 조작해야 하므로 E2E에서 다루지 않고 백엔드·프론트에서 검증한다(`e2e/CLAUDE.md`) | E2E | 해당 없음 |
| - | k6 기본 모듈은 끝나지 않는 SSE 응답을 이벤트 단위로 읽지 못한다(확장 필요). 커밋된 변경만 알림과 동시 변경 뒤의 일치는 백엔드 통합(동시성)이 실제 PostgreSQL의 NOTIFY로 본다(결정 0443) | 부하(k6) | 해당 없음 |
| 정상 | R11: 토스 결제 승인과 토스 결제 취소 승인은 커밋된 뒤 좌석 알림을 보내고, 결제 준비·토스 거절·결과 모름(502)·주문 정리는 알리지 않는다(spec 2.3, #145) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/seatevent/SeatEventNotificationTest.java`) |
| 정상 | R11: 입장하지 않은 사용자(기다리는 중, 줄에 없음)도 공연 상세를 조회하고 좌석 알림에 연결할 수 있다(spec 2.6, #153) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/AdmissionHoldApiTest.java`, `backend/src/test/java/com/curtaincall/seatevent/api/SeatEventApiTest.java`) |
| 실패 | R11: 줄 서기·입장·나가기·반납은 좌석 알림을 보내지 않는다(좌석이 그대로다, #153) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/QueueApiTest.java`) |
| 정상 | R11: 대기 표시 중에는 좌석 알림에 연결하지 않고, 입장하면 공연 상세로 맞춘 뒤 연결한다. '다시 줄 서기'를 누르면 연결을 닫는다(spec 7.2, #153) | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.queue.test.tsx`) |
| 정상 | R11: 나눠 선물은 좌석 상태를 바꾸지 않으므로 좌석 알림을 보내지 않고, 나뉜 예매를 취소하면 그 예매의 좌석만 AVAILABLE로 알린다(같은 결제의 다른 예매 좌석은 SOLD 그대로라 알리지 않는다, #164) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/seatevent/SeatEventNotificationTest.java`) |
| 정상 | R11: 입장 처리(성공·거절)는 좌석 알림을 보내지 않는다(연결한 사용자에게 아무 알림이 가지 않고 좌석은 SOLD 그대로, spec 2.3, #173) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckInSideEffectsTest.java`) |

- 되돌림 확인 계획: `NOTIFY`를 좌석을 바꾼 트랜잭션 밖에서 바로 보내게 바꾸면 '커밋 전에는 알림이 없다' 테스트가, 마지막으로 알린 상태와 비교하지 않으면 '돌아온 좌석' 테스트가,
  1초 비교를 바꾸면(마지막 알림 뒤 1초에도 기다림) 모아 보내기 경계 테스트가, 새 연결 15초를 빼면 새 연결 테스트가, 만료 예약을 빼면 R3의 만료 알림 테스트가 실패해야 한다.
  화면은 요청 중 고른 좌석을 빼지 않는 조건을 빼면 '요청 중' 테스트가, 공연 상세 응답 전의 알림을 모아 두지 않으면 순서 테스트가 실패해야 한다.
- R11 클래스(`SeatEventTiming`, `SeatEventHub`, `SeatEventService`)를 뮤테이션 측정 대상에 더했다([결정 0453](decisions/0453-pit-targets-r11.md), #120). 새 대상의 변이 112개가 모두 죽었다.
- 시나리오 2(R1, `e2e/tests/seat-conflict.spec.ts`)는 '화면이 좌석 상태를 저절로 다시 불러오지 않는다'에 기대어 다른 사용자가 잡은 좌석을 골랐다.
  좌석 알림이 들어가면 그 좌석이 바로 '선택 불가'가 되어 그 흐름이 성립하지 않으므로, 프론트엔드 Issue #121이 그 테스트에서만 좌석 알림 경로를 막아
  '실시간 반영이 끊긴 동안'의 흐름으로 고쳤다(결정 0443·0463). R1의 화면 흐름(409 안내, 선택 비우기, 다시 불러오기)은 그대로 본다.
- 프론트 행의 되돌림 확인(#121): 구현을 38가지로 바꿔 모두 노린 테스트가 실패하는 것을 확인했다(목록은 [진행 기록 #121](history/0121-seat-realtime-screen.md)).
  운영 이미지는 압축 목록을 빼면 'Content-Encoding 없음'이 실패한다.
- 입장 QR 코드와 입장 처리(#173): 위 #173 행을 미작성으로 더했다. 백엔드 행은 백엔드 Issue, 프론트 행은 프론트엔드 Issue, E2E 행은 E2E Issue가 쓴다([결정 0705](decisions/0705-check-in-test-matrix-and-docs.md)).

## R12. 대기열: 먼저 줄 선 사람이 먼저, 입장 인원 이하, 한 사람 한 자리

> 대기열은 공연마다 따로다. 한 사용자는 한 공연의 대기열에 자리 하나만 가지고, 창을 여러 개 열거나 새로고침해도 순서는 그대로다.
> 먼저 줄 선 사람이 먼저 입장하고, 한 공연에 입장해 있는 사람은 그 공연의 입장 인원을 넘지 않는다. 입장한 사람이 결제를 마치거나 입장을 반납하면 그 자리는 다음 사람에게 간다.
> 기다리는 사람이 2분 동안 순서를 확인하지 않으면(현재 시각이 마지막 확인 + 2분과 같거나 이후) 줄에서 뺀다. 줄 서기와 순서 확인이 동시에 들어와도 자리는 하나이고 입장 인원을 넘지 않는다.

명세 Issue #153에서 행을 정했다(spec 2.2~2.4, 2.6, 6.17, 7.13, [결정 0614](decisions/0614-queue-test-matrix-and-docs.md)). 백엔드 통합·k6 행은 대기열 백엔드 Issue가, 프론트 행은 프론트엔드 Issue가, E2E 행은 E2E·부하 Issue가 쓴다.
판정은 Redis의 Lua 스크립트 안에 있어 Testcontainers Redis로 통합 테스트에서 본다. 시각은 주입한 `Clock`을 옮겨 스크립트에 넘긴다(결정 0611).
경계는 무응답 2분(1분 59.999초와 2분)과 입장 인원(인원 − 1명과 인원만큼 입장해 있을 때)이다.

| 구분 | 테스트 | 계층 | 상태 |
|---|---|---|---|
| 정상 | R12: 줄이 없으면 줄 서기가 바로 ADMITTED(ahead 0)를 준다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/QueueApiTest.java`) |
| 정상 | R12: 입장 인원이 2인 공연에 A·B·C·D가 차례로 줄 서면 A·B는 ADMITTED, C는 WAITING(ahead 0), D는 WAITING(ahead 1)이다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/QueueApiTest.java`) |
| 정상 | R12: 입장한 A의 결제가 승인(201)되면 입장이 반납되고 C의 다음 순서 확인이 ADMITTED, D의 ahead가 0이다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/AdmissionHoldApiTest.java`) |
| 정상 | R12: 입장한 A가 나가면(DELETE) C가 입장하고, 기다리는 C가 나가면 D의 ahead가 줄어든다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/QueueApiTest.java`) |
| 정상 | R12: 같은 사용자가 줄 서기를 다시 보내면(새로고침) 순번이 그대로라 ahead가 같고, 입장해 있으면 그대로 ADMITTED다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/QueueApiTest.java`) |
| 경계 | R12: 마지막 확인 뒤 1분 59.999초의 순서 확인은 자리가 그대로이고, 2분이 된 순간에는 줄에서 빠져 404 NOT_FOUND다(뒤 사람의 ahead가 줄어든다) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/QueueApiTest.java`) |
| 경계 | R12: 입장 인원 − 1명이 입장해 있으면 다음 사람이 입장하고, 입장 인원만큼 입장해 있으면 기다린다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/QueueApiTest.java`) |
| 경계 | R12: 입장이 끝나면(입장 만료 시각) 그 자리로 기다리는 맨 앞 사람이 입장한다(그 공연의 다음 동작 때) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/QueueApiTest.java`) |
| 실패 | R12: 무응답으로 빠졌거나 입장이 끝난 사용자가 다시 줄 서면 맨 뒤에 선다(이전 순번을 쓰지 않는다) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/QueueApiTest.java`) |
| 정상 | R12: 대기열은 공연마다 따로다(한 공연의 입장과 줄이 다른 공연의 입장 수·ahead에 들지 않는다) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/QueueApiTest.java`) |
| 실패 | R12: 결제 승인의 저장한 응답을 다시 받으면(6.7.1) 입장을 반납하지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/AdmissionHoldApiTest.java`) |
| 실패 | R12: 결제 승인 뒤 반납이 예상하지 못한 오류로 끝나도 결제 응답은 201이고 예매가 남는다(#156, 결정 0632) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/AdmissionHoldApiTest.java`) |
| 실패 | R12: 결제 뒤 반납할 범위를 만들다 예외가 나도 넘기지 않고 저장소를 부르지 않는다(#156, 결정 0633의 5번) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/queue/application/QueueServiceTest.java`) |
| 실패 | R12: 같은 사용자의 줄 서기를 여러 창에서 동시에 보내도 자리는 하나다(모두 같은 상태, 뒤 사용자의 ahead가 하나만 는다) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/queue/QueueConcurrencyTest.java`) |
| 실패 | R12: 입장 자리가 하나 남았을 때 여러 사용자의 줄 서기·순서 확인이 동시에 와도 입장 수는 입장 인원을 넘지 않는다(반복) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/queue/QueueConcurrencyTest.java`) |
| 정상 | R12: 여러 사용자가 동시에 줄 서면 순번이 모두 다르고, 반납할 때마다 먼저 줄 선 사람부터 입장한다 | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/queue/QueueConcurrencyTest.java`) |
| - | 판정이 Redis의 Lua 스크립트 안에 있어 스크립트 없이 돌리는 단위 테스트로는 보지 않는다. 스크립트 결과를 응답으로 바꾸는 자바 코드가 생기면 백엔드 Issue가 단위 행을 더한다(결정 0614) | 백엔드 단위 | 해당 없음 |
| 경계 | R12·R13: 명세 시간 값(입장 5분, 무응답 2분)과, 키를 지울 때까지 남은 시간은 현재 시각부터 세고 1ms보다 작아지지 않는다(#155, 결정 0620) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/queue/domain/QueueScopeTest.java`) |
| 정상 | R12: 대기 표시에서 ahead에 따라 '내 앞에 N명'·'다음 차례입니다'로 바꾸고, 순서 확인이 ADMITTED면 공연 상세를 다시 불러와 배치도를 보여 준다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.queue.test.tsx`) |
| 정상 | R12: 입장 인원이 2인 회차에 두 사용자가 입장해 있을 때 세 번째 사용자가 화면으로 들어가면 대기 표시('다음 차례입니다')가 보이고, 앞 사용자 하나가 나가면 새로고침 없이 배치도가 열려 예매까지 할 수 있다(시나리오 14) | E2E | 작성(`e2e/tests/queue.spec.ts`) |
| 실패 | R12: 한 공연에 많은 사용자가 동시에 줄 서고 순서를 확인해도 입장 수가 입장 인원을 넘지 않고(입장한 사용자들의 선점이 동시에 성공한 수로 본다), 입장 순서가 줄 선 순서다 | 부하(k6) | 작성(`load/check.js`) |
| 실패 | R12·R1: 입장 인원이 큰 회차와 작은 회차에 60명씩 1초 안에 줄 서서 3초마다 확인하며 선점·해제·나가기를 해도 입장해 있는 사람 수가 입장 인원을 넘지 않고, 같은 좌석을 두 사용자가 잡지 않으며, 모두 끝내 입장한다(수동 대기열 효과 측정, 스테이징, #159) | 부하(k6, 수동) | 작성(`load/queue.js`) |
| 정상 | R12: 입장 처리는 대기열과 그 입장을 바꾸지 않는다(대기열 저장소를 부르지 않아, 대기열에 입장해 있는 사용자가 그대로 ADMITTED이고 기다리는 사람의 ahead가 그대로, spec 2.7, #173) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckInSideEffectsTest.java`) |

- 되돌림 확인 계획: 채우기를 정리보다 먼저 하면 입장 만료 경계 테스트가, 채우기의 비교를 '<'에서 '≤'로 바꾸면 입장 인원 경계 테스트가, 무응답 비교를 '≤'에서 '<'로 바꾸면 2분 경계 테스트가,
  줄 서기에서 이미 있는지 보지 않으면 다시 줄 서기·여러 창 동시성 테스트가, 결제 승인 뒤 반납을 빼면 결제 반납 테스트가 실패해야 한다.
  스크립트를 여러 명령으로 나눠 보내면(원자성 없음) 입장 인원 동시성 테스트가 반복 중에 실패해야 한다.
- 입장 QR 코드와 입장 처리(#173): 위 #173 행을 미작성으로 더했다. 백엔드 행은 백엔드 Issue, 프론트 행은 프론트엔드 Issue, E2E 행은 E2E Issue가 쓴다([결정 0705](decisions/0705-check-in-test-matrix-and-docs.md)).

## R13. 입장한 사용자만 선점, 입장은 5분

> 좌석 선점은 그 공연에 입장한 사용자만 할 수 있다. 줄을 서지 않았거나 아직 기다리는 중이면 `409 ADMISSION_REQUIRED`, 입장이 끝났으면 `409 ADMISSION_EXPIRED`.
> 입장은 5분간 유효하고, 현재 시각이 입장 만료 시각과 같거나 이후면 입장이 끝난 것이다. 입장은 선점 요청을 확인할 때 한 번 판정하고, 통과한 선점은 저장이 만료 시각을 넘겨 끝나도 성공한다.
> 입장이 끝나도 이미 가진 유효한 선점으로는 결제할 수 있다(R3·R4). 대기열(Redis)이 응답하지 않으면 선점을 거절한다(`503 QUEUE_UNAVAILABLE`).
> 좌석 조회와 좌석 알림(R11)에는 입장이 필요 없다. 4석 한도(R2)는 입장과 따로다.

명세 Issue #153에서 행을 정했다(spec 2.2, 2.4, 2.6, 6.4, 7.2, [결정 0614](decisions/0614-queue-test-matrix-and-docs.md)). 맡는 Issue는 R12와 같다.
경계는 입장 만료 시각(1ms 전과 같은 시각)과 '확인 뒤 잠금을 기다리는 동안 만료'다. 뒤의 것은 사용자 행 잠금을 다른 트랜잭션으로 잡아 두고(결정 0143의 래치) 시계를 옮겨 본다.

| 구분 | 테스트 | 계층 | 상태 |
|---|---|---|---|
| 정상 | R13: 입장한 사용자는 선점할 수 있다(201) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/AdmissionHoldApiTest.java`) |
| 실패 | R13: 줄을 서지 않은 사용자, 기다리는 중인 사용자, 나간 사용자의 선점은 409 ADMISSION_REQUIRED이고 좌석이 잡히지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/AdmissionHoldApiTest.java`) |
| 경계 | R13: 입장 만료 시각 1ms 전의 선점은 201이고, 같은 시각의 선점은 409 ADMISSION_EXPIRED다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/AdmissionHoldApiTest.java`) |
| 경계 | R13: 입장 만료 직전에 입장 확인을 통과한 선점은 사용자 행 잠금을 기다리는 동안 만료 시각이 지나도 201이다 | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/queue/QueueConcurrencyTest.java`) |
| 실패 | R13: 입장이 끝난 사용자가 다시 줄을 서거나 나가면 끝난 입장 기록이 지워져, 그 뒤 기다리는 중의 선점은 409 ADMISSION_REQUIRED다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/AdmissionHoldApiTest.java`) |
| 실패 | R13: Redis가 응답하지 않으면 선점은 503 QUEUE_UNAVAILABLE이고 좌석이 잡히지 않으며, 줄 서기·순서 확인·나가기도 503이다. 공연 상세·결제·내 예매는 그대로 된다(Redis 컨테이너를 멈춤) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/QueueRedisOutageTest.java`) |
| 정상 | R13: 오류 순서: 시작한 공연은 입장 확인보다 먼저(PERFORMANCE_STARTED), 입장 확인은 4석 한도·좌석 확인보다 먼저다(입장하지 않고 5석을 요청하면 ADMISSION_REQUIRED, 입장하지 않고 잡힌 좌석을 요청해도 ADMISSION_REQUIRED) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/AdmissionHoldApiTest.java`) |
| 정상 | R13: 결제 준비·승인, 예매 취소·선물은 입장을 확인하지 않는다(입장하지 않은 사용자도 된다) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/AdmissionHoldApiTest.java`) |
| 정상 | R13: 입장 확인은 DB 트랜잭션 전에 한다(Redis 응답을 늦추는 동안 같은 좌석을 담은 다른 사용자의 선점이 기다리지 않는다) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/queue/QueueConcurrencyTest.java`) |
| 정상 | R13: 줄 서기가 ADMITTED면 대기 표시 없이 배치도와 '입장 후 5분 안에 좌석을 선택해 주세요.'를 보여 주고, WAITING이면 배치도 대신 대기 표시를 보여 준다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.queue.test.tsx`) |
| 실패 | R13: '좌석 선택 완료'가 409 ADMISSION_EXPIRED·ADMISSION_REQUIRED면 그 code의 문구와 '다시 줄 서기'를 보여 주고 '좌석 선택 완료'를 막으며(좌석을 고쳐도 남음), '다시 줄 서기'를 누르면 고른 좌석을 비우고 줄 서기를 보낸다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.queue.test.tsx`) |
| 실패 | R13: '좌석 선택 완료'가 503 QUEUE_UNAVAILABLE이면 그 문구를 보여 주고 고른 좌석을 그대로 두며 다시 누를 수 있다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.queue.test.tsx`) |
| 실패 | R13: 줄을 서지 않은 사용자가 API로 선점하면 409 ADMISSION_REQUIRED이고, 화면으로 들어가 입장한 뒤에는 같은 좌석을 선점할 수 있다(줄을 건너뛸 수 없음, 시나리오 14) | E2E | 작성(`e2e/tests/queue.spec.ts`) |
| - | 입장 5분·무응답 2분 경계는 시간을 옮겨야 해서 E2E에서 다루지 않고 백엔드·프론트에서 본다 | E2E | 해당 없음 |
| 실패 | R13: 입장하지 않은 사용자의 선점은 동시에 많이 와도 모두 409 ADMISSION_REQUIRED이고 좌석이 잡히지 않는다 | 부하(k6) | 작성(`load/check.js`) |
| 정상 | R13: 나눠 선물과 seatIds를 담은 예매 취소도 입장을 확인하지 않는다(입장하지 않은 사용자도 된다, #164) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/AdmissionHoldApiTest.java`) |
| 정상 | R13: 입장 처리와 회차 목록은 대기열의 입장을 확인하지 않고, Redis가 응답하지 않아도 된다(Redis 컨테이너를 멈춤, spec 2.7, #173) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckInSideEffectsTest.java`) |

- 되돌림 확인 계획: 입장 확인을 빼면 '입장하지 않은 선점' 테스트가, 만료 비교를 '≤'에서 '<'로 바꾸면 만료 경계 테스트가, 확인을 잠금 뒤로 옮기면 '잠금을 기다리는 동안 만료' 테스트가,
  끝난 입장 기록을 남기지 않으면 ADMISSION_EXPIRED 테스트가, Redis 오류를 통과로 처리하면 Redis 멈춤 테스트가 실패해야 한다.
- 입장 QR 코드와 입장 처리(#173): 위 #173 행을 미작성으로 더했다. 백엔드 행은 백엔드 Issue, 프론트 행은 프론트엔드 Issue, E2E 행은 E2E Issue가 쓴다([결정 0705](decisions/0705-check-in-test-matrix-and-docs.md)).

## R14. 예매마다 입장 QR 코드가 하나, 나누거나 통째로 선물하면 새 코드

> 예매마다 입장 QR 코드가 하나 있다. 예매를 취소하면 그 QR 코드로는 입장할 수 없다. 예매를 나누거나 통째로 선물하면 예전 QR 코드로는 입장할 수 없고, 바뀐 예매마다 새 QR 코드가 나온다
> (나눠 선물로 나뉜 두 예매는 QR 코드가 따로다). 같은 선물을 다시 보내 아무것도 바뀌지 않으면 QR 코드도 그대로다.
> QR 코드는 서버가 만든 맞히기 어려운 무작위 값이고 시간이 지나도 바뀌지 않는다(캡처로도 보일 수 있지만 같은 표로는 한 번만 입장한다, R15).

명세 Issue #173에서 행을 정했다(spec 2.1, 2.3, 2.7, 6.14, 6.15, 7.12, [결정 0705](decisions/0705-check-in-test-matrix-and-docs.md)). 백엔드 행은 백엔드 Issue가, 프론트 행은 프론트엔드 Issue가, E2E 행은 E2E Issue가 쓴다.
예전 QR 코드로 입장 처리를 거절하는 것은 R15 절에서 본다.

| 구분 | 테스트 | 계층 | 상태 |
|---|---|---|---|
| 정상 | R14: 결제 승인으로 생긴 예매는 입장 코드(`CC1-` + 16진수 대문자 32자)를 받고 예매 상세에 entryCode로 나오며, 예매마다 다르다(결정 0702의 2번) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/EntryCodeApiTest.java`) |
| 정상 | R14: 새 마이그레이션 전에 있던 예매(취소한 예매 포함)는 마이그레이션 뒤 모두 서로 다른 입장 코드를 가진다(이미 있는 예매 채우기, 결정 0702의 7번) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/EntryCodeMigrationTest.java`) |
| 정상 | R14: 통째 선물하면 그 예매의 입장 코드가 새 값으로 바뀌고, 바꾸기 전 값이 지난 입장 코드로 남는다(그 예매 id와 바꾼 시각) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/EntryCodeApiTest.java`) |
| 정상 | R14: 나눠 선물하면 원래 예매(남은 좌석)는 새 입장 코드를 받고 바꾸기 전 값이 지난 입장 코드로 남으며, 받는 사람의 새 예매는 또 다른 입장 코드를 받는다(세 값이 모두 다름) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/EntryCodeApiTest.java`) |
| 경계 | R14: 같은 선물을 다시 보내 204(아무것도 바뀌지 않음)면 입장 코드는 그대로이고 지난 입장 코드가 늘지 않는다(통째 선물을 다시 보냄, 나눠 선물한 같은 요청을 다시 보냄) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/EntryCodeApiTest.java`) |
| 실패 | R14: 선물이 거절되면(받는 사람 4석 초과, 없는 닉네임, 좌석 목록이 다름, 입장한 예매) 입장 코드는 그대로다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/EntryCodeApiTest.java`) |
| 정상 | R14: 예매를 취소해도 입장 코드는 그대로이고 지난 입장 코드로 옮기지 않는다(그 값의 입장 처리는 R15의 취소한 예매) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/EntryCodeApiTest.java`) |
| 정상 | R14: 입장 코드는 시간이 지나도 바뀌지 않는다(시계를 하루 옮겨 다시 읽어도 같음) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/EntryCodeApiTest.java`) |
| 정상 | R14: 내 예매 목록(MyReservation)에는 entryCode가 없고, 다른 사용자의 예매 상세는 지금처럼 404 NOT_FOUND라 입장 코드를 볼 수 없다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/EntryCodeApiTest.java`) |
| 정상 | R14: 예매 상세가 entryCode를 '입장 QR 코드'(role="img")로 그리고 그 안내를 보이며, 값은 글자로 보이지 않는다(그린 QR 코드를 읽으면 entryCode와 같음) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`, `frontend/src/test/qrCode.test.tsx`) |
| 정상 | R14: 나눠 선물 뒤 다시 불러온 상세는 새 entryCode의 QR 코드를 그린다(바뀌었다는 안내는 없음) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 정상 | R14: 공연이 시작한 예매의 상세도 QR 코드를 보인다(늦게 온 관객) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 정상 | R14: 나눠 선물·통째 선물·취소 뒤 예전 QR 코드로 입장 처리하면 거절된다(시나리오 16) | E2E | 작성(`e2e/tests/check-in.spec.ts`의 R14 테스트: 나눠 선물 전·통째 선물 전 코드는 '예전 QR 코드', 취소한 예매는 '취소한 예매', 지금 코드는 '다른 회차') |

- 되돌림 확인 계획: 선물에서 입장 코드를 바꾸지 않으면 통째·나눠 선물의 바꾸기 테스트가, 바꾸기 전 값을 남기지 않으면 지난 코드 테스트가, 다시 보낸 같은 선물에서도 바꾸면 204 경계 테스트가,
  취소가 코드를 지난 코드로 옮기면 취소 테스트가, 상세가 entryCode를 글자로 보이면 프론트 테스트가 실패해야 한다.
- 되돌림 확인(백엔드, #175, 2026-12-07): 통째 선물의 코드 바꾸기를 빼면 통째 선물 테스트 1개가, 나눠 선물의 바꾸기를 빼면 나눠 선물 테스트 2개(원래 예매와 지난 코드가 같은 값으로 겹침)가,
  다시 보낸 같은 선물에서도 바꾸면 204 경계 테스트가, 취소가 코드를 지난 코드로 옮기면 취소 테스트가 실패했다(모두 `EntryCodeApiTest`). 원래대로 돌린 뒤 통과했다.
- 되돌림 확인(프론트, #176, 2026-12-07): 티켓의 QR 코드에 entryCode 대신 예매번호를 담으면 `ReservationDetailPage.test.tsx`의 QR 코드 테스트 5개가 실패했다(다른 라이브러리로 풀어 비교, 결정 0721). 원래대로 돌린 뒤 통과했다.

## R15. 직원의 입장 처리: 그날의 진짜 표를 한 번만

> 입장 처리는 직원만 한다. 직원은 맡은 공연장의 회차를 고르고 입장 QR 코드나 예매번호로 표를 확인한다. 그 회차가 입장 가능 시간이고, 진짜 표이고, 예전 QR 코드가 아니고, 취소하지 않았고,
> 그 회차의 표이고, 아직 입장하지 않았으면 입장을 기록한다. 거절하면 이유를 알린다. 한 번 입장 처리하면 그 예매의 좌석이 모두 입장하고, 같은 표로는 한 번만 입장한다(동시에 찍어도 같다).
> 입장 가능 시간은 공연 당일 한국 시간 0시부터 다음 날 0시 전까지다(공연이 시작해도 그날이면 입장 처리한다). 시연에서 그날 공연을 예매하고 바로 입장 처리해 볼 수 있게 정한 시간이다.
> 입장 처리는 보유 좌석 수(R2), 좌석 상태와 좌석 알림(R11), 대기열과 그 입장(R12·R13)을 바꾸지 않는다. 입장한 예매는 취소·선물할 수 없다(R9·R10).

명세 Issue #173에서 행을 정했다(spec 2.4, 2.7, 3.4, 6.18, 7.14, [결정 0705](decisions/0705-check-in-test-matrix-and-docs.md)). 백엔드 통합·k6 행은 백엔드 Issue가, 프론트 행은 프론트엔드 Issue가, E2E 행은 E2E Issue가 쓴다.
경계는 입장 가능 시간(공연 당일 한국 0시 1ms 전·0시, 다음 날 0시 1ms 전·0시)이다. 동시성은 예매 행 잠금을 다른 트랜잭션으로 잡아 두는 래치(결정 0143)와 늦춘 가짜 토스로 본다.
권한(401·403)은 R6 절, 시작한 공연의 입장 처리는 R7 절, 입장한 예매의 취소·선물은 R9·R10 절에 있다.

| 구분 | 테스트 | 계층 | 상태 |
|---|---|---|---|
| 정상 | R15: 직원이 맡은 공연장의 그날 회차에서 입장 코드로 입장 처리하면 200 CheckIn(예매번호, 좌석, checkedInAt)이고, 예매에 입장 시각과 처리한 직원이 남으며 예매 상세의 checkedInAt이 그 시각이다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckInApiTest.java`) |
| 정상 | R15: 예매번호로 입장 처리해도 같다. 나눠 선물한 원래 예매의 번호는 남은 좌석의 예매를 입장시킨다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckInApiTest.java`) |
| 정상 | R15: 한 번 입장 처리하면 그 예매의 좌석이 모두 입장한다(CheckIn의 좌석이 예매의 모든 좌석, 좌석 일부 입장 없음) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckInApiTest.java`) |
| 경계 | R15: 입장 가능 시간: 공연 당일 한국 0시 1ms 전은 409 CHECK_IN_CLOSED, 0시는 200, 다음 날 0시 1ms 전은 200, 다음 날 0시는 409 CHECK_IN_CLOSED다(UTC 날짜와 다른 한국 날짜의 회차 포함) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckInApiTest.java`) |
| 실패 | R15: 모르는 값(형식이 맞는 지어낸 입장 코드, 형식이 다른 글자, 없는 예매번호)은 404 TICKET_NOT_FOUND다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckInApiTest.java`) |
| 실패 | R15: 지난 입장 코드(통째 선물·나눠 선물 전 값)는 409 TICKET_REPLACED이고 바뀐 예매에 입장을 기록하지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckInApiTest.java`) |
| 실패 | R15: 취소한 예매의 입장 코드·예매번호는 409 TICKET_CANCELED다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckInApiTest.java`) |
| 정상 | R15: 공연 주기 생성이 만든 같은 공연장의 그날 두 회차(19:30·23:55)가 입장 처리할 회차 목록에 시작 시각순으로 둘 다 나오고, 19:30 회차가 시작한 뒤와 23:59:59.999에도 둘 다, 자정부터는 둘 다 빠진다(#186) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/SameDayShowsCheckInTest.java`) |
| 실패 | R15: 같은 공연장·같은 날 19:30 회차에서 23:55 회차의 표(입장 코드, 예매번호)는 409 WRONG_PERFORMANCE이고 덧붙임 performance가 23:55 회차다. 반대 방향도 같고 입장 기록은 남지 않는다(#186) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/SameDayShowsCheckInTest.java`) |
| 경계값 | R15·R9·R7: 23:55 회차는 23:34:59.999까지 취소, 23:35부터 CANCEL_DEADLINE_PASSED, 23:55부터 PERFORMANCE_STARTED(취소·선점), 입장 처리는 23:59:59.999까지 되고 자정부터 CHECK_IN_CLOSED다(#186) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/SameDayShowsCheckInTest.java`) |
| 정상 | R15: 회차 고르기에서 제목·장소가 같고 시각만 다른 두 회차(19:30·23:55)는 서로 다른 링크이고, 각각 자기 회차의 입장 처리로 가서 위쪽에 그 시각을 보인다. 같은 날 23:55 회차의 표는 '다른 회차의 표입니다 (… 23:55 · 장소)'다(#186) | 프론트 | 작성(`frontend/src/pages/staff/StaffPerformancesPage.test.tsx`, `frontend/src/pages/staff/CheckInPage.test.tsx`) |
| 실패 | R15: 다른 회차의 표는 409 WRONG_PERFORMANCE이고 덧붙임 performance에 그 표의 회차(제목, 일시, 장소)가 있으며 입장을 기록하지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckInApiTest.java`) |
| 실패 | R15: 이미 입장한 표는 409 ALREADY_CHECKED_IN이고 덧붙임 checkedInAt이 처음 입장 시각이며 입장 기록은 그대로다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckInApiTest.java`) |
| 경계 | R15: 시계가 나노초를 주어도(Linux) 200의 checkedInAt은 DB에 남은 시각(마이크로초)과 같고, 다시 찍은 409 ALREADY_CHECKED_IN·예매 상세·내 예매의 checkedInAt도 같은 값이다(리뷰 지적, #175) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckInApiTest.java`) |
| 실패 | R15: 없는 회차와 맡지 않은 공연장의 회차는 404 NOT_FOUND다(맡은 공연장 표, 모든 공연장 직원은 모든 회차) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckInApiTest.java`) |
| 실패 | R15: 본문에 entryCode와 reservationNumber가 둘 다 있거나 둘 다 없거나, 빈 값·101자·문자열이 아니거나, 예매번호 형식이 아니면 400 INVALID_INPUT이다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckInApiTest.java`) |
| 정상 | R15: 판정 순서: 403 → 400 → 404(회차) → CHECK_IN_CLOSED → TICKET_NOT_FOUND → TICKET_REPLACED → TICKET_CANCELED → WRONG_PERFORMANCE → ALREADY_CHECKED_IN(두 조건이 겹친 표마다 앞의 것, 예: 입장 시간이 아닌 회차에서 모르는 표는 CHECK_IN_CLOSED, 취소한 다른 회차 표는 TICKET_CANCELED, spec 6.18) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckInApiTest.java`) |
| 실패 | R15: 같은 표를 직원 여럿이 동시에 입장 처리하면 200은 하나이고 나머지는 409 ALREADY_CHECKED_IN(그 200의 시각)이다(반복) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckInConcurrencyTest.java`) |
| 정상 | R15: 입장 처리는 예매 행만 잠근다(같은 결제의 다른 예매 취소가 토스를 기다리는 동안에도 입장 처리가 기다리지 않는다) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckInConcurrencyTest.java`) |
| 정상 | R15: 입장 처리는 좌석·선점·결제·사용자를 바꾸지 않는다(입장 처리 전후로 좌석 SOLD, 선점 PAID, 결제 SUCCEEDED 그대로) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckInApiTest.java`) |
| 정상 | R15: 입장 가능 시간 판정은 한국 날짜로 한다(경계 시각을 주입한 시계로 판정하는 단위 테스트) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/checkin/domain/CheckInWindowTest.java`) |
| 실패 | R15: 같은 표에 입장 처리를 동시에 10건 보내도 200은 정확히 하나, 나머지는 409 ALREADY_CHECKED_IN이고 예매의 입장 시각이 성공 응답의 시각과 같다. 회차는 입장 처리 시험 회차(6.9, 자정 근처면 기다림)로 얻는다(구현 전 설계 메모, 결정 0650) | 부하(k6) | 작성(`load/check.js`) |
| 정상 | R15: 입장 처리가 200이면 '입장 완료'(role="status")와 예매번호, '좌석 A1, A2 · 2매'를 보이고, 닉네임은 보이지 않는다 | 프론트 | 작성(`frontend/src/pages/staff/CheckInPage.test.tsx`) |
| 실패 | R15: 표의 거절 다섯 code는 '입장할 수 없습니다'와 그 문구(role="alert")를 보이고, WRONG_PERFORMANCE는 그 회차의 일시·장소, ALREADY_CHECKED_IN은 입장 시각(HH:mm)을 괄호로 붙인다 | 프론트 | 작성(`frontend/src/pages/staff/CheckInPage.test.tsx`, `frontend/src/api/staff.test.ts`) |
| 실패 | R15: CHECK_IN_CLOSED와 회차의 404는 문구와 '회차 바꾸기'를 보이고, 400·500·응답 없음은 그 문구를 보인다 | 프론트 | 작성(`frontend/src/pages/staff/CheckInPage.test.tsx`) |
| 정상 | R15: 카메라가 읽은 값이 입장 코드 모양이면 entryCode로 보내고, 아니면 요청 없이 '확인할 수 없는 표입니다.'를 보인다. 결과가 떠 있는 동안 읽지 않고 '다음 표 찍기'를 누르면 다시 읽는다 | 프론트 | 작성(`frontend/src/pages/staff/CheckInPage.test.tsx`, `frontend/src/pages/staff/qrReader.test.ts`, `frontend/src/pages/staff/ticketInput.test.ts`) |
| 실패 | R15: 카메라를 거절했거나 열 수 없으면 '카메라를 쓸 수 없습니다. …'를 보이고 예매번호 칸은 그대로 쓸 수 있다 | 프론트 | 작성(`frontend/src/pages/staff/CheckInPage.test.tsx`) |
| 실패 | R15: 켜 둔 카메라가 저절로 끊기면(트랙 ended) 읽기를 멈추고 카메라를 쓸 수 없다는 안내와 '카메라 켜기'를 보이며, 직원이 끈 뒤에는 안내가 없다. 안내는 처음부터 있던 빈 알림 영역에 넣는다(결정 0724의 3번, 0725의 4번, #176) | 프론트 | 작성(`frontend/src/pages/staff/CheckInPage.test.tsx`) |
| 정상 | R15: 예매번호 칸은 숫자만 쳐도 4·8·12자리 뒤에 하이픈을 넣고(친 하이픈도 받음), 16자리가 되면 '확인'(Enter 포함)을 누를 수 있으며 reservationNumber로 보낸다. 요청 중에는 '확인'을 누를 수 없다 | 프론트 | 작성(`frontend/src/pages/staff/CheckInPage.test.tsx`, `frontend/src/pages/staff/ticketInput.test.ts`) |
| 정상 | R15: 예매번호로 보낸 결과가 입장 완료면 칸을 비워 다음 번호를 바로 보내고(같은 번호를 다시 보내지 않음), 거절·그 밖의 오류면 번호를 남긴 채 전체 선택한다. 요청 중에 고쳐 치기 시작한 글자는 건드리지 않고, 카메라 결과는 칸을 건드리지 않는다(결정 0724의 1번, 리뷰 지적, #176) | 프론트 | 작성(`frontend/src/pages/staff/CheckInPage.test.tsx`) |
| 정상 | R15: '다음 표 찍기'를 누르면 카메라 화면이 보일 때(켬, 결과가 뜬 동안 켠 때 포함)는 초점이 이름이 '카메라 화면'인 카메라 화면(Tab 순서 밖)이고 예매번호 칸이 아니며, 없을 때(꺼짐, 결과가 뜬 동안 끔, 켜는 중, 쓸 수 없음 안내, 저절로 끊김)는 예매번호 칸이다. 초점은 결과가 사라진 뒤에 옮기고, 켜는 중에 누른 뒤 카메라가 켜지거나 카메라로 읽은 결과가 와도 초점을 옮기지 않는다(결정 0734·0735, #181) | 프론트 | 작성(`frontend/src/pages/staff/CheckInPage.test.tsx`의 '"다음 표 찍기" 뒤 초점' 묶음과 R15 다시 읽기 테스트) |
| 정상 | R15: 카메라를 켠 채 '다음 표 찍기'를 누르면 초점이 이름이 '카메라 화면'인 카메라 화면이고 예매번호 칸이 아니며, Enter로 눌러도 카메라 화면에 초점 테두리가 없다(휴대폰 키패드가 뜨지 않게, 시나리오 16) | E2E | 작성(`e2e/tests/check-in.spec.ts`의 두 테스트, 결정 0734·0735, #181) |
| 정상 | R15: 회차 고르기는 API 순서대로 '{제목} · {HH:mm} · {장소}' 버튼을 두고 없으면 '오늘 입장할 회차가 없습니다.'를 보이며, 고른 회차가 목록에 없으면 NOT_FOUND 문구와 '회차 바꾸기'만 보인다 | 프론트 | 작성(`frontend/src/pages/staff/StaffPerformancesPage.test.tsx`, `frontend/src/pages/staff/CheckInPage.test.tsx`) |
| 정상 | R15: 관객이 입장 처리 시험 회차(6.9, 자정 근처면 기다림)를 예매하고 예매 상세의 QR 코드를 보인 뒤, 직원이 로그인해 그 회차를 고르고 입장 처리하면 '입장 완료', 같은 표를 다시 하면 '이미 입장한 표입니다', 관객 상세는 입장 완료와 막힌 버튼을 보인다(시나리오 16) | E2E | 작성(`e2e/tests/check-in.spec.ts`의 R15 테스트, 카메라는 가짜 카메라에 관객 화면의 QR 코드 그림, 결정 0731) |

- 되돌림 확인 계획: 입장 시간 비교의 경계를 바꾸면(0시 포함 여부) 경계 테스트가, 판정 순서를 바꾸면 순서 테스트가, 잠근 뒤 다시 읽지 않으면 동시 입장 처리·선물 겹침 테스트가,
  지난 입장 코드를 찾지 않으면 TICKET_REPLACED 테스트가, 맡은 공연장을 보지 않으면 404 테스트가 실패해야 한다.
- 되돌림 확인(백엔드·k6, #175, 2026-12-07). 하나씩 바꾸고 원래대로 돌린 뒤 모두 통과했다.
  - 입장 가능 시간을 1ms 늦게 판정(0시를 전날로): 단위 테스트 3개(`CheckInWindowTest`)와 통합 경계 테스트 3개가 실패.
  - 판정 순서에서 취소와 다른 회차를 바꿈, 입장 시간 판정을 표 찾기 뒤로 옮김: 둘 다 판정 순서 테스트가 실패.
  - 예매 행을 잠그지 않고 읽음: 같은 표 동시 입장 처리(반복 0에서 200이 10건)와 취소·나눠 선물 겹침 테스트 3개가 실패(`CheckInConcurrencyTest`). k6 R15는 3라운드 모두 실패(200이 8·3·4건).
  - 지난 입장 코드를 찾지 않음: TICKET_REPLACED 테스트 2개와 판정 순서 테스트가 404로 실패. 맡은 공연장을 보지 않음: 404 테스트와 판정 순서 테스트가 실패.
  - 입장 기록을 남기지 않음: 기록·이미 입장·예매번호 테스트 등 5개가 실패. k6 R15는 3라운드 모두 200×10으로 실패.
  - 입장한 예매의 취소·선물 거절(서비스의 검사)을 뺌: `CheckedInReservationApiTest`의 해당 테스트 2개씩이 실패(예매 엔티티의 검사가 남아 500, 순서 테스트는 다른 code).
  - 직원도 줄 서기·선점·결제를 지나게 함: `StaffAuthorizationApiTest` 4개가 실패(Redis가 멈춘 503, 결제의 404 등).
- 되돌림 확인(프론트, #176, 2026-12-07, 결정 0721의 다섯 망가뜨리기와 규칙 되돌리기). 하나씩 바꾸고 원래대로 돌린 뒤 모두 통과했다.
  - 결과가 떠 있어도 읽기를 멈추지 않음: `CheckInPage.test.tsx` 5개가 실패. '다음 표 찍기'에 다시 읽지 않음: 4개가 실패. 떠날 때 카메라 트랙을 멈추지 않음: 29개가 실패(lifecycle의 카메라 남음 검사 포함).
  - 입장 코드 모양 검사를 뺌: 직원 화면 테스트 7개가 실패. 요청 중에도 '다음 표 찍기'를 누를 수 있게 함: 1개가 실패.
  - 입장한 예매에도 QR 코드를 그림: `ReservationDetailPage.test.tsx` 5개, 입장한 예매도 취소할 수 있게 함: 4개, 선물할 수 있게 함: 4개가 실패.
  - 직원도 좌석 선택 화면에서 줄을 섬: `SeatSelectPage.staff.test.tsx` 2개가 실패.
  - 리뷰 뒤 고친 것(#176): 입장 완료 뒤 칸을 비우지 않음 1개, 거절 뒤 전체 선택하지 않음 2개, 카메라 끊김(ended)을 듣지 않음 1개, 안내를 글과 함께 새 알림 영역으로 붙임 1개,
    입장한 예매에도 선물 창을 둠 2개(`ReservationDetailPage.test.tsx`), 캔버스 컨텍스트를 자주 읽는 용도로 만들지 않음·매번 크기를 넣음 각 1개(`qrReader.test.ts`)가 실패.
- 되돌림 확인('다음 표 찍기' 뒤 초점, #181, 2026-12-08). 하나씩 바꾸고 원래대로 돌린 뒤 모두 통과했다.
  - 고치기 전 화면(늘 예매번호 칸): `CheckInPage.test.tsx` 5개, E2E `check-in.spec.ts` 2개가 실패.
  - 카메라 화면의 `tabIndex={-1}`만 뺌(초점을 받지 못함): 4개가 실패. 결과가 사라지기 전에 초점을 옮김: 2개(결과가 사라진 뒤에 옮기는지 보는 테스트)가 실패.
  - 리뷰 1차 뒤: 카메라 화면의 이름을 '카메라'로 바꿈: 단위 1개가 이름 확인에서 실패, E2E 2개도 이름 확인에서 실패(카메라를 켜는 도우미의 이름 찾기만 잠시 태그로 바꿔 확인).
    카메라 화면의 초점 테두리 규칙을 뺌: E2E R14 테스트가 Enter로 누른 뒤의 테두리 확인에서 실패(outline-style solid).

## 규칙 밖 명세 동작

R1~R15에 직접 속하지 않지만 명세에 정한 동작이다. 테스트 이름에 규칙 번호를 붙이지 않는다.

| 동작 | 테스트 | 계층 | 상태 |
|---|---|---|---|
| 로그인(6.1) | 로그인에 성공하면 200과 accessToken, expiresIn 3600, 그 계정의 nickname을 주고, 토큰의 sub는 사용자 id, exp는 발급 시각 + 1시간이다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/api/LoginApiTest.java`) |
| 로그인(6.1) | 없는 아이디와 틀린 비밀번호는 모두 401 INVALID_CREDENTIALS다(설명도 같다) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/api/LoginApiTest.java`) |
| 로그인(6.1) | 아이디 대소문자나 앞뒤 공백이 다르면 다른 아이디로 보고, 비밀번호가 BCrypt 한도(72바이트)를 넘어도(한글 30자 = 90바이트 포함) 500이 아니라 401 INVALID_CREDENTIALS다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/api/LoginApiTest.java`) |
| 로그인(6.1) | 아이디나 비밀번호가 없거나 비었거나 공백뿐이면, 또는 본문이 없거나 JSON이 아니면 400 INVALID_INPUT이다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/api/LoginApiTest.java`) |
| 로그인(6.1, #137) | 아이디나 비밀번호가 JSON 문자열이 아니면(숫자, 불리언, 배열, 객체) 아이디가 있든 없든 문자열로 바꿔 비교하지 않고 400 INVALID_INPUT이다(바꿔 받으면 로그인에 성공하는 값 포함) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/api/LoginApiTest.java`) |
| 회원가입(6.11) | 아이디는 영문 소문자로 시작하고 영문 소문자·숫자·-·_로 4자(최소)~20자(최대)면 받고, 3자·21자이거나 대문자·공백·그 밖의 문자가 있거나 첫 글자가 영문 소문자가 아니면 거절한다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/auth/domain/NewAccountTest.java`) |
| 회원가입(6.11) | 비밀번호는 공백을 뺀 ASCII 출력 문자로 8자(최소)~64자(최대)면 받고 조합은 보지 않으며, 7자·65자이거나 공백·한글·ASCII 밖 문자·제어 문자가 있으면 거절한다. 아이디와 같은 비밀번호는 거절한다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/auth/domain/NewAccountTest.java`) |
| 회원가입(6.11) | 닉네임은 완성형 한글·영문 대소문자·숫자로 2자(최소)~10자(최대)면 받고 대소문자는 그대로 두며, 1자·11자이거나 공백·자음이나 모음만 있는 글자·특수문자가 있으면 거절한다. 글자 수는 NFC로 바꾼 뒤 센다. 항목이 없으면 거절한다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/auth/domain/NewAccountTest.java`) |
| 회원가입(6.11) | 가입하면 201과 로그인 응답과 같은 모양(accessToken, expiresIn 3600, nickname)을 주고, 계정은 해시한 비밀번호와 닉네임으로 생긴다(토큰의 sub는 새 사용자 id) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/api/SignupApiTest.java`) |
| 회원가입(6.11, R6) | 가입 응답으로 받은 토큰으로 곧바로 인증이 필요한 API(내 예매)를 부를 수 있고, 가입한 계정으로 로그인하면 응답에 입력한 대소문자 그대로의 닉네임이 있다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/api/SignupApiTest.java`) |
| 회원가입(6.11) | 규칙의 경계값(아이디 4·20자, 비밀번호 8·64자, 닉네임 2·10자)은 201이고, 규칙에 맞지 않는 값·항목 없음·null·문자열이 아닌 값·깨진 JSON은 400 INVALID_INPUT이며 계정이 생기지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/api/SignupApiTest.java`) |
| 회원가입(6.11) | 입력 검증(400)이 중복 검사(409)보다 먼저다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/api/SignupApiTest.java`) |
| 회원가입(6.11, #137) | 항목이 JSON 문자열이 아니면(세 항목마다 숫자, 불리언, 배열, 객체) 문자열로 바꿔 받지 않고 400 INVALID_INPUT이며 계정이 생기지 않는다(바꿔 받으면 규칙을 통과하는 값 포함) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/api/SignupApiTest.java`) |
| 요청 본문 문자열(6.1·6.11·6.15, #137) | 본 코드의 모든 컨트롤러에서 요청 본문 record의 String 항목은 StrictStringDeserializer로 읽는다(지금의 여섯 항목을 모두 찾는지도 본다, 결정 0541) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/common/api/RequestBodyStringFieldsTest.java`) |
| 사용자 스키마(2.1) | 아이디는 DB에서 유일하고, 닉네임이 다르면 넣을 수 있으며 대소문자 그대로 남고, 10자까지 저장된다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/domain/UserSchemaTest.java`) |
| 공연(6.2, 6.3) | 공연 목록은 시작 시각 오름차순(같으면 id 순)이고, 없는 공연의 상세는 404 NOT_FOUND다(0·음수, `-0`·`+0`·`00`, long 범위 끝 포함) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/PerformanceApiTest.java`) |
| 공연(6.2) | 공연이 없으면 공연 목록은 빈 목록이다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/PerformanceApiTest.java`) |
| 공연(5, 6.2) | 공연 목록 항목은 PerformanceSummary(id, title, venue, startsAt, price, posterUrl)이고 venue는 공연장 이름, posterUrl은 포스터의 같은 출처 경로다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/PerformanceApiTest.java`) |
| 공연(5, 6.3) | 공연 상세는 PerformanceSummary(posterUrl 포함)에 seats를 더하고, 좌석은 id·row·number·gridRow·gridColumn·status다. 좌석은 row, number 오름차순(number는 숫자 순)이고 그 공연의 좌석만 나온다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/PerformanceApiTest.java`) |
| 공연(5, 6.2, 6.3) | 포스터가 없는 공연은 공연 목록과 공연 상세에서 posterUrl이 null이다(항목은 빠지지 않는다) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/PerformanceApiTest.java`) |
| 공연(5, 6.2, 6.3) | 공연 목록·상세의 title·posterUrl은 그 공연이 가리키는 작품의 제목·포스터이고, 같은 작품의 회차는 같은 값이다(#96) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/PerformanceApiTest.java`) |
| 작품별 공연 목록(5, 6.12) | WorkSummary는 id·title·posterUrl·performances, WorkPerformance는 id·startsAt·venue(공연장 이름)·price·remainingSeats·totalSeats이고(#126), 포스터가 없는 작품은 posterUrl이 null이다(항목은 빠지지 않는다) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/WorkApiTest.java`) |
| 작품별 공연 목록(6.12) | 한 작품의 회차는 공연장·가격이 달라도 한 작품에 모이고 회차마다 그 공연장·가격을 준다. 회차는 시작 시각 오름차순, 같으면 id 오름차순이다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/WorkApiTest.java`) |
| 작품별 공연 목록(6.12) | 작품은 첫 회차의 시작 시각 오름차순이고, 같으면 작품 id 오름차순이다(먼저 넣은 회차나 회차 id 순서가 아니다). 회차가 없으면 빈 목록이다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/WorkApiTest.java`) |
| 작품별 공연 목록(5, 6.12) | WorkPerformance에 remainingSeats(남은 좌석 수)·totalSeats(전체 좌석 수)가 있다(#126) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/WorkRemainingSeatsApiTest.java`) |
| 작품별 공연 목록(6.12) | 해제한 선점의 좌석은 남은 좌석 수에 다시 든다(#126) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/WorkRemainingSeatsApiTest.java`) |
| 작품별 공연 목록(6.12) | 남은·전체 좌석 수는 회차마다 그 회차의 좌석만 센다(같은 작품의 다른 회차, 다른 작품의 회차). 좌석이 없는 회차는 0/0이다(#126) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/WorkRemainingSeatsApiTest.java`) |
| 작품별 공연 목록(6.12) | 남은 좌석 수를 더해도 다른 API(공연 목록 6.2, 공연 상세 6.3 등)의 응답 모양은 그대로다(기존 모양 테스트가 항목 수까지 본다, #126) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/PerformanceApiTest.java` 등) |
| 작품 스키마(2.1) | 작품 제목은 작품마다 다르고 빈 값·공백 문자뿐인 값(탭 포함)은 DB가 막는다. 포스터 주소는 같은 출처의 경로만 받고 없어도 된다. 공연은 있는 작품만 가리키고, 공연이 가리키는 작품은 지울 수 없다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/domain/WorkSchemaTest.java`) |
| 공연 스키마(2.1, 5) | 포스터 주소는 같은 출처의 경로면 저장되고, 다른 출처(`https://`, `//`, `/\`)·상대 경로·빈 값·공백·쿼리는 DB가 막으며, 없어도(NULL) 저장된다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/domain/PerformanceSchemaTest.java`) |
| 공연(6.3) | 좌석 status는 API 상태다: AVAILABLE·SOLD는 저장 상태 그대로이고 HELD는 실제 선점으로 만든다. 선점 전 단계(#35)의 저장 상태 테스트를 지우지 않고 R3 행('공연 상세는 만료 시각 1초 전까지 HELD, 만료 시각부터 AVAILABLE')의 테스트로 바꿨다(#41) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/PerformanceApiTest.java`) |
| 공연(6.3) | performanceId가 정수가 아니면(long 범위 밖 포함) 400 INVALID_INPUT이다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/PerformanceApiTest.java`) |
| 공연(6.3) | performanceId가 ASCII 10진 정수 표기가 아니면(공백, 16진수 `0x`·`0X`·`#`, ASCII가 아닌 숫자) 있는 공연을 가리키는 값이라도 400 INVALID_INPUT이다(결정 0090) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/PerformanceApiTest.java`) |
| 공연(6.3) | performanceId에 + 부호나 앞자리 0이 있어도(`+{id}`, `0{id}`, `00{id}`, `+0{id}`) 그 공연의 상세다(200, 결정 0090) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/api/PerformanceApiTest.java`) |
| 좌석(2.1) | 같은 공연에서 (row, number)와 (gridRow, gridColumn)은 겹치지 않고(다른 공연은 겹쳐도 됨), 공연장 배치도 같은 공연장 안에서 같다. 번호와 위치는 1 이상, row는 빈 문자열이 아니고, 저장 상태는 AVAILABLE·HELD·SOLD만이다. 저장 상태가 HELD인 좌석에만 holdId가 있고, holdId는 있는 선점만 가리킨다(DB 제약) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/domain/SeatSchemaTest.java`) |
| 좌석(5) | 좌석 row는 코드 포인트 순서로 비교한다(보충 문자는 String.compareTo와 달리 BMP의 마지막 글자들보다 뒤). 자바 비교(선점 응답의 정렬)만 본다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/performance/domain/SeatOrderTest.java`) |
| 좌석(5) | 공연 상세(DB 정렬)와 선점 응답(자바 정렬)의 좌석은 row 코드 포인트 순서이고 서로 같다(대소문자가 섞인 row `a`·`B`, U+FFFD와 보충 문자). V2의 `COLLATE "C"`를 빼면 실패한다(#45에서 확인) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/SeatListOrderTest.java`) |
| 선점(2.1) | 선점 저장 상태는 ACTIVE·RELEASED·PAID만이다(만료는 저장하지 않는다, DB 제약) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/domain/HoldSchemaTest.java`) |
| 선점(2.1, 2.2) | 선점은 서로 다른 좌석 1~4석의 묶음으로만 만들고, 해제·결제된 선점은 만료 시각 전이라도 유효하지 않다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/hold/domain/HoldTest.java`) |
| 선점(2.1) | 좌석 id에 null이 있으면 선점을 만들지 않는다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/hold/domain/HoldTest.java`) |
| 선점(2.3) | 선점을 해제하면 저장 상태가 RELEASED가 되어 만료 시각 전이라도 유효하지 않고, ACTIVE가 아닌 선점(해제·결제됨)은 해제할 수 없다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/hold/domain/HoldTest.java`) |
| 좌석(2.3) | 선점이 잡은 좌석을 해제하면 AVAILABLE이 되고 holdId를 비우며, HELD가 아닌 좌석은 해제할 수 없다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/performance/domain/SeatTest.java`) |
| 좌석(2.3) | 결제가 승인되면 선점이 잡은 좌석은 SOLD가 되고 holdId를 비우며, 결제하는 선점이 잡지 않은 좌석(다른 선점의 좌석, AVAILABLE, 이미 SOLD)은 팔 수 없다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/performance/domain/SeatTest.java`) |
| 선점(2.3, 6.7) | 결제하면 저장 상태가 PAID가 되어 만료 시각 전이라도 유효하지 않고, ACTIVE가 아닌 선점은 결제할 수 없다. 조회·해제·결제할 수 있는 선점은 요청한 사용자의 ACTIVE 선점이다. 결제 금액은 가격 × 좌석 수다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/hold/domain/HoldTest.java`) |
| 선점(6.4) | 선점에 성공하면 201 Hold다: status ACTIVE, performance는 PerformanceSummary(posterUrl 포함), seats는 row·number 오름차순의 SeatRef, amount는 가격 × 좌석 수, expiresAt은 요청 시각 + 5분 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldApiTest.java`) |
| 선점(6.4) | 없는 공연이나 그 공연에 없는 좌석으로 선점하면 404 NOT_FOUND이고 아무 좌석도 선점되지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldApiTest.java`) |
| 선점(6.4) | performanceId·seatIds가 없거나, 비었거나, 양수가 아니거나, 정수가 아니거나(소수·숫자 문자열, 결정 0072), seatIds에 중복이 있으면 400 INVALID_INPUT이고 아무 좌석도 선점되지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldApiTest.java`) |
| 선점(6.4) | 선점 오류는 6.4 표의 순서로 처음 걸린 하나만 돌려준다(401 → 400 → 404 → 409 HOLD_LIMIT_EXCEEDED → 409 SEAT_ALREADY_HELD) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldApiTest.java`) |
| 선점(6.4) | seatIds가 아주 많아도(7만 개) 500이 아니라 표의 오류로 끝난다(없는 좌석이 있으면 404 NOT_FOUND) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldApiTest.java`) |
| 선점(6.4) | 토큰의 사용자가 DB에 없으면 따로 처리하지 않아 500 INTERNAL_ERROR이고 아무 좌석도 선점되지 않는다(결정 0071) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldApiTest.java`) |
| 선점 조회(5, 6.5) | 내 선점의 조회는 200 Hold다: 모양은 선점 생성 응답과 같고, seats는 row·number 오름차순의 SeatRef, amount는 가격 × 좌석 수, expiresAt은 만든 시각 + 5분(조회 시각이 아님) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldQueryAndReleaseApiTest.java`) |
| 선점 조회(6.5) | 만료된 선점의 조회는 seats와 amount가 만든 때의 묶음이다(만료 뒤 다른 사용자가 새로 선점한 좌석 포함, 결정 0070) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldQueryAndReleaseApiTest.java`) |
| 선점 조회(6.5) | 다른 사용자의 선점, 해제된 선점, 없는 선점(0·음수 포함)은 404 NOT_FOUND다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldQueryAndReleaseApiTest.java`) |
| 선점 조회(6.5) | 결제된 선점의 조회는 404 NOT_FOUND다(만료 시각 전에도, 실제 결제로 만듦) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldQueryAndReleaseApiTest.java`) |
| 선점 조회(6.5) | 선점 조회 오류는 6.5 표의 순서로 처음 걸린 하나만 돌려준다(401 → 400 → 404) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldQueryAndReleaseApiTest.java`) |
| 선점 조회·해제(6.5, 6.6) | holdId가 정수가 아니면(문자, 소수, long 범위 밖, 공백·16진수·ASCII가 아닌 숫자) 내 선점을 가리키는 값이라도 400 INVALID_INPUT이고, 해제는 선점을 그대로 둔다(결정 0090) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldQueryAndReleaseApiTest.java`) |
| 선점 해제(6.6) | 내 선점을 해제하면 204이고 선점은 RELEASED, 그 좌석은 AVAILABLE이 된다(다른 선점의 좌석은 그대로). 해제한 뒤에는 그 선점의 조회와 해제가 모두 404 NOT_FOUND다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldQueryAndReleaseApiTest.java`) |
| 선점 해제(6.6) | 만료된 내 선점의 해제는 204이고, 다른 사용자의 선점(만료된 것 포함)과 이미 해제된 선점, 없는 선점(0·음수 포함)은 404 NOT_FOUND이며 선점과 좌석은 그대로다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldQueryAndReleaseApiTest.java`) |
| 선점 해제(6.6) | 이미 결제된 선점의 해제는 404 NOT_FOUND이고 좌석은 SOLD 그대로다(만료 시각 전에도, 실제 결제로 만듦) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldQueryAndReleaseApiTest.java`) |
| 선점 해제(6.6) | 선점 해제 오류는 6.6 표의 순서로 처음 걸린 하나만 돌려준다(401 → 400 → 404) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/api/HoldQueryAndReleaseApiTest.java`) |
| 선점 해제(2.4) | 같은 선점에 해제 요청 5개가 동시에 오면 하나만 204이고 나머지는 404 NOT_FOUND다(선점은 RELEASED, 좌석은 AVAILABLE, 20회 반복). 선점 행 잠금을 빼면 실패한다(#51에서 확인) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/hold/HoldConcurrencyTest.java`) |
| 선점 해제(2.4) | 만료된 선점의 해제와 다른 사용자의 같은 좌석 선점이 동시에 와도 둘 다 성공하고, 새 선점의 좌석은 풀리지 않으며 교착 상태로 500이 나지 않는다(50회 반복, 해제를 0~10ms 늦게 보내 순서를 섞음, 결정 0121) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/hold/HoldConcurrencyTest.java`) |
| 결제(6.7) | 결제가 승인되면 201 { paymentId, amount, reservation }이고 선점은 PAID, 좌석은 SOLD(holdId 없음)가 되며 예매와 결제 SUCCEEDED가 생긴다. 금액은 가격 × 좌석 수다 | 백엔드 단위, 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/hold/domain/HoldTest.java`, `backend/src/test/java/com/curtaincall/performance/domain/SeatTest.java`, `backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmApiTest.java`) |
| 결제(6.7) | 결제 승인이 승인되면 공연 상세에서 그 좌석은 SOLD다(만료 시각이 지나도) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmApiTest.java`) |
| 결제(6.7) | 토스가 승인을 거절하면 402 PAYMENT_FAILED이고 예매가 생기지 않으며, 선점·좌석·만료 시각은 그대로이고 그 주문은 FAILED(예매 없음)로 남는다. 다시 결제하려면 결제 준비부터 한다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmApiTest.java`) |
| 결제(6.7) | 다른 주문으로 이미 결제된 선점·해제된 선점의 주문을 승인하면 404 NOT_FOUND이고 토스를 부르지 않으며 그 주문에 응답을 저장한다(예매는 하나) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmApiTest.java`) |
| 결제(6.7) | 다른 사용자의 선점, 해제된 선점, 없는 선점과 결제된 선점으로 결제를 준비하면 404 NOT_FOUND이고 결제 행을 만들지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentPrepareApiTest.java`) |
| 결제(6.7) | holdId가 없거나, 양수가 아니거나, JSON 정수가 아니면(소수·지수 표기·문자열·배열·long 범위 밖, 결정 0072) 결제 준비는 400 INVALID_INPUT이고 결제 행을 만들지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentPrepareApiTest.java`) |
| 결제(6.7) | 결제 준비 오류는 6.7 표의 순서로 처음 걸린 하나만 돌려준다(401 → 400 → 404 → 409 HOLD_EXPIRED. 승인의 순서는 '결제 승인' 행) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentPrepareApiTest.java`) |
| 결제(6.7) | 토큰의 사용자가 DB에 없으면 그 사용자의 주문이 없으므로 승인은 404 NOT_FOUND이고 토스를 부르지 않는다(#147 전에는 멱등 기록의 외래 키로 500, 결정 0071) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmApiTest.java`) |
| 결제(2.4) | 한 선점의 두 주문을 동시에 승인하면 하나만 201이고 나머지는 404 NOT_FOUND이며 예매는 하나다(5회 반복) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/payment/PaymentConcurrencyTest.java`) |
| 결제(2.4) | 같은 선점에 결제와 해제가 동시에 오면 하나씩 처리된다. 결제가 먼저 승인되면 해제는 404 NOT_FOUND, 토스가 먼저 거절하면 해제는 204다 | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/payment/PaymentConcurrencyTest.java`) |
| 결제(2.4) | 결제와 다른 사용자의 같은 좌석 선점(반대 순서)이 동시에 와도 결제는 201, 선점은 409 SEAT_ALREADY_HELD이고 교착 상태로 500이 나지 않는다(50회 반복, 결제를 0~10ms 늦게 보내 순서를 섞음, 결정 0143) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/payment/PaymentConcurrencyTest.java`) |
| 내 예매(6.8) | 내 예매만 최신순(reservedAt 내림차순, 같으면 id 내림차순)으로 돌려준다(다른 사용자의 예매, 거절된 결제, 해제한 선점 제외) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationApiTest.java`) |
| 내 예매(5, 6.8) | 내 예매의 모양은 MyReservation이다: performance는 PerformanceSummary(posterUrl 포함), seats는 row·number 오름차순의 SeatRef, amount, reservedAt, giftedBy(선물받은 예매가 아니면 null이고 항목은 늘 있다, #110). 결제 응답(Reservation)에는 giftedBy가 없다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationApiTest.java`) |
| 내 예매(6.8) | 예매가 없으면 []다(유효한 선점만 있어도 예매가 아니다) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationApiTest.java`) |
| 내 예매(6.8) | 취소한 예매는 내 예매에서 빠지고, 남은 예매의 순서·모양(MyReservation)은 그대로다(#102) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationApiTest.java`) |
| 내 예매(5, 6.8) | 내 예매의 항목은 MyReservation이다: Reservation의 항목 + giftedBy(선물받은 예매면 보낸 사람의 닉네임, 아니면 null이고 항목은 늘 있음). 결제 응답(Reservation)에는 giftedBy가 없다(#110) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationApiTest.java`) |
| 내 예매(6.8) | 선물받은 예매도 결제한 시각(reservedAt) 순서로 다른 예매 사이에 놓인다(선물한 시각이 아니다, #110) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationApiTest.java`) |
| 예매 상세(5, 6.14) | 예매 상세의 모양은 ReservationDetail이다: 예매번호, PerformanceSummary(posterUrl 포함), row·number 오름차순의 SeatRef, amount, reservedAt, cancellation, 그 공연의 모든 좌석 위치(seatMap, 상태 없음, 좌석 순서)(#102) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationDetailApiTest.java`) |
| 예매 상세(6.14) | 없는 예매·다른 사용자의 예매·취소한 예매의 상세는 404 NOT_FOUND이고, reservationId가 정수가 아니면 400 INVALID_INPUT이다(#102) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationDetailApiTest.java`) |
| 예매 상세(5, 6.14) | 예매 상세의 giftedBy는 선물받은 예매면 보낸 사람의 닉네임, 아니면 null이다(#110) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationDetailApiTest.java`) |
| 좌석 알림(6.16, #118) | 연결하면 200, `Content-Type: text/event-stream`이고 바로 `: connected` 주석 줄을, 그 뒤 15초마다 `: ping`을 보낸다. 이벤트에 id가 없고 `Last-Event-ID` 헤더는 쓰지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/seatevent/api/SeatEventApiTest.java`) |
| 좌석 알림(6.16, #118) | performanceId가 정수가 아니면 400 INVALID_INPUT, 없는 공연(0, 음수 포함)은 404 NOT_FOUND이고, `Accept: text/event-stream`으로 요청해도 ProblemDetail(code)로 응답한다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/seatevent/api/SeatEventApiTest.java`) |
| 좌석 알림(6.16, #118) | 연결 수가 한도면 새 연결은 503 CONNECTION_LIMIT_EXCEEDED이고 이미 있는 연결은 알림을 계속 받으며, 연결이 닫히면(화면이 닫혀 쓰기가 실패한 연결 포함) 다시 연결할 수 있다(한도는 설정으로 작게) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/seatevent/api/SeatEventApiTest.java`) |
| 좌석 알림(6.16, #118) | 연결은 비동기 요청의 시간 제한으로 끊기지 않는다(시간 제한보다 오래 연 뒤에도 알림이 온다) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/seatevent/api/SeatEventApiTest.java`) |
| 좌석 알림(6.16, #120) | E2E 데이터 초기화(6.9)는 열린 좌석 알림 연결을 모두 닫고 공연별 상태를 지운다(초기화 뒤 같은 id로 다시 만든 공연에 이전 공연의 상태가 남지 않게) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/testsupport/TestDataResetApiTest.java`) |
| 좌석 알림(6.16, #120) | 요청 스레드가 연결 등록을 기다리다 시간 초과로 끝나면 뒤늦게 끝난 등록은 빼서 연결 수 한도를 차지하지 않는다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/seatevent/application/SeatEventLoopTest.java`) |
| 좌석 알림(6.16, #120) | SSE 덩어리는 명세의 예와 같은 글자다(`: connected`, `: ping`, `event: seats`·`data: {"seats":[{"id":..,"status":".."}]}`, `event: started`·`data: {}`, 끝에 빈 줄) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/seatevent/application/SeatEventFramesTest.java`) |
| 좌석 알림(6.16, #120) | 주석 줄은 연결한 뒤 14.999초에는 없고 15초마다 가며 알림의 1초 규칙에 세지 않는다. 주석 줄이나 알림 쓰기가 실패한 연결은 빼고 수에서 빼며, 한도(다른 공연 포함)에 닿으면 503이고 하나가 닫히면 다시 연결되며, 서버가 멈출 때 모든 연결을 닫는다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/seatevent/application/SeatEventHubTest.java`) |
| 예매 스키마(2.1, #110) | 선물한 예매만 보낸 사람과 선물한 시각을 함께 갖고, 선물하지 않은 예매는 둘 다 없다. 보낸 사람은 지금 주인과 다르고 있는 사용자다(결정 0410). 배포 서버에 이미 있는 예매(취소한 예매 포함)는 새 마이그레이션 뒤에도 선물하지 않은 예매로 그대로다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/domain/ReservationSchemaTest.java`, `backend/src/test/java/com/curtaincall/ProdMigrationOrderTest.java`) |
| 예매번호(2.1) | 예매번호는 `YYYY-MMDD-NNNN-NNNN`이고 앞 8자리는 reservedAt의 한국 날짜다(한국 날짜가 바뀌는 15:00Z 1초 전과 그 시각, #102) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/reservation/domain/ReservationNumberTest.java`) |
| 예매번호(2.1) | 예매번호는 DB에서 유일하고(취소한 예매 포함), 예매번호가 생기기 전에 만든 예매에도 마이그레이션이 같은 형식의 서로 다른 번호를 채운다(#102) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/domain/ReservationSchemaTest.java`, `backend/src/test/java/com/curtaincall/ProdMigrationOrderTest.java`) |
| 예매 스키마(2.1) | 좌석 하나는 취소하지 않은 예매 하나에만 들어간다(DB 제약). 취소한 예매의 좌석은 새 예매에 들어갈 수 있다(#102) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/domain/ReservationSchemaTest.java`) |
| 예매번호(2.1) | 결제로 만든 예매의 예매번호는 예매한 한국 날짜로 시작하고(15:00Z 1초 전과 그 시각) 예매마다 다르며, 결제 응답·내 예매(Reservation)에는 넣지 않는다(#104) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationDetailApiTest.java`) |
| 예매번호(2.1) | 뒤 8자리는 0으로 채운 8자리 숫자다. 뽑은 번호가 이미 쓰였으면 다시 뽑고, 10번을 뽑아도 모두 쓰였으면 예외다(결정 0371, #104) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/reservation/domain/ReservationNumberTest.java`) |
| 예매 스키마(2.1, 2.3) | 예매번호는 YYYY-MMDD-NNNN-NNNN 형식만, 예매 상태는 CONFIRMED·CANCELED만 쓸 수 있고, 취소 시각은 CANCELED일 때만 있으며, 환불한 결제(REFUNDED)는 예매가 있어야 한다(#104) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/domain/ReservationSchemaTest.java`) |
| 예매·결제(2.1) | 한 선점으로 예매는 하나, 한 좌석은 예매 하나에만 들어가고, 결제는 SUCCEEDED일 때만 예매가 있으며 상태는 SUCCEEDED·FAILED만이다(DB 제약, 결정 0140. 토스 결제의 READY·CLOSED는 '결제(주문) 스키마' 행) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/domain/ReservationSchemaTest.java`) |
| 결제(주문) 스키마(2.1, 6.7.1, #147) | 결제 상태는 READY·SUCCEEDED·FAILED·CLOSED·REFUNDED이고 READY·CLOSED는 주문 번호가 있는 토스 주문만, 결제 키·승인 시각은 승인된 토스 결제에만, 저장한 응답(요청의 결제 키·금액, 상태, 본문)은 함께 있고 201·402·404·409만 토스 주문에만 있으며 승인·거절·환불된 토스 결제에는 꼭 있다. 주문 정리용 부분 인덱스가 있다(DB 제약, 결정 0580. 토스 전의 멱등 기록 표는 되돌리기 호환으로만 남아 코드가 쓰지 않는다) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/domain/TossPaymentSchemaTest.java`) |
| 예매(2.3) | 예매는 결제된 선점으로만 만들고, 선점의 사용자·공연·좌석 묶음과 금액·예매 시각을 가진다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/reservation/domain/ReservationTest.java`) |
| 오류 형식(3.1) | 오류 응답은 ProblemDetail에 code가 있고, 500 응답에 스택 트레이스가 없다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/common/api/ErrorResponseTest.java`) |
| 오류 형식(3.1) | 잘못된 JSON, 형식이 틀린 경로·쿼리 값, 필수 쿼리 값 없음, 검증 실패(본문 필드, 쿼리 값, `@Validated` 빈), 지원하지 않는 메서드(405)·`Content-Type`(415)은 400 INVALID_INPUT이고, 없는 경로는 404 NOT_FOUND다(MVC 안의 오류 변환. 서블릿 필터를 끈 MockMvc) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/common/api/ErrorResponseTest.java`) |
| 오류 형식(3.1) | 어느 경로든 long 경로 값은 ASCII 10진 정수 표기만 받는다: 공백·16진수·ASCII가 아닌 숫자는 400 INVALID_INPUT, + 부호나 앞자리 0은 그 수다(공연 상세와 관계없는 시험용 경로. 이후의 holdId도 같은 규칙, 결정 0090·0091) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/common/api/ErrorResponseTest.java`) |
| 오류 형식(3.1) | 경로·쿼리의 long 값 해석: ASCII 10진 정수 표기이고 long 범위 안이면 그 수(`+2`·`02`는 2), 공백·16진수·ASCII가 아닌 숫자·범위 밖은 실패, 빈 문자열은 Long이면 값 없음이고 long이면 실패 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/common/api/StrictLongEditorTest.java`) |
| 오류 형식(3.1) | `ApiException`으로 알린 오류는 그 코드의 상태·code·설명으로 응답하고, 코드를 정하지 않은 상태 예외(`ResponseStatusException`)는 500 INTERNAL_ERROR다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/common/api/ErrorResponseTest.java`) |
| 오류 형식(3.1) | 오류 코드와 상태는 루트 `CLAUDE.md`의 오류 코드 표와 같다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/common/api/ErrorCodeTest.java`) |
| 오류 형식(3.1) | 공개 API에 잘못된 토큰을 붙이면 401 AUTH_REQUIRED이고, 토큰 검사를 지난 공개 경로에서도 지원하지 않는 메서드는 400 INVALID_INPUT, 없는 경로는 404 NOT_FOUND다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/AuthenticationTest.java`) |
| 오류 형식(3.1) | MVC 밖 오류도 ProblemDetail과 code다: 공개 경로의 잘못된 쿼리·경로 퍼센트 인코딩, Tomcat이 거부한 인코딩된 슬래시, Spring Security 방화벽이 거부한 경로(세미콜론, 인코딩된 %, 이중 슬래시), 폼 본문은 400 INVALID_INPUT(401이나 500이 아님), 서블릿 필터의 예외는 500 INTERNAL_ERROR(예외 내용 없음). 비공개 경로는 토큰 검사(401)가 먼저이고, /error를 직접 부르면 토큰 없이 401이다(실제 서버) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/common/api/ErrorPageTest.java`) |
| 오류 형식(3.1) | Tomcat이 거부한 잘못된 요청(지원하지 않는 HTTP 버전 505, Transfer-Encoding 501, Expect 417)은 500이 아니라 400 INVALID_INPUT이고, Tomcat이 거부한 요청의 본문은 공통 처리기의 본문과 필드가 같다(실제 서버) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/common/api/ErrorPageTest.java`) |
| 오류 형식(3.1) | 코드 없이 상태만 정해진 오류의 code: 앱 안(MVC 예외, /error)은 입력 오류 상태만 INVALID_INPUT, Tomcat이 앱에 넘기기 전에 거부한 요청은 4xx와 501·505가 INVALID_INPUT, 404는 NOT_FOUND, 그 밖은 INTERNAL_ERROR | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/common/api/ErrorCodeStatusMappingTest.java`) |
| E2E 지원(6.9, #173) | POST /api/test-support/check-in-performance는 e2e 프로필에서 토큰 없이 오늘(한국 날짜) 23:59 회차를 id가 가장 작은 공연장에 만들어 200 PerformanceSummary를 주고(좌석 모두 AVAILABLE, 작품·가격은 공연 주기 생성과 같음), 다시 부르면 같은 회차를 주며, 한국 날짜가 UTC 날짜와 다른 시각(한국 0시 5분)에도 한국 날짜로 만든다. 초기화는 이 회차를 만들지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/testsupport/CheckInTrialApiTest.java`) |
| E2E 지원(6.9, #173) | e2e가 아닌 프로필(local, test, prod)에서 POST /api/test-support/check-in-performance는 등록되지 않아 토큰 없이 401 AUTH_REQUIRED, 유효한 토큰이면 404 NOT_FOUND다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/testsupport/TestDataResetRegistrationTest.java`, `backend/src/test/java/com/curtaincall/ProdProfileTest.java`) |
| E2E 지원(6.9) | reset 컨트롤러와 서비스는 e2e 프로필에서만 등록된다(통합 테스트의 test 프로필 컨텍스트에 없음) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/testsupport/TestDataResetRegistrationTest.java`) |
| E2E 지원(6.9) | e2e가 아닌 프로필(local, test, prod)과 프로필이 없을 때는 reset 컨트롤러와 서비스를 등록하지 않는다(DB 없이 등록 조건만) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/testsupport/TestDataResetProfileTest.java`) |
| E2E 지원(6.9) | e2e 프로필에서는 POST /api/test-support/reset을 토큰 없이 부를 수 있다(인증 검사를 지나 초기화 컨트롤러가 204) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/E2eProfileAuthTest.java`) |
| E2E 지원(6.9) | e2e 프로필에서 POST /api/test-support/reset은 토큰 없이 204이고 본문이 없다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/testsupport/TestDataResetApiTest.java`) |
| E2E 지원(6.9) | 초기화는 선점·예매·결제·멱등 기록을 비우고(시드가 넣지 않는 모든 테이블), 좌석 상태와 계정·작품·공연 시드(바꾼 값, 더한 행 포함)를 처음 상태로 되돌린다(id가 아닌 이름으로 비교, #96에서 작품을 더함) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/testsupport/TestDataResetApiTest.java`) |
| E2E 지원(6.9) | 초기화를 두 번 연달아 불러도 같은 상태이고, 시드가 없는 빈 DB에서 불러도 시드를 넣는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/testsupport/TestDataResetApiTest.java`) |
| E2E 지원(6.9) | 초기화 뒤에도 시드 계정(demo, e2e-user1, e2e-user2)으로 로그인할 수 있고(초기화 전에 비밀번호를 바꿔 둠), 시드 조건(2.5)을 만족한다(초기화 전에 빈 좌석을 모두 없앰) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/testsupport/TestDataResetApiTest.java`) |
| E2E 지원(6.9) | e2e가 아닌 프로필에서 POST /api/test-support/reset은 토큰 없이 401 AUTH_REQUIRED, 유효한 토큰이면 404 NOT_FOUND다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/AuthenticationTest.java`) |
| E2E 지원(6.9) | prod 프로필의 실제 컨텍스트에는 reset 컨트롤러와 서비스가 등록되지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/ProdProfileTest.java`) |
| 시드(2.5) | 시드 계정(시연용 demo, E2E용 e2e-user1·e2e-user2)으로 로그인할 수 있고 응답의 닉네임은 가입 규칙에 맞으며, 모든 시드 계정에 닉네임이 있고 서로 겹치지 않는다(시드 파일을 실제 스키마에서 실행) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/E2eProfileAuthTest.java`) |
| 시드(2.5) | 공연장·공연 시드(시드 파일 + 공연 주기 생성, #73)를 실제 스키마에서 실행하면 공연이 2개 이상이고 공연 상세마다 빈 좌석이 5석 이상이며, 공연 좌석은 그 공연장 배치와 같고, 배치가 다른 공연장과 통로·빈자리가 있는 배치가 있다(값이 아닌 성질만 확인) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/PerformanceSeedTest.java`) |
| 시드(2.5) | 시드의 모든 공연(시드 파일의 고정 일시 공연과 공연 주기 생성이 만든 공연)은 작품을 가리키고 그 작품에 포스터 경로가 있으며, 그 경로는 공연 주기 생성의 작품 포스터 중 하나다. 작품별 공연 목록에 작품이 2개 이상이고 작품마다 시작 전 회차가 있다(#83, #96에서 작품으로 바꿈) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/PerformanceSeedTest.java`) |
| 공연 주기 생성(2.5) | 작품마다 정한 포스터 경로를 쓰고('작은 방의 햄릿'은 /posters/small-room-hamlet.svg, '다락방의 갈매기'는 /posters/attic-seagull.svg), 만든 공연에 그 경로가 들어간다 | 백엔드 단위·통합 | 작성(`backend/src/test/java/com/curtaincall/performance/domain/PerformanceScheduleTest.java`, `backend/src/test/java/com/curtaincall/performance/application/PerformanceGeneratorTest.java`) |
| 공연 주기 생성(2.5) | 작품은 둘보다 많고 제목·포스터 경로가 서로 다르며(같은 출처의 /posters/ 아래 SVG), 공연장이 작품 수만큼 있으면 공연장마다 다른 작품을 하고 모든 작품이 포스터와 함께 쓰인다(#96) | 백엔드 단위·통합 | 작성(`backend/src/test/java/com/curtaincall/performance/domain/PerformanceScheduleTest.java`, `backend/src/test/java/com/curtaincall/performance/application/PerformanceGeneratorTest.java`) |
| 공연 주기 생성(2.5) | 작품은 제목마다 하나만 만들고(공연장의 회차가 모두 한 작품을 가리킴) 다시 돌리거나 다음 날 돌려도 늘지 않는다. 같은 제목의 작품이 이미 있으면 그 작품을 쓰고 포스터를 건드리지 않는다(#96) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/application/PerformanceGeneratorTest.java`) |
| 공연 포스터(#96) | 공연 주기 생성의 모든 작품 포스터(posterUrl)는 frontend/public 아래에 같은 경로의 파일이 있다(Gradle 입력으로 선언) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/performance/domain/PosterFilesTest.java`) |
| 공연 주기 생성(2.5) | 공연장마다 한국 시간 내일부터 7일 동안 하루 두 회차를 정하고(오늘은 23:55 회차도 만들지 않음), 모두 지금보다 뒤이며 제목은 비어 있지 않고 가격은 0 이상이다(#73, #186에서 하루 두 회차로 바꿈) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/performance/domain/PerformanceScheduleTest.java`) |
| 공연 주기 생성(2.5, #186) | 회차 시각(한국 시간)은 평일 19:30·23:55, 토·일 15:00·23:55이고, 일정은 시작 시각순(같으면 공연장 순서)이며, 한국 23:50에 정해도 오늘 23:55 회차는 없다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/performance/domain/PerformanceScheduleTest.java`) |
| 공연 주기 생성(2.5) | 날짜는 한국 시간으로 센다(한국 시간 23:59:59와 자정, 23:55 회차의 UTC 14:55 포함, #186), 같은 날이면 같은 일정, 다음 날이면 하루씩 밀린다, 앞의 두 공연장은 작품이 다르다, 공연장이 없으면 만들 공연이 없다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/performance/domain/PerformanceScheduleTest.java`) |
| 공연 주기 생성(2.5, #186) | 하루 한 회차(평일 19:30, 주말 15:00)만 있는 DB(#186 반영 전의 운영·스테이징)에서 돌리면 내일부터 7일의 23:55 회차만 새로 생기고, 이미 있는 회차·좌석·선점·예매는 그대로이며 다시 돌려도 늘지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/application/PerformanceGeneratorTest.java`) |
| 공연 주기 생성(2.5) | 고정한 시계로 돌리면 공연장마다 내일부터 7일의 공연이 하루 두 회차씩 생기고(#186에서 하루 하나씩을 바꿈) 만든 수를 돌려준다. 공연 좌석은 공연장 배치와 같고 모두 AVAILABLE이다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/application/PerformanceGeneratorTest.java`) |
| 공연 주기 생성(2.5) | 같은 날 다시 돌려도 공연·좌석이 늘지 않고(중복 없음), 다음 날 돌리면 새 마지막 날만 더한다. 같은 공연장·시작 시각의 공연이 이미 있으면 그 공연(제목, 좌석 상태)을 건드리지 않고 건너뛴다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/application/PerformanceGeneratorTest.java`) |
| 공연 주기 생성(2.5) | 나중에 더한 공연장도 다음 실행에서 공연이 생기고, 만든 공연은 공연 목록·상세에 나오며, 공연장이 없으면 아무것도 만들지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/application/PerformanceGeneratorTest.java`) |
| 공연 주기 생성(2.5) | test가 아닌 프로필(local, e2e, prod, 프로필 없음)에서는 스케줄러를 등록하고 컨텍스트가 뜰 때 한 번 만들며, test에서는 등록하지 않는다. 매일 한국 시간 00:05에 다시 돈다(DB 없이) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/performance/infra/PerformanceGenerationSchedulerTest.java`) |
| 공연 주기 생성(2.5) | prod로 뜨면 따로 설정하지 않아도 공연 주기 생성이 돌아, 공연장마다 시작 전 공연이 있고 공연 좌석은 공연장 배치와 같으며 모든 공연이 포스터가 있는 작품을 가리키고, 작품별 공연 목록이 비어 있지 않다(#96) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/ProdProfileTest.java`) |
| 공연(2.1) | 같은 공연장에 시작 시각이 같은 공연은 저장할 수 없고(DB 유니크 제약), 다른 공연장이거나 다른 시각(1초 차이)이면 저장할 수 있다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/domain/PerformanceSchemaTest.java`) |
| 상태 확인(6.10) | `GET /actuator/health`는 200 `{"status":"UP"}`이다(다른 속성 없음) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/HealthCheckTest.java`) |
| 상태 확인(6.10) | prod 프로필로 환경변수(DB_URL 등)의 DB에 붙어 뜨고, `GET /actuator/health`는 200 `{"status":"UP"}`이다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/ProdProfileTest.java`) |
| 운영 시연 데이터(#71, #83) | 운영 시연 계정 demo1~demo5는 비밀번호 demo1234로 로그인되고, 응답의 닉네임은 가입 규칙에 맞으며 서로 겹치지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/ProdProfileTest.java`) |
| 운영 시연 데이터(#71) | 운영에는 E2E 계정(e2e-user1, e2e-user2)과 로컬 시드의 demo가 없어 401 INVALID_CREDENTIALS이고, 계정은 시연 계정 다섯 개뿐이다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/ProdProfileTest.java`) |
| 운영 시연 데이터(#71) | 운영 DB에는 배치가 다른 공연장 2곳 이상과 통로·빈자리가 있는 배치가 있고, 시연 데이터 스크립트는 공연과 공연 좌석을 넣지 않는다(#73에서 'DB에 공연이 없다'를 바꿈. 공연은 공연 주기 생성이 만든다) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/ProdProfileTest.java`) |
| 운영 시연 데이터(#71) | 시연 데이터 스크립트를 이미 들어간 DB에 다시 실행해도 계정·공연장·배치가 늘거나 바뀌지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/ProdProfileTest.java`) |
| 운영 시연 데이터(#71) | 시연 데이터가 들어간 운영 DB에도 나중에 더한 스키마 마이그레이션(지금 가장 큰 버전 + 1)이 out-of-order 없이 적용된다(초기화하지 않는 배포 서버, 결정 0213) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/ProdMigrationOrderTest.java`) |
| 운영 시연 데이터(#83) | 배포 서버에 이미 있는 시연 계정과 공연에도 닉네임과 포스터가 채워지고(포스터를 정하지 않은 제목은 NULL), 계정의 닉네임은 빈 DB에 처음 배포할 때와 같다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/ProdMigrationOrderTest.java`) |
| 운영 시연 데이터(#96) | 배포 서버에 이미 있는 회차(#96 전 스키마, V8까지)는 같은 제목·포스터의 작품을 가리키게 옮겨지고, 제목이 같은 회차는 작품 하나에 모이며(작품 id는 첫 회차 순서), 포스터가 없는 회차가 섞이면 포스터가 있는 가장 최근 회차의 포스터를 갖는다. 공연 행(id, 공연장, 시각, 가격)은 그대로다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/ProdMigrationOrderTest.java`) |
| 결제 화면(7.3) | 화면 제목 '결제' 아래에 공연 제목, 일시(한국 시간)·장소, 좌석, 금액, 제한 시간 안내와 '결제하기'·'뒤로 가기'를 보여 주고, 남은 시간은 보여 주지 않는다 | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 결제 화면(7.3) | 결제창에서 돌아온 승인이 201이면 제목을 '예매 완료'로 바꾸고 완료 문구(`role="status"`), 공연·좌석·금액, '내 예매' 링크를 보여 주며 결제 버튼·'뒤로 가기'·두 안내를 지운다(#148) | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 결제 화면(7.3·7.5, #89) | 공연 정보 옆에 선점한 공연의 posterUrl 포스터를 대체 글 없이(꾸밈 그림) 하나 보여 주고, null이거나 불러오지 못하면 기본 이미지를 보여 준다 | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 결제 화면(7.3·7.5, #89) | 예매 완료에는 승인 응답의 예매 공연 포스터를 보여 주고, 그 공연에 posterUrl 항목이 없는 응답(posterUrl이 생기기 전에 저장된 응답)이어도 기본 이미지를 보여 준다 | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 결제 화면(7.3) | 승인이 402면 안내 문구와 함께 '결제하기'로 새 주문을 준비해 다시 결제할 수 있고, 다시 누르면 이전 문구를 지운다(#148) | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 결제 화면(7.3) | 결제 준비 응답이 404면 안내 문구와 '내 예매' 링크를 보여 주고 결제 버튼을 지운다. 그 밖의 오류(500, 400, code 없는 응답, 응답 없음)면 code별 문구를 보여 주고 자동으로 다시 보내지 않는다(#148) | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 결제 화면(7.3) | 승인 전에(승인 402 뒤 포함) 브라우저 뒤로가기, '뒤로 가기', 헤더 메뉴('내 예매', '커튼콜'), 로그아웃으로 떠나면 해제 요청을 보내고, 승인된 뒤에는 보내지 않는다. 선점을 불러오지 못했어도(404) 보낸다 | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 결제 화면(7.3, 결정 0130) | '뒤로 가기'는 좌석 선택 화면에서 왔으면 기록을 되돌리고(POP), 주소로 바로 들어왔으면 지금 기록을 그 공연의 좌석 선택 화면으로 바꾼다(REPLACE) | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 결제 화면(7.3, 결정 0131) | 해제 응답을 받은 뒤 이동하고 그동안 결제 버튼을 막으며, 해제가 실패해도(500, 응답 없음) 이동한다. 로그아웃은 토큰을 붙여 해제한 뒤 토큰을 지운다 | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 결제 화면(7.3, 결정 0131) | 결제 준비·승인 요청 중(응답 전)에는 뒤로가기·헤더 메뉴·로그아웃으로 떠날 수 없고 해제 요청도 보내지 않으며, 응답을 받은 뒤에는 떠날 수 있다(#148) | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 결제 화면(7.3) | StrictMode로 그려도 들어오자마자 해제 요청을 보내지 않는다 | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 결제 화면(7.3) | 화면을 떠날 때의 해제는 저장된 토큰이 없으면(로그아웃, AUTH_REQUIRED) 보내지 않고, 실패해도(오류 응답, 응답 없음) 넘기지 않는다 | 프론트(API 함수) | 작성(`frontend/src/api/holds.test.ts`) |
| 화면 공통(7.5) | 좌석 선택 화면은 응답 전에 화면 제목과 '불러오는 중입니다.'를 `role="status"`로 보여 주고, 받으면 지운다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 화면 공통(7.5, 7.6) | 좌석 선택 화면은 공연 상세가 오류(500, 400, code 없는 응답, 응답 없음)면 code별 안내 문구만 보여 주고 좌석과 '공연 목록' 링크는 보여 주지 않는다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 화면 공통(7.5, 7.6) | 결제 화면은 응답 전에 화면 제목과 '불러오는 중입니다.'를 `role="status"`로 보여 주고, 선점 조회가 오류(500, 400, code 없는 응답, 응답 없음)면 code별 안내 문구만, 404면 문구와 '내 예매' 링크를 보여 준다 | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 화면 공통(7.5) | 공연 목록·내 예매 화면은 응답 전에 '불러오는 중입니다.'를 `role="status"`로 보여 주고, 받으면 지운다 | 프론트 | 작성(`frontend/src/pages/performances/PerformanceListPage.test.tsx`, `frontend/src/pages/reservations/MyReservationsPage.test.tsx`) |
| 화면 공통(7.5) | 공연 목록·내 예매 화면은 빈 목록 문구를 `role="status"`로 보여 준다 | 프론트 | 작성(`frontend/src/pages/performances/PerformanceListPage.test.tsx`, `frontend/src/pages/reservations/MyReservationsPage.test.tsx`) |
| 화면 공통(7.5, 7.6) | 공연 목록·내 예매 화면은 오류(500, 400, code 없는 응답, 응답 없음)면 code별 안내 문구를 `role="alert"`로 보여 주고 목록·빈 목록 문구는 보여 주지 않는다 | 프론트 | 작성(`frontend/src/pages/performances/PerformanceListPage.test.tsx`, `frontend/src/pages/reservations/MyReservationsPage.test.tsx`) |
| 화면 공통(7.5) | 일시는 UTC를 한국 시간 `2026. 12. 20.(일) 19:00` 형식으로 바꾸고 날짜·해가 바뀌는 경계(UTC 15:00)를 지킨다. 가격은 `30,000원`, 좌석 표시 이름은 `A3`, 좌석 목록은 `A1, A2` 형식이다 | 프론트 | 작성(`frontend/src/format.test.ts`) |
| 화면 공통(7.5·7.11, #97) | 회차 선택 화면의 날짜는 연도를 뺀 한국 시간 `11. 30.(월)`, 시간은 `19:30` 형식이고, 한국 날짜(묶는 열쇠·달·일·요일)는 UTC 15:00에 다음 날로 바뀐다(해가 바뀌어도 연도는 쓰지 않음) | 프론트 | 작성(`frontend/src/format.test.ts`) |
| 화면 공통(7.5) | API 요청이 10초 동안 응답하지 않거나 응답 헤더 뒤 본문이 10초 안에 끝나지 않으면 끊고 응답 없음으로 넘기며, 9,999ms에 온 응답은 받고, 응답을 받은 뒤에는 끊지 않는다 | 프론트(API 클라이언트) | 작성(`frontend/src/api/client.test.ts`) |
| 화면 공통(7.5) | 네트워크 오류와 본문을 받는 중 연결 끊김은 응답 없음으로 넘긴다 | 프론트(API 클라이언트) | 작성(`frontend/src/api/client.test.ts`) |
| 화면 공통(7.5, 결정 0133) | 본문에 오류 코드 표의 code가 없는 502·503·504는 응답 없음으로 넘기고(로그인 화면은 '서버에 연결할 수 없습니다' 문구), code가 있으면 그 code로 넘긴다. 그 밖의 code 없는 오류는 INTERNAL_ERROR다 | 프론트(API 클라이언트, 로그인 화면) | 작성(`frontend/src/api/client.test.ts`, `frontend/src/pages/login/LoginPage.test.tsx`) |
| 화면 공통(7.5) | 직렬화할 수 없는 본문, GET 요청의 본문 같은 호출 실수는 요청을 보내지 않고 응답 없음이 아닌 오류로 거부한다 | 프론트(API 클라이언트) | 작성(`frontend/src/api/client.test.ts`) |
| 화면 공통(7.5) | API 요청이 응답 없음(10초 시간 초과, 네트워크 오류)으로 끝나면 '서버에 연결할 수 없습니다' 문구를 보여 준다(로그인 화면. 9.5초까지는 문구가 없고 10초에 바로 보인다) | 프론트 | 작성(`frontend/src/pages/login/LoginPage.test.tsx`) |
| 로그인 화면(6.1, 7.1) | 입력 이름은 '아이디'·'비밀번호', 버튼 이름은 '로그인'이고, 처음에는 안내 문구가 없다 | 프론트 | 작성(`frontend/src/pages/login/LoginPage.test.tsx`) |
| 로그인 화면(6.1, 7.1) | 로그인에 성공하면 입력한 값으로 요청하고, 토큰을 저장한 뒤 돌아갈 화면이 없으면 공연 목록(/)으로 간다 | 프론트 | 작성(`frontend/src/pages/login/LoginPage.test.tsx`) |
| 로그인 화면(7.5, 7.6) | 400 INVALID_INPUT, 500 INTERNAL_ERROR, code 없는 응답, 네트워크 오류는 code별 안내 문구를 `role="alert"`로 보여 주고 화면에 머문다 | 프론트 | 작성(`frontend/src/pages/login/LoginPage.test.tsx`) |
| 로그인 화면 | 로그인 요청 중에는 로그인 버튼을 누를 수 없고, 다시 누르면 이전 안내 문구를 지운다 | 프론트 | 작성(`frontend/src/pages/login/LoginPage.test.tsx`) |
| 로그인 화면(7.1, 결정 0132) | 로그인 요청 중에 화면을 떠났는데 나중에 성공 응답이 오면 토큰은 저장하고(헤더가 로그아웃으로 바뀜) 화면은 옮기지 않는다 | 프론트 | 작성(`frontend/src/pages/login/LoginPage.test.tsx`) |
| 로그인 화면 | 로그인 뒤 돌아갈 경로가 앱 안의 경로가 아니면(`//host`) 공연 목록(/)으로 간다 | 프론트 | 작성(`frontend/src/auth/RequireAuth.test.tsx`) |
| 로그인 API(6.1) | 아이디와 비밀번호를 POST /api/auth/login으로 보내고 토큰 응답을 돌려준다 | 프론트 | 작성(`frontend/src/api/auth.test.ts`) |
| 로그인 화면(7.1, #87) | 로그인 버튼 아래에 '아직 회원이 아니신가요? 회원가입' 링크(/signup)가 있다 | 프론트 | 작성(`frontend/src/pages/login/LoginPage.test.tsx`) |
| 로그인 화면(7.1·7.8, #87) | 로그인에 성공하면 응답의 닉네임도 토큰과 함께 저장하고, 응답에 닉네임이 없으면 전에 저장된 닉네임을 지운다. 요청 중에 떠난 뒤 온 성공도 닉네임을 저장해 헤더에 "OO님"이 보인다 | 프론트 | 작성(`frontend/src/pages/login/LoginPage.test.tsx`) |
| 회원가입 API(6.11, #87) | 아이디·비밀번호·닉네임을 POST /api/auth/signup으로 보내고 201의 토큰·닉네임 응답을 돌려주며, 409 USERNAME_TAKEN·NICKNAME_TAKEN·400 INVALID_INPUT은 그 code의 ApiError로 넘긴다 | 프론트 | 작성(`frontend/src/api/auth.test.ts`) |
| 회원가입 칸 검사(6.11·7.10, #87) | 아이디 3·21자 거절·4·20자 통과, 비밀번호 7·65자 거절·8·64자 통과, 닉네임 1·11자 거절·2·10자 통과(NFD 한글은 NFC로 보고 통과). 첫 글자·허용 문자·공백(잘라 내지 않음)·ASCII 밖 문자·자모만 있는 닉네임은 안내 글자로 거절 | 프론트 | 작성(`frontend/src/pages/signup/signupRules.test.ts`) |
| 회원가입 칸 검사(7.10, #87) | 빈칸('…를/을 입력해 주세요.'), 대문자 아이디, 한글(자모 포함) 비밀번호, 아이디와 같은 비밀번호(대소문자만 다르면 통과), 비밀번호 확인 불일치는 정해진 문구로 거절한다 | 프론트 | 작성(`frontend/src/pages/signup/signupRules.test.ts`) |
| 회원가입 화면(7.10, #87) | 제목·칸 네 개·가입하기 버튼·늘 보이는 규칙 안내(비밀번호 확인 칸 제외)가 있고 처음에는 문구가 없다. 아래에 '이미 계정이 있으신가요? 로그인' 링크, 약관 체크·비밀번호 보기 버튼은 없다. 아이디 칸은 자동 대문자를 끈다 | 프론트 | 작성(`frontend/src/pages/signup/SignupPage.test.tsx`) |
| 회원가입 화면(7.10, #87) | 입력하는 동안에는 문구가 없고 칸을 떠날 때 그 칸만 검사한다(빈 칸을 지나가도). 규칙 위반은 안내 글자를 오류로 바꾸고 따로 문구를 더하지 않는다 | 프론트 | 작성(`frontend/src/pages/signup/SignupPage.test.tsx`) |
| 회원가입 화면(7.10, #87) | 문구가 뜬 칸은 고치는 동안 바로 다시 검사해 맞으면 사라지고, 그 뒤에는 다시 떠날 때까지 검사하지 않는다. 문구가 뜬 비밀번호·비밀번호 확인은 아이디·비밀번호를 고칠 때 다시 검사한다 | 프론트 | 작성(`frontend/src/pages/signup/SignupPage.test.tsx`) |
| 회원가입 화면(7.10, #87) | 가입하기는 모든 칸을 검사해 문구를 보여 주고 첫 번째로 틀린 칸으로 커서를 옮기며 요청하지 않는다 | 프론트 | 작성(`frontend/src/pages/signup/SignupPage.test.tsx`) |
| 회원가입 화면(7.10, #87) | 맞게 입력하면 아이디·비밀번호·닉네임만 보내고, 토큰과 닉네임을 저장해 돌아갈 화면(없거나 앱 밖 경로면 /)으로 간다. 헤더에 "OO님"이 보인다 | 프론트 | 작성(`frontend/src/pages/signup/SignupPage.test.tsx`) |
| 회원가입 화면(7.5·7.10, #87) | 400 INVALID_INPUT, 500, code 없는 500·502, 네트워크 오류는 가입하기 버튼 위 한 곳(`role="alert"`)에 code별 문구를 보여 주고 화면에 머문다. 다시 가입하기를 누르면 지운다 | 프론트 | 작성(`frontend/src/pages/signup/SignupPage.test.tsx`) |
| 회원가입 화면(7.10, #87) | 가입 요청 중에는 가입하기를 누를 수 없고, 버튼·Enter·버튼이 막히기 전의 폼 제출로 다시 제출해도 요청은 한 번이다 | 프론트 | 작성(`frontend/src/pages/signup/SignupPage.test.tsx`) |
| 회원가입 화면(7.10, 결정 0132) | 가입 요청 중에 화면을 떠났는데 나중에 성공 응답이 오면 토큰과 닉네임은 저장하고 화면은 옮기지 않는다 | 프론트 | 작성(`frontend/src/pages/signup/SignupPage.test.tsx`) |
| 회원가입 화면(7.10, #87) | 로그인한 상태로 오면 공연 목록(/)으로 보내고, 헤더의 회원가입으로 가입하면 보던 화면(쿼리 포함)으로 돌아온다 | 프론트 | 작성(`frontend/src/pages/signup/SignupPage.test.tsx`) |
| 작품 목록 API(#96·#97) | GET /api/works로 작품과 그 회차를 불러와 받은 순서대로 돌려준다 | 프론트 | 작성(`frontend/src/api/works.test.ts`) |
| 공연 상세 API(6.3) | GET /api/performances/{id}로 공연 상세와 좌석(격자 위치 포함)을 불러오고, 주소의 공연 번호는 경로 한 칸으로만 보낸다(`/`·`?`가 있어도 다른 경로나 쿼리가 되지 않는다) | 프론트 | 작성(`frontend/src/api/performances.test.ts`) |
| 선점 API(6.4) | POST /api/holds에 performanceId·seatIds를 보내고 받은 선점을 돌려주며, 오류 응답은 code를 담은 ApiError로 넘긴다 | 프론트 | 작성(`frontend/src/api/holds.test.ts`) |
| 공연 목록 화면(7.7, #97) | 작품마다 카드 하나를 서버가 준 순서 그대로(다시 정렬하지 않고) 보여 주고, 카드에는 포스터와 제목만 있다(장소·가격·일시 없음) | 프론트 | 작성(`frontend/src/pages/performances/PerformanceListPage.test.tsx`) |
| 공연 목록 화면(7.7, #97) | 카드 전체가 작품 화면(`/works/{id}`) 링크이고 이름은 작품 제목이며, 누르면 그 작품의 회차 선택 화면이 보인다 | 프론트 | 작성(`frontend/src/pages/performances/PerformanceListPage.test.tsx`) |
| 공연 목록 화면(7.5·7.7, #89·#97) | 작품 카드 링크 안에 posterUrl의 포스터를 대체 글 없이(꾸밈 그림) 보여 주고 링크 이름에 끼지 않는다. null이거나 불러오지 못하면 기본 이미지를 보여 준다 | 프론트 | 작성(`frontend/src/pages/performances/PerformanceListPage.test.tsx`) |
| 작품 화면(7.11, #97) | 화면 제목은 '회차 선택'이고, 주소의 작품만 제목과 포스터(꾸밈 그림)를 보여 주며, 모든 회차가 같은 장소·가격을 한 번 쓰고 시간 버튼에는 쓰지 않는다 | 프론트 | 작성(`frontend/src/pages/works/WorkPage.test.tsx`) |
| 작품 화면(7.11, #97) | 날짜 띠에는 회차가 있는 날만 한국 날짜로 순서대로 있고(UTC로 전날인 회차도 한국 날짜로 묶음), 처음에는 가장 이른 날이 골라져 있다(`aria-pressed`) | 프론트 | 작성(`frontend/src/pages/works/WorkPage.test.tsx`) |
| 작품 화면(7.11, #97) | 날짜 버튼은 위에 요일, 아래에 두 자리 일을 보여 주고, 달이 바뀌는 날에만 `12.1`처럼 달을 붙인다(첫 날에는 붙이지 않음). 날짜가 많아도(10일) 접거나 '더 보기'를 두지 않는다 | 프론트 | 작성(`frontend/src/pages/works/WorkPage.test.tsx`) |
| 작품 화면(7.11, #97) | 오늘(한국 날짜) 회차가 있으면 그 날짜 버튼의 요일 자리에 '오늘'을 쓰고 이름에도 붙인다. 한국 시간 00:00(UTC 15:00)부터 오늘이고 23:59까지는 아니다(기기 시계를 고정해 봄) | 프론트 | 작성(`frontend/src/pages/works/WorkPage.test.tsx`) |
| 작품 화면(7.11, #97) | 고른 날짜를 제목으로 쓰고 그날의 시간 버튼(시:분)을 시간순으로 보여 주며, 다른 날짜를 누르면 눌림과 제목·시간 버튼이 그날로 바뀐다. 시간 버튼은 그 회차의 좌석 선택 화면 주소다 | 프론트 | 작성(`frontend/src/pages/works/WorkPage.test.tsx`) |
| 작품 화면(7.11, #97·#127) | 시간 버튼의 접근성 이름은 날짜와 시간(#127부터 남은 좌석 수 포함)이다. 장소만 또는 가격만 다른 작품은 시간 버튼마다 장소·가격을 쓰고(이름에도) 작품 정보에는 쓰지 않는다 | 프론트 | 작성(`frontend/src/pages/works/WorkPage.test.tsx`) |
| 작품 화면(7.11, #97) | 시간 버튼을 누르면 그 회차의 좌석 선택 화면이 보인다 | 프론트 | 작성(`frontend/src/pages/works/WorkPage.test.tsx`) |
| 작품 화면(7.5·7.11, #97) | posterUrl이 null이거나 불러오지 못하면 기본 이미지를 보여 준다 | 프론트 | 작성(`frontend/src/pages/works/WorkPage.test.tsx`) |
| 작품 화면(7.6·7.11, #97) | 없는 작품 번호나 숫자가 아닌 주소면 '요청한 정보를 찾을 수 없습니다.'(`role="alert"`)와 '공연 목록' 링크를 보여 주고 날짜·시간은 보여 주지 않는다 | 프론트 | 작성(`frontend/src/pages/works/WorkPage.test.tsx`) |
| 작품 화면(7.5·7.11, #97) | 응답 전에는 '불러오는 중입니다.'를 보여 주고, 오류(500, 400, code 없는 응답, 응답 없음)면 code별 안내 문구만 보여 준다('공연 목록' 링크 없음) | 프론트 | 작성(`frontend/src/pages/works/WorkPage.test.tsx`) |
| 작품 화면(7.11, #100) | 위쪽 포스터 줄(이름 '작품'인 navigation)에 모든 작품이 서버가 준 순서 그대로 작품 제목을 이름으로 있고, 포스터는 꾸밈 그림이며, 지금 작품만 `aria-current="page"`다. 다른 작품의 제목은 글자로 보이지 않는다 | 프론트 | 작성(`frontend/src/pages/works/WorkPage.test.tsx`) |
| 작품 화면(7.11, #100) | 다른 작품의 포스터를 누르면 주소가 그 작품(`?date=` 포함)으로 바뀌고 제목·장소·가격·날짜 띠·시간이 그 작품의 것이 되며, 고른 날짜가 그 작품에도 있으면(가장 이른 날이 아닌 날) 그 날짜를 유지한다 | 프론트 | 작성(`frontend/src/pages/works/WorkPage.test.tsx`) |
| 작품 화면(7.11, #100) | 고른 날짜가 바꾼 작품에 없으면 그 작품의 가장 이른 날을 고르고 주소에도 그 날짜를 담는다(오류 문구 없음) | 프론트 | 작성(`frontend/src/pages/works/WorkPage.test.tsx`) |
| 작품 화면(7.11, #100) | 주소의 날짜(`?date=2026-12-03`)를 고른 채로 보여 주고, 주소의 날짜가 그날 회차가 없는 날·지난 날·형식이 다른 값·날짜가 아닌 값·빈 값이면 오류 문구 없이 가장 이른 날을 고른다 | 프론트 | 작성(`frontend/src/pages/works/WorkPage.test.tsx`) |
| 작품 화면(7.11, #100) | 날짜를 고르면 주소에 담기지만 방문 기록에 쌓이지 않아 뒤로가기는 앞 화면(공연 목록)으로 간다. 지금 작품의 포스터를 다시 눌러도 기록에 쌓이지 않는다 | 프론트 | 작성(`frontend/src/pages/works/WorkPage.test.tsx`) |
| 작품 화면(7.11, #100) | 작품을 바꾸면 기록에 쌓여, 뒤로가기는 이전 작품과 그때 고른 날짜로, 앞으로가기는 바꾼 작품과 그 날짜로 간다. 시간을 눌러 좌석 선택에 갔다가 뒤로 돌아오면 고른 날짜 그대로다 | 프론트 | 작성(`frontend/src/pages/works/WorkPage.test.tsx`) |
| 작품 화면(7.11, #100) | 작품을 바꿔도 작품 목록을 다시 불러오지 않고('불러오는 중입니다.' 없음, 요청 한 번), 누른 포스터에 키보드 초점이 남는다 | 프론트 | 작성(`frontend/src/pages/works/WorkPage.test.tsx`) |
| 작품 화면(7.11, #100) | 포스터 줄이 넘치면 '이전 작품 보기'·'다음 작품 보기' 버튼이 생기고 끝에 닿은 쪽은 누를 수 없으며 누르면 그쪽으로 넘긴다(크기는 흉내). 넘치지 않으면 버튼이 없다 | 프론트 | 작성(`frontend/src/pages/works/WorkPage.test.tsx`) |
| 작품 화면(7.11, #100) | 키보드로 화살표를 눌러 끝에 닿으면 그 화살표는 누를 수 없게 되고 초점이 반대쪽 화살표로 옮겨 간다(크기는 흉내) | 프론트 | 작성(`frontend/src/pages/works/WorkPage.test.tsx`) |
| 작품 화면(7.6·7.11, #100) | 없는 작품 번호나 오류 응답이면 포스터 줄을 보여 주지 않는다 | 프론트 | 작성(`frontend/src/pages/works/WorkPage.test.tsx`) |
| 작품 화면(7.11, #127) | 시간 버튼마다 받은 값 그대로 시간 아래에 '{remainingSeats}/{totalSeats}석'을 쓰고(회차마다 다른 전체 좌석 포함), 남은 좌석이 0이면 '0/100석' 대신 '매진'을 쓴다 | 프론트 | 작성(`frontend/src/pages/works/WorkPage.test.tsx`) |
| 작품 화면(7.11, #127) | 시간 버튼의 접근성 이름에 보이는 글자와 남은·전체 좌석 풀이('76/100석(남은 좌석 76석, 전체 100석)')를 넣고, 매진이면 '매진'을 넣는다. 장소·가격이 다른 작품도 좌석 수가 시간 아래(장소·가격 위)에 보이고 이름에 들어간다 | 프론트 | 작성(`frontend/src/pages/works/WorkPage.test.tsx`) |
| 작품 화면(7.11, #127) | '매진' 시간 버튼도 누를 수 있고(막지 않음) 누르면 그 회차의 좌석 선택 화면으로 간다 | 프론트 | 작성(`frontend/src/pages/works/WorkPage.test.tsx`) |
| 작품 화면(7.11, #127) | 숫자는 작품 화면을 열 때 불러온 값이라 날짜·작품을 바꿔도 다시 불러오지 않고(요청 한 번), 좌석 선택 화면에서 뒤로 돌아오면 다시 불러온 값을 보여 준다 | 프론트 | 작성(`frontend/src/pages/works/WorkPage.test.tsx`) |
| 좌석 선택 화면(7.2) | 화면 제목 '좌석 선택' 아래에 공연 제목, 일시(한국 시간)·장소, 1석 가격을 보여 준다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 좌석 선택 화면(7.2·7.5, #89) | 공연 정보 옆에 posterUrl의 포스터를 대체 글 없이(꾸밈 그림) 하나 보여 주고, null이거나 불러오지 못하면 기본 이미지를 보여 준다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 좌석 선택 화면(2.1, 7.2) | 좌석을 gridRow·gridColumn 위치에 그리고 통로는 빈 칸으로 둔다(표시 번호와 칸이 다른 통로 오른쪽 좌석 포함). 격자 크기는 좌석 위치의 최댓값이고, 맨 위 줄·맨 왼쪽 칸이 비어도 남는다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 좌석 선택 화면(7.2) | 격자 위(1번째 줄 쪽)에 '무대'를, 범례로 '선택 가능'·'선택 불가' 두 가지를 보여 준다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 좌석 선택 화면(7.2) | 좌석 버튼은 표시 이름(`A1`)을 보여 주고, 누르면 '선택 가능'과 '선택됨'이 바뀐다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 좌석 선택 화면(7.2) | 고른 좌석은 좌석 순서로, 합계는 1석 가격 × 좌석 수로 보여 주고, 아무것도 고르지 않으면 '없음'과 0원이며 '좌석 선택 완료'를 누를 수 없다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 좌석 선택 화면(7.2) | '좌석 선택 완료'를 누르면 이전 안내 문구를 지운다(좌석을 고르거나 취소할 때는 R2 행) | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 좌석 선택 화면(7.2) | 공연 상세가 404 NOT_FOUND면 안내 문구와 '공연 목록' 링크를 보여 주고, 링크를 누르면 공연 목록으로 간다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 좌석 선택 화면(7.2) | 좌석이 하나도 없으면 공연 정보와 '좌석 정보가 없습니다.'(`role="status"`)만 보여 주고 무대·범례·합계·완료 버튼은 보여 주지 않는다(모든 좌석이 팔린 공연은 R1 행) | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 좌석 선택 화면(7.2) | '좌석 선택 완료'는 고른 좌석으로 POST /api/holds를 보내고, 201이면 `/holds/{id}`로 일반 이동(push)한다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 좌석 선택 화면(6.4, 7.2) | 선점 요청 중에는 '좌석 선택 완료'와 좌석 버튼을 누를 수 없고, 두 번 눌러도 요청은 한 번만 간다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 좌석 선택 화면(7.2) | 선점 요청이 404 NOT_FOUND면 안내 문구와 '공연 목록' 링크를 보여 주고 고른 좌석은 그대로 둔다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 좌석 선택 화면(6.4, 7.2) | 선점 요청이 그 밖의 오류(500, 400, code 없는 응답, 응답 없음)면 code별 안내 문구를 보여 주고, 고른 좌석을 그대로 두며 자동으로 다시 보내지 않는다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 좌석 선택 화면(7.2) | 201 뒤 이동하면 실제 결제 화면이 그려진다 | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 좌석 선택 화면(7.2, 결정 0132) | 선점 요청 중에 화면을 떠났는데 나중에 201이 오면 결제 화면으로 가지 않고 그 선점을 해제하며, 로그아웃해 토큰이 없으면 해제 요청을 보내지 않는다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.test.tsx`) |
| 좌석 선택 화면(7.2, #118) | 끊긴 뒤 4.999초에는 끊김 안내가 없고, 5초가 지나면 배치도 위에 '실시간 좌석 반영이 끊겼습니다. 다시 연결하는 중입니다.'(`role="status"`)를 보여 주며, 다시 연결해 맞추면 지운다(화면을 연 뒤 한 번도 맞추지 못한 경우와 서버가 거절한 연결 포함) | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.realtime.test.tsx`) |
| 좌석 선택 화면(7.2, #118) | 끊긴 동안에도 좌석을 고르고 '좌석 선택 완료'로 선점을 보낼 수 있다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.realtime.test.tsx`) |
| 좌석 선택 화면(7.2, #118) | 화면을 열 때 공연 상세가 404면 좌석 알림에 연결하지 않고, 맞추려고 불러온 공연 상세가 404면 화면을 열 때의 404와 같이 보여 주고 연결을 닫는다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.realtime.test.tsx`) |
| 좌석 선택 화면(7.2, #121, 결정 0460) | 화면을 열 때 공연 상세가 그 밖의 오류면 지금처럼 문구만 보여 주고 연결을 닫아 맞추기로 좌석을 그리지 않으며, 좌석이 하나도 없는 공연도 연결을 닫는다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.realtime.test.tsx`) |
| 좌석 선택 화면(7.2, #121, 결정 0460) | StrictMode(개발 서버)에서도 열린 연결은 하나이고, 화면을 정리한 뒤 닫히지 않은 연결이 있으면 모든 화면 테스트가 실패한다(테스트 설정) | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.realtime.test.tsx`, `frontend/src/test/lifecycle.test.ts`) |
| 좌석 선택 화면(7.2, #121, 결정 0460) | 지난 연결로 보낸 맞추기의 응답이 다시 연결한 뒤에 오면 좌석은 반영하되 지금 연결로 맞춘 것으로 보지 않고(끊김 안내·간격 그대로), 연결되어 있을 때의 online·탭 보임은 새로 연결하지 않으며, 좌석 목록에 없는 좌석 id의 알림은 무시한다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.realtime.test.tsx`) |
| 좌석 알림 API 함수(6.16, #121) | GET /api/performances/{id}/seat-events로 연결하고(공연 번호는 경로 한 칸으로 인코딩), 열림·seats(좌석 상태를 받은 차례대로)·started·error를 알리며, seats의 내용이 명세 모양이 아니면(JSON 아님, 배열 아님, 정수 아닌 id, 모르는 상태) 끊긴 것으로 알리고, 이름 없는 이벤트는 알림이 아니다 | 프론트 | 작성(`frontend/src/api/seatEvents.test.ts`) |
| 내 예매 화면(7.4) | 예매마다 공연 제목, 일시·장소, 좌석, 금액을 API가 준 순서(최신순)대로 보여 준다 | 프론트 | 작성(`frontend/src/pages/reservations/MyReservationsPage.test.tsx`) |
| 내 예매 화면(7.4·7.5, #89) | 예매마다 공연 정보 옆에 posterUrl의 포스터를 대체 글 없이(꾸밈 그림) 보여 주고, null이거나 불러오지 못하면 기본 이미지를 보여 준다 | 프론트 | 작성(`frontend/src/pages/reservations/MyReservationsPage.test.tsx`) |
| 내 예매 화면(7.4) | 예매가 없으면 '예매 내역이 없습니다.'와 공연 목록 링크를 보여 주고, 링크를 누르면 공연 목록으로 간다 | 프론트 | 작성(`frontend/src/pages/reservations/MyReservationsPage.test.tsx`) |
| 내 예매 화면(7.4, #102) | 예매 카드 전체가 그 예매의 예매 상세(`/reservations/{id}`) 링크이고, 링크 이름은 카드의 글자(제목, 일시·장소, 좌석, 금액)다 | 프론트 | 작성(`frontend/src/pages/reservations/MyReservationsPage.test.tsx`) |
| 내 예매 화면(7.4, #102) | 예매 상세에서 취소하고 오면 '예매를 취소했습니다. 60,000원이 환불됩니다.'(취소한 예매의 금액)를 `role="status"`로 보여 주고, 남은 예매가 없으면 빈 목록 문구와 함께 보이며, 다른 화면에 갔다 오면(메뉴, 뒤로가기) 보이지 않는다(StrictMode 포함) | 프론트 | 작성(`frontend/src/pages/reservations/MyReservationsPage.test.tsx`) |
| 내 예매 화면(7.4, #110) | 선물받은 예매 카드는 공연 제목 위에 '{보낸 사람 닉네임}님이 보낸 선물'을 보여 주고, 링크 이름에도 든다 | 프론트 | 작성(`frontend/src/pages/reservations/MyReservationsPage.test.tsx`) |
| 내 예매 화면(7.4, #110) | 예매 상세에서 선물하고 오면 '{닉네임}님에게 예매를 선물했습니다.'를 `role="status"`로 보여 주고, 남은 예매가 없으면 '예매 내역이 없습니다.'와 함께 보이며, 다른 화면에 갔다 오면 보이지 않는다 | 프론트 | 작성(`frontend/src/pages/reservations/MyReservationsPage.test.tsx`) |
| 예매 상세 화면(7.12, #102) | 화면 제목 '예매 상세', 티켓 카드에 `예매번호 …`, 공연 제목, 일시, `장소`·`매수 2매`·`좌석`·`금액`을 차례로 보여 주고, 버튼 '예매 취소'·'좌석 보기'·'선물하기'와 아래 안내 목록이 있으며 QR 코드는 없다(안내 목록은 #113에서 아래 #110 행대로 네 줄로 고쳤다) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 예매 상세 화면(7.12·7.5, #102) | 포스터(배경)는 posterUrl의 그림을 대체 글 없이(꾸밈 그림) 쓰고, null이거나 불러오지 못하면 기본 이미지를 쓴다 | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 예매 상세 화면(7.12·7.5, #102) | 응답 전에는 '불러오는 중입니다.'를, 404면 문구와 '내 예매' 링크만(카드·버튼 없음), 그 밖의 오류(500, 400, code 없는 응답, 응답 없음)면 문구만 보여 준다 | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 좌석 보기(7.12, #102) | '좌석 보기'를 누르면 창(제목 '좌석 보기')에 '무대', seatMap 격자(격자 위치대로), 범례 '내 좌석'을 보여 주고 내 좌석만 강조하며(이름 `{표시 이름} 내 좌석`), 좌석은 누를 수 없고 '닫기'·Esc로 닫는다 | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 선물하기(7.12, #102) | '선물하기'를 누르면 '선물하기는 준비 중입니다.'를 `role="status"`로 보여 주고 요청을 보내지 않는다(#113에서 준비 중 안내를 없애 테스트를 지우고 아래 #110 행이 대신한다) | 프론트 | 해당 없음 |
| 선물하기(7.12, #110) | '선물하기는 준비 중입니다.'를 없애고 선물 창을 연다. 아래 안내 목록에 선물 안내 한 줄을 더해 네 줄이다(위 두 #102 행을 고친다. 두 줄의 문구는 #167에서 아래 #164 행대로 고쳤다) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 앱 안의 창(7.12, #105, 결정 0380) | 확인 창·좌석 보기 창은 `role="dialog"`(`aria-modal`)이고 열면 '닫기'에 초점을 두며, Esc로 닫고, 열려 있는 동안 Tab·Shift+Tab이 창 밖으로 나가지 않으며, 닫으면 여는 버튼으로 초점을 돌려준다 | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 앱 안의 창(7.12, 결정 0380, #110) | 선물 창도 `role="dialog"`(`aria-modal`)이고 Esc로 닫으며(요청 중 제외) Tab이 창 밖으로 나가지 않고, 1단계는 닉네임 칸·2단계는 '이전'에 초점을 두며, 닫히면 '선물하기'(막혔으면 안내 문구)로 초점을 옮긴다 | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 예매 API 함수(6.13, 6.14, #102) | 예매 상세는 GET /api/reservations/{id}(예매 번호는 경로 한 칸으로 인코딩), 예매 취소는 본문 없이 POST /api/reservations/{id}/cancel을 보내고 204를 성공으로, 오류는 code를 담은 ApiError로 본다 | 프론트 | 작성(`frontend/src/api/reservations.test.ts`) |
| 예매 API 함수(6.15, #110) | 예매 선물은 POST /api/reservations/{id}/gift에 `{ recipientNickname }`(#167부터 seatIds를 더함, 아래 #164 행)을 보내고 204를 성공으로, 오류는 code를 담은 ApiError로 본다. 내 예매·예매 상세의 giftedBy를 읽는다 | 프론트 | 작성(`frontend/src/api/reservations.test.ts`, `frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 안내 문구(7.6, #110) | 새 code 세 개(REGIFT_NOT_ALLOWED, RECIPIENT_NOT_FOUND, GIFT_TO_SELF)의 문구가 명세와 같다(오류 코드 표와 함께 백엔드 Issue가 더함) | 프론트 | 작성(`frontend/src/api/errorMessages.test.ts`) |
| 안내 문구(7.6, #118) | CONNECTION_LIMIT_EXCEEDED의 문구가 명세와 같다(오류 코드 표와 함께 백엔드 Issue가 더함) | 프론트 | 작성(`frontend/src/api/errorMessages.test.ts`) |
| 공통 헤더(7.8) | 로그인 전에는 커튼콜(공연 목록)·내 예매·로그인 링크를, 로그인한 뒤에는 로그인 대신 로그아웃 버튼을 보여 준다 | 프론트 | 작성(`frontend/src/components/Header.test.tsx`) |
| 공통 헤더(7.8) | 로그인하면 헤더가 바로 로그아웃으로 바뀐다 | 프론트 | 작성(`frontend/src/components/Header.test.tsx`) |
| 공통 헤더(7.8) | 헤더의 로그인을 눌러 로그인하면 보던 화면(쿼리 포함)으로 돌아온다 | 프론트 | 작성(`frontend/src/components/Header.test.tsx`) |
| 공통 헤더(7.8) | 로그인 화면에도 헤더가 있고, 로그인 링크는 지금 화면으로 표시되며(`aria-current="page"`) 눌러도 돌아갈 화면을 잃지 않는다 | 프론트 | 작성(`frontend/src/components/Header.test.tsx`) |
| 로그아웃(7.8) | 로그아웃을 누르면 토큰을 지우고 공연 목록(/)으로 가며, 헤더가 로그인으로 바뀌고 안내 문구는 없다(공연 목록에서 눌러도 같다) | 프론트 | 작성(`frontend/src/components/Header.test.tsx`) |
| 공통 헤더(7.8, #87) | 로그인 전에는 로그인 옆에 회원가입 링크(/signup)를, 로그인한 뒤 저장된 닉네임이 있으면 로그아웃 옆에 "OO님"을 보여 주고 로그인·회원가입 링크는 없다. 저장된 닉네임이 없으면 "OO님" 없이 로그아웃만 보인다 | 프론트 | 작성(`frontend/src/components/Header.test.tsx`) |
| 공통 헤더(7.8, #87) | 로그인하면 응답의 닉네임을 저장해 바로 "OO님"을 보여 주고, 로그아웃하면 닉네임도 지워 "OO님"이 사라진다 | 프론트 | 작성(`frontend/src/components/Header.test.tsx`) |
| 공통 헤더(7.8, #87) | 긴 닉네임도 전체 "OO님"이 화면 읽기 프로그램에 읽히고 마우스를 올리면(title) 전체가 보인다. 회원가입 화면에서는 회원가입 링크가 지금 화면으로 표시된다 | 프론트 | 작성(`frontend/src/components/Header.test.tsx`) |
| 오류 형식(3.1) | 오류 응답이면 상태와 `code`를 호출한 쪽에 넘기고, `code`가 없거나 오류 코드 표에 없거나 본문이 JSON이 아니면 `INTERNAL_ERROR`로 본다 | 프론트(API 클라이언트) | 작성(`frontend/src/api/client.test.ts`) |
| 안내 문구(7.6) | 루트 `CLAUDE.md` 오류 코드 표의 모든 code와 응답 없음에 명세와 같은 문구가 있다 | 프론트 | 작성(`frontend/src/api/errorMessages.test.ts`) |
| 안내 문구(7.6, #102) | REFUND_FAILED·CANCEL_DEADLINE_PASSED의 문구가 명세와 같다(#104가 오류 코드 표와 함께 더했다) | 프론트 | 작성(`frontend/src/api/errorMessages.test.ts`) |
| 시연 안내 배너(7.5) | 공연 목록·로그인·좌석 선택·결제·내 예매 화면 맨 위(공통 헤더 위)에 '시연용 서비스입니다. 실제 결제는 이루어지지 않습니다.'를 보여 주고, 로그인 화면으로 보낸 뒤와 라우터 오류 화면(없는 경로)에도 보인다 | 프론트 | 작성(`frontend/src/components/DemoBanner.test.tsx`) |
| 시연 안내 배너(7.5) | 실제 앱(App)은 배너를 공통 헤더 위에 그린다 | 프론트 | 작성(`frontend/src/App.test.tsx`) |
| 스테이징 안내 배너(7.5, #143) | 서버 종류가 staging이면 모든 화면 맨 위(시연 안내·공통 헤더 위)와 라우터 오류 화면에 '개발 중인 테스트 서버입니다. 데이터가 초기화될 수 있습니다.'와 운영 사이트로 가는 '실제 서비스로 가기' 링크를 이름 '테스트 서버 안내'인 영역으로 보여 준다. production, 채우지 않은 틀(개발 서버·E2E), 빈 값, 대소문자가 다른 값, 표시가 없는 문서에서는 보이지 않고 시연 안내만 있다. index.html에 서버 종류 자리가 있다 | 프론트 | 작성(`frontend/src/components/StagingBanner.test.tsx`) |
| 디자인 토큰(#143) | 스테이징 안내 배너의 글자·링크색(`--color-on-staging`)과 주황 바탕(`--color-staging`)이 본문 대비 4.5:1을 넘는다 | 프론트 | 작성(`frontend/src/styles/tokens.test.ts`) |
| 화면 공통(7.5, #84) | 360px 폭에서 공연 목록(로그인 전후)·로그인·공연장마다의 좌석 선택·결제·예매 완료·내 예매·없는 경로에 가로 스크롤(문서, 안에서 가로로 스크롤하는 상자)이 없다(결정 0285) | E2E | 작성(`e2e/tests/responsive.spec.ts`) |
| 화면 공통(7.5·7.12, #102) | 360px 폭에서 예매 상세(티켓 카드, 버튼 세 개가 한 줄)와 좌석 보기 창에 가로 스크롤이 없다(시나리오 5에 더함). 공연장마다 보고, 티켓 카드가 무대에 잘리지 않으며, 확인 창도 잰다(#108) | E2E | 작성(`e2e/tests/responsive.spec.ts`) |
| 화면 공통(7.5·7.12, #110) | 360px 폭에서 선물 창의 두 단계와 '…님이 보낸 선물'이 있는 티켓 카드·내 예매 카드, 아래 안내 네 줄에 가로 스크롤이 없다(시나리오 5에 더함). 10자 닉네임의 보낸 사람·받는 사람으로 공연장마다 보고, 1단계는 칸 아래 문구가 뜬 뒤도, 꼬리표가 카드·무대에 잘리지 않으며, 내 예매의 선물 안내와 받은 예매의 확인 창도 잰다(#116) | E2E | 작성(`e2e/tests/responsive.spec.ts`) |
| 화면 공통(7.5·7.2, #118) | 360×740 폭의 좌석 선택 화면에서 끊김 안내(배치도 위)와 두 줄 안내(다른 안내 + 잡힘 안내, 아래 고정 바 안)가 가로로 넘치거나 잘리지 않는다(시나리오 5에 더함) | E2E | 작성(`e2e/tests/responsive.spec.ts`) |
| 공연 목록·작품 화면(7.5·7.7·7.11, #97) | 360px 폭에서 실제 백엔드의 작품 수만큼 작품 카드가 있고, 작품 카드와 작품마다 작품 화면의 날짜 버튼·시간 버튼이 화면 폭을 넘거나 글자가 상자보다 길지 않으며, 작품 화면에 가로 스크롤이 없다 | E2E | 작성(`e2e/tests/responsive.spec.ts`) |
| 작품 화면(7.5·7.11, #127) | 360px 폭에서 작품마다 작품 화면의 시간 버튼 이름에 남은 좌석 수('…석(남은 좌석 …)' 또는 '매진')가 있고, 좌석 수가 붙은 시간 버튼이 화면 폭을 넘거나 글자가 상자보다 길지 않다(시나리오 5) | E2E | 작성(`e2e/tests/responsive.spec.ts`) |
| 작품 화면(7.5·7.11, #100) | 360px 폭에서 작품마다 작품 화면의 포스터 줄에 작품 수만큼 포스터가 있고, 줄 안에서만 옆으로 넘기며(문서 전체는 가로 스크롤 없음) 줄 상자는 화면 폭 안이고, 끝까지 넘기면 마지막 포스터가 다 보인다 | E2E | 작성(`e2e/tests/responsive.spec.ts`) |
| 공통 헤더(7.8, #84) | 360px 폭에서 로그인 전('커튼콜'·'내 예매'·'로그인')과 로그인 뒤('로그아웃') 모두 헤더 항목이 한 줄에 있다(결정 0281) | E2E | 작성(`e2e/tests/responsive.spec.ts`) |
| 화면 공통·공통 헤더(7.5·7.8, #87) | 360px 폭에서 회원가입 화면(처음, 칸 아래 문구가 뜬 뒤)에 가로 스크롤이 없고 헤더('로그인'·'회원가입')가 한 줄이다. 10자 한글 닉네임으로 로그인하면 헤더가 한 줄이고 가로 스크롤이 없으며 닉네임만 줄고 '님'은 남는다. 1280px에서는 닉네임이 줄지 않는다(결정 0291) | E2E | 작성(`e2e/tests/responsive.spec.ts`) |
| 공통 헤더·로그인(6.1·7.8, #92) | 화면으로 가입한 계정으로 로그아웃하면 "OO님"이 사라지고, 같은 계정으로 화면에서 다시 로그인하면 같은 "OO님"(입력한 대소문자 그대로)이 보인다. 돌아갈 화면 없이 가입하면 공연 목록으로 간다(시나리오 7, 실제 서버) | E2E | 작성(`e2e/tests/signup.spec.ts`) |
| 좌석 선택 화면(7.2·7.5, #89) | 360×640 폭에서 공연장마다, 맨 위와 끝까지 스크롤한 뒤 모두 '선택한 좌석'·'합계'·'좌석 선택 완료'(아래 고정 바)가 화면 안에 다 보이고, 좌석을 고르면 바의 글자가 바로 바뀌며, 끝까지 스크롤하면 마지막 줄 좌석이 바에 가려지지 않는다(결정 0300·0302) | E2E | 작성(`e2e/tests/responsive.spec.ts`) |
| 공연 목록 화면(7.5·7.7, #89·#97) | 실제 백엔드가 준 posterUrl(포스터가 있는 작품 카드마다)의 포스터 그림을 실제로 불러온다(다 받았고 그림 크기가 0이 아니며 주소가 그대로) | E2E | 작성(`e2e/tests/poster.spec.ts`) |
| 공연 목록·작품 화면(7.7·7.11, #97) | 실제 백엔드의 작품 목록대로 작품 카드가 API 순서로 있고 카드는 그 작품 화면 링크다. 작품 화면의 날짜 띠는 회차가 있는 한국 날짜 수만큼이고 처음은 첫 날이며, 마지막 날을 고르면 시간 버튼이 그날 회차를 순서대로 가리킨다(시나리오 8) | E2E | 작성(`e2e/tests/works-list.spec.ts`) |
| 작품 화면(7.11, #127) | 실제 백엔드의 작품 화면에서 마지막 날의 시간 버튼마다 작품 목록 API의 남은 좌석 수가 글자와 이름으로 보이고, 다른 사용자(`request` 픽스처)가 마지막 회차의 2석을 선점한 뒤 작품 화면을 다시 열면 2 줄어든다(시나리오 8) | E2E | 작성(`e2e/tests/works-list.spec.ts`) |
| 작품 화면(7.11, #100) | 실제 백엔드의 작품 화면에서 포스터 줄이 작품 목록 API 순서이고, 다른 작품의 포스터를 누르면 그 작품의 같은 날짜(그 작품의 첫 날이 아닌 날)가 골라지고 시간 버튼이 그날 그 작품의 회차이며, 뒤로·앞으로가기는 작품과 날짜를 함께 되돌리고, 시간을 누르면 그 회차의 좌석 선택 화면, 뒤로 돌아오면 날짜 그대로다(시나리오 9) | E2E | 작성(`e2e/tests/works-list.spec.ts`) |
| 공통 컴포넌트(#84) | Button: 글자가 이름인 버튼이고 누르면 onClick, type을 주지 않으면 button이라 폼을 제출하지 않고 type="submit"이면 제출, 비활성이면 누를 수 없음, 나머지 속성을 넘김 | 프론트 | 작성(`frontend/src/components/Button.test.tsx`) |
| 공통 컴포넌트(#84) | TextField: 라벨로 입력을 찾고 값이 onChange로 전달, 입력 속성을 넘김, 도움말·오류는 입력의 설명이고 오류면 aria-invalid, 여러 개여도 라벨이 각자의 입력을 가리킴 | 프론트 | 작성(`frontend/src/components/TextField.test.tsx`) |
| 공통 컴포넌트(#87) | TextField: ref는 입력 요소를 가리켜 화면이 그 칸으로 커서를 옮길 수 있다 | 프론트 | 작성(`frontend/src/components/TextField.test.tsx`) |
| 공연 포스터(#84) | Poster: posterUrl이 있으면 그 이미지, null·빈 문자열이면 기본 이미지, 불러오지 못하면 기본 이미지로 바꾸고 기본 이미지마저 실패해도 끝없이 바꾸지 않으며, 주소가 바뀌면 다시 시도한다 | 프론트 | 작성(`frontend/src/components/Poster.test.tsx`) |
| 공연 포스터(#84) | posterUrl로 오는 네 경로(#96에서 둘을 더함)와 기본 이미지 파일이 있고, 모든 포스터가 3:4 SVG(viewBox 0 0 600 800)이며 스크립트·이벤트 속성·외부 참조가 없고 접근성 제목이 있다(결정 0286) | 프론트 | 작성(`frontend/src/components/posterFiles.test.ts`) |
| 운영 웹 이미지(7.9) | 화면 경로(새로 고침, 없는 경로 포함)는 index.html, 산출물은 파일 그대로(없으면 404), /api만 경로·쿼리·메서드·헤더·본문 그대로 백엔드로 넘기고 /actuator는 넘기지 않는다. 보안 헤더 두 가지는 값이 하나씩이고, 백엔드가 꺼지면 code 없는 502, 사이트 주소를 주면 HTTPS로 응답하고 HTTP는 HTTPS로 보낸다 | 운영 이미지(Docker, 흉내 백엔드) | 작성(`frontend/scripts/check-image.sh`) |
| 운영 웹 이미지(7.9) | 공연 포스터 다섯 장(`/posters/...`, #96에서 둘을 더함)은 `image/svg+xml`·`no-cache`·`nosniff`로 파일 그대로 주고 없는 포스터는 index.html이 아니라 404, Pretendard 글꼴 조각(`/assets/*.woff2`)은 `font/woff2`·1년 캐시(#84, 결정 0283·0286) | 운영 이미지(Docker, 흉내 백엔드) | 작성(`frontend/scripts/check-image.sh`) |
| 운영 웹 이미지(7.9, #143) | (백엔드가 꺼진 뒤의 스테이징 502 포함) 서버 종류 기본값(production)이면 화면 경로의 index.html에 `content="production"`이 채워지고(채우지 않은 틀이 남지 않음, 채운 뒤에도 gzip) 화면·산출물·포스터·API에 `X-Robots-Tag`가 없다. `CURTAINCALL_ENVIRONMENT=staging`이면 `content="staging"`이고 화면·산출물·포스터(없는 포스터 포함)·API 응답에 `X-Robots-Tag: noindex, nofollow`가 하나씩 붙으며 /api 프록시·보안 헤더는 같다 | 운영 이미지(Docker, 흉내 백엔드) | 작성(`frontend/scripts/check-image.sh`) |
| 운영 웹 이미지(7.9, #118) | 좌석 알림 응답(`text/event-stream`)을 모아 두거나 압축하지 않고 흘려보낸다: 흉내 백엔드가 연결을 연 채 보낸 이벤트가 연결이 닫히기 전에 도착하고, `Accept-Encoding: gzip`이어도 `Content-Encoding`이 없다 | 운영 이미지(Docker, 흉내 백엔드) | 작성(`frontend/scripts/check-image.sh`) |
| 토큰 저장(3.2) | 액세스 토큰을 `localStorage`에 저장하고 읽고 지운다 | 프론트 | 작성(`frontend/src/auth/tokenStorage.test.ts`) |
| 토큰 저장(3.2) | 토큰을 저장하거나 지우면 구독한 함수에 알리고, 구독을 끊으면 알리지 않는다(헤더가 바로 바뀌는 데 쓴다) | 프론트 | 작성(`frontend/src/auth/tokenStorage.test.ts`) |
| 닉네임 저장(7.8, #87) | 토큰과 함께 저장한 닉네임을 읽고 localStorage에 남는다. 저장한 적이 없으면 null, 닉네임 없이(또는 빈 닉네임으로) 토큰만 저장하면 전의 닉네임을 지우고, 토큰을 지우면 닉네임도 지운다. 함께 저장하면 한 번만 알리고 그때 둘 다 바뀌어 있다 | 프론트 | 작성(`frontend/src/auth/tokenStorage.test.ts`) |
| 기본 흐름(1) | 로그인 → 공연 선택 → 좌석 2석 선점 → 결제 → 예매 완료 → 내 예매에 같은 좌석(시나리오 1) | E2E | 작성(`e2e/tests/booking.spec.ts`) |
| 결제 준비(6.7, #145) | 결제 준비는 201 { orderId(UUID v4), orderName '{제목} {좌석 수}석', amount, gateway, clientKey }이고 결제 행이 READY로 생기며 선점·좌석은 그대로이고 좌석 알림을 보내지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentPrepareApiTest.java`, `backend/src/test/java/com/curtaincall/seatevent/SeatEventNotificationTest.java`) |
| 결제 준비(6.7, #145) | 결제 준비 오류는 401 → 400 → 404 → 409 PERFORMANCE_STARTED → 409 HOLD_EXPIRED 순서로 처음 걸린 하나만 돌려주고, 오류면 결제 행을 만들지 않는다. 한 선점에 두 번 준비하면 다른 주문 번호다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentPrepareApiTest.java`) |
| 결제 준비(6.7, 결정 0571) | orderName은 100자를 넘으면 제목을 잘라 100자에 맞춘다(100자는 그대로) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/payment/domain/OrderNameTest.java`, `backend/src/test/java/com/curtaincall/payment/api/PaymentPrepareApiTest.java`) |
| 결제 준비(6.7.5, #145) | gateway는 prod 프로필이면 TOSS와 TOSS_CLIENT_KEY 값, 그 밖이면 FAKE와 clientKey null이다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentPrepareApiTest.java`, `backend/src/test/java/com/curtaincall/ProdProfileTest.java`, `backend/src/test/java/com/curtaincall/payment/infra/TossKeysTest.java`, `backend/src/test/java/com/curtaincall/payment/infra/FakeTossPaymentsTest.java`) |
| 결제 승인(6.7, #145) | 결제 승인 오류는 표의 순서로 처음 걸린 하나만 돌려준다(401 → 400 → 저장된 응답 → 404 → 409 PERFORMANCE_STARTED → 409 HOLD_EXPIRED → 400 금액 불일치 → 402 → 502) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmApiTest.java`) |
| 결제 승인(6.7, #145) | orderId는 토스 형식 6자·64자를 받고 5자·65자·허용 밖 문자는 400, paymentKey는 200자를 받고 201자·ASCII 출력 문자 밖은 400, amount는 0·음수·JSON 정수가 아니면 400이다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmApiTest.java`) |
| 결제 승인(6.7, #145) | 요청 amount가 준비한 금액과 다르면 400 INVALID_INPUT이고 토스 승인을 부르지 않으며 저장하지 않는다(같은 주문을 맞는 금액으로 다시 보내면 201) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmApiTest.java`) |
| 결제 승인(6.7, #145) | 승인되면 결제는 SUCCEEDED(paymentKey, approvedAt, reservationId), 선점은 PAID, 좌석은 SOLD이고 예매가 생긴다. 토스 거절이면 결제 FAILED, 선점·좌석·만료 시각은 그대로다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/api/PaymentConfirmApiTest.java`, `backend/src/test/java/com/curtaincall/payment/domain/PaymentTest.java`) |
| 토스 연동(결정 0571) | 토스 응답을 우리 응답으로: 승인은 DONE이고 금액·주문 번호가 같으면 승인, 키 문제(UNAUTHORIZED_KEY, INVALID_API_KEY)는 500, 그 밖의 4xx는 402, 5xx·시간 초과·연결 실패·읽을 수 없는 응답은 502, ALREADY_PROCESSED_PAYMENT는 조회로 판정. 취소는 CANCELED·ALREADY_CANCELED_PAYMENT를 승인으로 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/payment/infra/TossPaymentsClientTest.java`) |
| 토스 연동(결정 0571) | 토스 호출은 연결 3초·응답 20초 시간 제한이고 한 요청 안에서 다시 부르지 않는다(가짜 HTTP 서버) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/payment/infra/TossPaymentsClientTest.java`) |
| 토스 키(6.7.5, #145) | prod 프로필은 TOSS_CLIENT_KEY·TOSS_SECRET_KEY가 없거나 비었거나 test_ck_·test_sk_로 시작하지 않으면(live_ 포함) 뜨지 않는다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/payment/infra/TossKeysTest.java`, `backend/src/test/java/com/curtaincall/ApplicationProfilesTest.java`) |
| 토스 키(6.7.5, #145) | 서버용 키는 로그와 오류 응답에 나오지 않는다(토스가 거절·오류를 줄 때 포함) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/payment/infra/TossPaymentsClientTest.java`, `backend/src/test/java/com/curtaincall/payment/infra/TossKeysTest.java`) |
| 주문 정리(6.7.4, #145) | READY인 결제 중 선점 expiresAt + 1분이 지난 것만 토스에 조회하고, 토스에서 승인돼 있으면 전액 취소한 뒤 CLOSED, 아니면 CLOSED, 조회·취소가 실패하면 READY로 남아 다음 번에 다시 한다. 선점·좌석·예매는 바꾸지 않는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/OrderCleanupTest.java`, `backend/src/test/java/com/curtaincall/payment/infra/OrderCleanupSchedulerTest.java`) |
| 주문 정리(6.7.4, #145) | 승인이 결제 행을 잡고 있는 동안 정리는 기다렸다가 SUCCEEDED를 보고 건너뛰고, 토스 결제를 취소하지 않는다(가짜 토스 래치) | 백엔드 통합(동시성) | 작성(`backend/src/test/java/com/curtaincall/payment/OrderCleanupTest.java`) |
| 예전 예매(2.2, 6.7.3, #145) | 예전 결제(orderId·paymentKey 없음)의 예매도 내 예매·예매 상세·선물이 지금처럼 되고, 받은 사람이 취소해도 토스 없이 204다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationCancelApiTest.java`) |
| 결제 스키마(2.1, #145) | 결제 행의 orderId는 유일하고(NULL은 여럿), 마이그레이션 뒤 예전 결제 행은 orderId·paymentKey 없이 그대로 남는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/payment/domain/TossPaymentSchemaTest.java`) |
| 가짜 토스(6.7.2, #145) | 가짜 토스는 기본으로 어떤 paymentKey든 승인·취소를 승인하고, 조작(거절, 결과 모름 두 갈래, 예외, 같은 토스 멱등 키의 같은 응답, 호출 횟수, 받은 요청, 래치, 조회 지정, 초기화)이 승인과 취소에 따로 걸린다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/payment/infra/FakeTossPaymentsTest.java`) |
| 결제 화면(7.3, #145) | '선택한 좌석은 5분 동안 잡아 둡니다…' 아래에 '테스트 결제라 실제로 돈이 나가지 않습니다.'를 평범한 글씨로 보여 주고, 예매 완료에서는 두 안내를 지운다 | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 결제 화면(7.3, #145) | '결제하기'는 결제 준비(holdId)를 보내고, gateway가 TOSS면 응답의 clientKey로 SDK를 불러 카드 결제창을 orderId·orderName·amount와 successUrl `/holds/{holdId}?payment=success`·failUrl `/holds/{holdId}?payment=fail`로 연다(SDK 흉내) | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 결제 화면(7.3, 결정 0574) | gateway가 FAKE면 토스 SDK를 불러오지 않고 가짜 결제창(제목 '가짜 결제창', 안내, 주문 이름, 금액, '승인'·'카드 거절'·'결제 취소')을 열고, 세 버튼과 Esc가 정한 값을 붙여 돌아올 주소로 간다 | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 결제 화면(7.3, 결정 0574) | 토스 SDK를 불러오지 못하거나 결제창 열기가 오류로 끝나면 PAYMENT_GATEWAY_ERROR 문구를 보여 주고 '결제하기'를 다시 누를 수 있다 | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 결제 화면(7.3, 결정 0590) | 토스 결제창을 여는 호출이 구매자 취소(USER_CANCEL, PAY_PROCESS_CANCELED)로 끝나면 결제창을 열지 못한 것이 아니라 '결제를 취소했습니다.'이고, TOSS인데 clientKey가 없으면 SDK를 부르지 않고 PAYMENT_GATEWAY_ERROR 문구다 | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 결제 화면(7.3, 결정 0592) | 토스 SDK를 10초 안에 불러오지 못하면 PAYMENT_GATEWAY_ERROR 문구를 보여 주고 '결제하기'를 다시 누를 수 있으며 떠날 수 있고, 늦게 불러와도 결제창을 열지 않는다 | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 결제 화면(7.3, 결정 0592) | 결제창이 이미 쿼리가 있는 돌아올 주소에 결과를 '?'로 이어 붙여도(성공·실패) 결과를 읽는다 | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 결제 화면(7.3, #145) | 결제 준비 응답 409 HOLD_EXPIRED·409 PERFORMANCE_STARTED·404·그 밖의 오류와 응답 없음을 지금 결제 응답과 같게 처리한다 | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 결제 화면(7.3, #145) | 성공으로 돌아오면 버튼을 누르지 않아도 승인을 한 번만 보내고(StrictMode에서도), 201이면 예매 완료를 보여 주며(선점 조회가 404여도), 처리 뒤 주소에서 결과를 지운다(replace, 해제 요청 없음). 세 값 중 하나라도 없으면 승인을 보내지 않는다 | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 결제 화면(7.3, #145) | 승인 응답 402면 PAYMENT_FAILED 문구, 404·409 PERFORMANCE_STARTED는 결제 준비와 같게, 400이면 code 문구이고 '결제하기'로 새 주문을 준비할 수 있다 | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 결제 화면(7.3, 결정 0574) | 승인이 502·500·응답 없음이면 code별 문구와 '결제하기' 자리의 '다시 시도', '뒤로 가기'를 보여 주고, '다시 시도'는 같은 세 값으로 다시 보내며 그동안 주소의 결과를 지우지 않는다 | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 결제 화면(7.3, 결정 0570) | 실패로 돌아와 code가 PAY_PROCESS_CANCELED면 '결제를 취소했습니다.'(`role="status"`), 그 밖의 code면 PAYMENT_FAILED 문구이고, 둘 다 승인을 보내지 않으며 '결제하기'로 다시 결제할 수 있고 토스 message는 보여 주지 않는다. 선점이 EXPIRED면 HOLD_EXPIRED 처리다 | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 결제 화면(7.3, #145) | 결제 준비·승인 요청 중에는 이동을 막고, 결제창으로 가는 것·돌아오는 것·가짜 결제창 버튼의 이동·주소의 결과 지우기는 해제를 보내지 않는다. 승인 결과를 모를 때 '뒤로 가기'는 해제한다 | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 안내 문구(7.6, #145) | PAYMENT_GATEWAY_ERROR에 '결제 서비스에서 응답을 받지 못했습니다. 잠시 후 다시 시도해 주세요.'가 있다(오류 코드 표에 더해진 뒤 errorMessages.test가 본다) | 프론트 | 작성(`frontend/src/api/errorMessages.test.ts`) |
| 결제(7.3, #145) | 결제하는 흐름(시나리오 1·10·11 등)은 '결제하기' 뒤 가짜 결제창의 '승인'을 눌러 예매 완료에 닿는다(실제 서버, 가짜 토스) | E2E | 작성(`e2e/tests/booking.spec.ts`, `e2e/tests/signup.spec.ts`, `e2e/tests/reservation-cancel.spec.ts`, `e2e/tests/reservation-gift.spec.ts`, `e2e/tests/responsive.spec.ts`, API 도우미 `e2e/tests/support/api.ts`) |
| 결제창 취소·카드 거절(7.3, #145) | 가짜 결제창의 '결제 취소' → '결제를 취소했습니다.' → 같은 좌석으로 '결제하기' → '카드 거절' → PAYMENT_FAILED 문구 → '결제하기' → '승인' → 예매 완료, 내 예매에 예매 하나(시나리오 13, 실제 서버, 가짜 토스. '결제하기'마다 새 주문이고 승인 요청은 '승인'한 주문으로 한 번, 결정 0600) | E2E | 작성(`e2e/tests/payment-retry.spec.ts`) |
| 대기열 API(6.17, #153) | 줄 서기·순서 확인의 응답은 status와 ahead뿐이고(입장 인원·순번·입장 만료 시각 없음), 오류 순서(400, 404 공연 없음, 409, 503)를 따르며, 순서 확인은 줄에 없으면 404다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/QueueApiTest.java`) |
| 대기열 API(6.17, #153) | 나가기는 줄에 없어도, 시작한 공연이어도 204다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/QueueApiTest.java`) |
| 대기열 저장소(2.6, #153) | AOF를 켠 Redis를 다시 시작해도 기다림 순서와 입장이 남는다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/QueueRedisOutageTest.java`) |
| 대기열 저장소(2.6, #153) | 대기열 키에 공연 시작 + 1시간의 자동 만료가 걸린다(청소만, 판정은 주입한 시각) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/QueueApiTest.java`) |
| 대기열 저장소(2.6, #153) | Redis가 멈춰도 상태 확인(6.10)은 UP이고, 결제 승인 뒤 반납이 실패해도 결제 응답은 201이다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/queue/QueueRedisOutageTest.java`) |
| E2E 데이터 초기화(6.9, #153) | 초기화하면 Redis의 대기열 키도 지워진다(초기화 전의 입장이 남지 않는다) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/testsupport/TestDataResetApiTest.java`) |
| 입장 인원(2.5, #153) | 시드 뒤 모든 작품에 1 이상의 입장 인원이 있고, 한 작품만 나머지보다 작다(제목에 기대지 않는다) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/performance/PerformanceSeedTest.java`) |
| 대기 표시(7.13, #153) | 'ahead'가 1 이상이면 '입장을 기다리고 있습니다'·'내 앞에 1,204명'(쉼표)·'차례가 되면 좌석 선택 화면이 열립니다.', 0이면 '다음 차례입니다'·'앞사람이 좌석 선택을 마치면 바로 입장합니다.'이고, 배치도·요약·입장 안내 줄·입장 인원은 없다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.queue.test.tsx`) |
| 대기 표시(7.13, #153) | 3초마다 앞 응답 뒤에 순서를 확인하고(겹치지 않음), 탭이 다시 보이면 바로 확인한다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.queue.test.tsx`) |
| 대기 표시(7.13, #153) | 순서 확인이 503·응답 없음·500이면 표시를 그대로 두고 문구를 보여 준 뒤 3초 뒤 다시 확인하고, 확인이 되면 문구를 지운다. 줄 서기가 503·응답 없음이어도 3초 뒤 다시 보낸다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.queue.test.tsx`) |
| 대기 표시(7.13, #153) | 순서 확인이 404면 '오래 응답이 없어 줄에서 빠졌습니다.'와 '다시 줄 서기'·'나가기'를 보여 주고, '다시 줄 서기'는 줄 서기를 보낸다(결정 0630) | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.queue.test.tsx`) |
| 대기 표시(7.13, #153) | '대기 취소'는 나가기를 보내고(응답을 기다리지 않음) 작품 화면에서 왔으면 뒤로, 아니면 공연 목록으로 간다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.queue.test.tsx`) |
| 떠날 때의 반납(7.2, 7.3, 7.8, #153) | 좌석 선택 화면(대기 표시 포함)에서 앱 안의 다른 화면으로 가거나 로그아웃하면 나가기를 보내고, 결제 화면으로 가는 것·새로고침은 보내지 않는다(StrictMode에서 들어오자마자 보내지 않음) | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.queue.test.tsx`, `frontend/src/api/queue.test.ts`) |
| 떠날 때의 반납(7.3, #153) | 결제 화면에서 좌석 선택이 아닌 화면으로 가면 선점 해제 뒤 나가기를 보내고, '뒤로 가기'·뒤로가기로 좌석 선택에 가면 보내지 않으며, 승인된 뒤에는 보내지 않는다 | 프론트 | 작성(`frontend/src/pages/payment/PaymentPage.test.tsx`) |
| 입장이 끝났을 때(7.2, #153) | '다시 줄 서기' 뒤 줄이 없으면 빈 선택으로 바로 배치도가 열리고, 기다려야 하면 대기 표시로 바뀐다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.queue.test.tsx`) |
| 대기열과 입장(7.2, #156) | 줄 서기가 404면 공연 상세의 404처럼 문구와 '공연 목록' 링크를, 500 등 그 밖의 오류면 503처럼 문구를 보여 주고 3초 뒤 다시 줄을 선다(결정 0630의 2번) | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.queue.test.tsx`) |
| 대기열과 입장(7.2, #156) | 기다리다 입장해 다시 불러온 공연 상세가 그 밖의 오류면 처음 불러온 좌석으로 배치도를 열고 좌석 알림의 맞추기에 맡기며, 409면 시작한 공연으로 막는다(결정 0630의 3번) | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.queue.test.tsx`) |
| 대기 표시(7.13, #156) | '대기 취소'는 작품 화면의 시간 버튼으로 왔거나 로그인을 거쳐 왔어도 작품 화면으로 돌아간다(결정 0630의 4번) | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.queue.test.tsx`) |
| 대기열과 입장(7.2, #156) | 좌석이 하나도 없는 공연과 공연 상세가 오류인 공연은 줄을 서지 않고, 떠날 때 나가기도 보내지 않는다(결정 0631) | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.queue.test.tsx`) |
| 떠날 때의 반납(7.2, 7.8, #156) | 줄 서기 응답 전에 떠나도 곧바로 이동하고 나가기를 한 번만 보내며, 로그아웃은 줄 서기 응답을 기다리지 않고 토큰을 지우기 전에 보낸다(결정 0637) | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.queue.test.tsx`) |
| 떠날 때의 반납(3.3, 7.2, #156) | 공연 목록으로 떠난 뒤 나가기·줄 서기·순서 확인이 401이면 공연 목록에 그대로 있고 로그인만 지운다(결정 0632의 3번, 0634) | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.queue.test.tsx`) |
| 401 공통 처리(3.3, #156) | 로그인이 필요 없는 화면에서 받은 AUTH_REQUIRED는 토큰만 지우고 화면을 옮기지 않으며(헤더 '로그인'), 그 뒤 로그인이 필요한 화면에 가면 로그인 화면이다. 로그인이 만료된 채 좌석 선택에서 '내 예매'로 가면 로그인 화면이다(결정 0634) | 프론트 | 작성(`frontend/src/auth/AuthRequiredRedirect.test.tsx`, `frontend/src/pages/seat/SeatSelectPage.queue.test.tsx`) |
| 401 공통 처리(3.3, #156) | 로그인이 필요한 화면으로 옮겨 가는 바로 그 순간에 온 AUTH_REQUIRED도 옮겨 간 화면으로 판단해 로그인 화면으로 보낸다(결정 0635의 2번) | 프론트 | 작성(`frontend/src/auth/AuthRequiredRedirect.test.tsx`) |
| 대기열과 입장(7.2, #156) | 줄 서기가 실패해 다시 보내기를 기다리는 동안 문구 아래에 '나가기'가 있고, 처음 응답을 기다리는 동안에는 없다(결정 0632의 4번) | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.queue.test.tsx`) |
| 대기 표시(7.13, 7.5, #153) | 360px에서 대기 표시('내 앞에 1명', '다음 차례입니다')와 '대기 취소'가 가로 스크롤 없이 넘치거나 잘리지 않는다(시나리오 5, #159) | E2E | 작성(`e2e/tests/responsive.spec.ts`) |
| 대기열과 입장(7.2, 7.13, #159) | 줄 서기·순서 확인이 401인데 그사이 다른 탭에서 다시 로그인했으면(토큰이 바뀜) 새 로그인으로 곧바로 다시 보내 배치도·대기 표시를 이어 가고, 토큰이 보낸 때와 같으면 공통 처리가 지우지 않았어도 다시 보내지 않는다(결정 0640). 그사이 다른 탭에서 로그아웃했으면(토큰 없음) 로그인 화면으로 간다(결정 0645) | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.queue.test.tsx`, `frontend/src/pages/seat/SeatSelectPage.queueAuth.test.tsx`) |
| 대기열과 입장(7.2, #159) | 줄 서기 실패 중 '나가기'는 나가기(DELETE)를 보내고 공연 목록으로 간다 | 프론트 | 작성(`frontend/src/pages/seat/SeatSelectPage.queue.test.tsx`) |
| 내 예매(5, 6.8, #164) | 나눠 선물하고 남은 예매는 남은 좌석과 그 금액으로, 나눠 선물로 받은 예매는 받는 사람의 내 예매에 giftedBy와 따로 나오고(같은 사람에게 두 번 받으면 둘), reservedAt은 결제한 시각이라 같으면 id 내림차순이다. MyReservation에 splittable이 있다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`, `backend/src/test/java/com/curtaincall/reservation/api/ReservationApiTest.java`) |
| 예매 상세(5, 6.14, #164) | ReservationDetail의 splittable은 결제의 일부 취소 가능 여부가 false일 때만 false이고(예전 결제·값이 없는 토스 결제는 true), 결제 응답(Reservation)에는 없다. 나눠 선물로 받은 예매의 상세는 새 예매번호·그 예매의 amount·결제한 시각의 reservedAt이다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`, `backend/src/test/java/com/curtaincall/reservation/api/ReservationDetailApiTest.java`) |
| 예매번호(2.1, #164) | 나눠 선물로 생긴 예매의 예매번호는 원래 예매의 reservedAt(결제한 시각)의 한국 날짜로 시작하고 다른 모든 예매와 다르며, 원래 예매의 번호는 그대로다(결제가 15:00Z 1초 전이면 그 날짜) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`) |
| 예매 스키마(2.1, #164) | 새 마이그레이션 뒤 기존 예매는 모두 결제(payment_id)를 가리키고(payments.reservation_id로 채움, 취소한 예매 포함), 원래 예매만 선점 하나에 예매 하나 유니크가 걸리며, 나눠 선물로 생긴 예매는 원래 예매를 가리키고 같은 선점을 가리킬 수 있다. 판매 좌석 유니크(취소하지 않은 예매의 좌석)는 좌석을 옮긴 뒤에도 지켜진다(결정 0661) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/domain/SplitReservationMigrationTest.java`, `backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`) |
| 결제 승인(6.7, #164) | 토스 승인 응답의 isPartialCancelable(true·false·없음)을 결제 행에 그대로 저장하고, 저장한 201 응답의 모양은 바뀌지 않는다(결정 0662) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`, `backend/src/test/java/com/curtaincall/reservation/api/ReservationApiTest.java`) |
| 토스 연동(6.7.3, #164) | 나뉜 예매의 결제 취소는 본문에 cancelAmount(그 예매의 금액)와 cancelReason, 헤더에 그 예매의 토스 멱등 키를 담고, 나뉘지 않은 예매는 cancelAmount가 없다. NOT_CANCELABLE_PAYMENT면 GET /v1/payments/{paymentKey}로 조회하고, IDEMPOTENT_REQUEST_PROCESSING은 결과 모름이다(가짜 HTTP 서버) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/payment/infra/TossPaymentsClientTest.java`) |
| 가짜 토스(6.7.2, #164) | 가짜 토스는 결제마다 남은 금액을 두어 cancelAmount만큼(없으면 남은 금액 전부) 취소하고, 남은 금액보다 크면 NOT_CANCELABLE_AMOUNT, 0이면 ALREADY_CANCELED_PAYMENT, 일부 취소가 안 되는 결제의 일부 취소는 NOT_ALLOWED_PARTIAL_REFUND로 거절한다. 승인 응답에 isPartialCancelable(테스트가 정함, 기본 true)을 담고 받은 cancelAmount를 남긴다(구현 전 설계 메모, 결정 0650·0662) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/payment/infra/FakeTossPaymentsTest.java`) |
| 되돌리기 호환(결정 0671·0674, #166) | 직전 판 백엔드가 나뉜 원래 예매를 전액 취소해 결제가 REFUNDED가 된 뒤에도 받는 사람이 나뉜 예매를 취소하면 204이고(토스는 이미 취소된 결제), 예매 CANCELED·좌석 AVAILABLE·결제 REFUNDED 그대로다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`) |
| 예매 취소(6.13, 결정 0674, #166) | 결제를 찾을 수 없는 예매(예매의 결제 열이 비었고 그 예매를 가리키는 결제도 없음)의 취소는 500 INTERNAL_ERROR이고 예매는 그대로이며, 없는 예매는 404 NOT_FOUND다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/reservation/api/ReservationSplitGiftApiTest.java`) |
| 토스 연동(6.7.3, 결정 0674, #166) | 승인의 ALREADY_PROCESSED_PAYMENT가 승인이면 조회한 결제의 isPartialCancelable(false·true·없음)을 승인 결과에 담고, 조회 결과에도 담는다. NOT_CANCELABLE_PAYMENT 뒤 조회한 결제의 balanceAmount가 0이면 PARTIAL_CANCELED여도 취소, 남은 금액이 있으면 거절이다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/payment/infra/TossPaymentsClientTest.java`) |
| 예매 상세 화면(7.12, #164) | 아래 안내 목록의 두 줄이 '취소하면 이 예매의 금액이 환불됩니다.'와 '공연 시작 전까지 다른 회원에게 닉네임으로 좌석을 골라 선물할 수 있습니다. 선물받은 예매는 다시 선물할 수 없습니다.'다(결제 금액 전액 문구 없음. 위 #102·#110 안내 목록 행을 #167에서 이것으로 고쳤다) | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 예매 상세 화면(7.12, #164) | 나눠 선물 뒤의 '…님에게 A3, A4를 선물했습니다.'는 다음 취소·선물 요청을 보내면 지우고, 다시 불러오기가 실패하면 불러오기 오류 문구 위에 그대로 둔다 창을 열기만 해서는 지우지 않는다 | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 앱 안의 창(7.12, 결정 0380, #164) | 선물 창의 '선물할 좌석'은 이름이 있는 묶음(role="group")이고 좌석 버튼은 Tab으로 차례로 가며 Space·Enter로 고르고, 창의 Tab 가두기와 Esc는 지금과 같다 Enter는 좌석을 고를 뿐 '다음'을 누르지 않는다 | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`) |
| 예매 API 함수(6.13, 6.15, #164) | 예매 선물은 { recipientNickname, seatIds }, 예매 취소는 { seatIds }를 본문으로 보내고 204를 성공으로 본다. 내 예매·예매 상세의 splittable을 읽는다(위 #110 선물 함수 행을 #167에서 이것으로 고쳤다) | 프론트 | 작성(`frontend/src/api/reservations.test.ts`) |
| 화면 공통(7.5·7.12, #164) | 360px 폭에서 선물 창 1단계(좌석 버튼 4개와 닉네임 칸, '선물할 좌석을 골라 주세요.'가 뜬 뒤 포함)와 2단계(보내는 좌석·내게 남는 좌석 두 줄), 나눠 선물 뒤 상세의 선물 안내에 가로 스크롤이 없다(시나리오 5에 더함). #116의 360px 선물 테스트를 4석 예매로 바꿔 한 테스트로 쟀다(#170, 결정 0691) | E2E | 작성(`e2e/tests/responsive.spec.ts`) |
| 로그인(6.1, #173) | 로그인 응답의 staff는 직원이면 true, 회원이면 false이고, 회원가입 응답의 staff는 늘 false다. 마침표가 든 직원 아이디(staff.demo)로 로그인할 수 있다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/api/LoginApiTest.java`, `backend/src/test/java/com/curtaincall/auth/api/SignupApiTest.java`) |
| 입장 처리할 회차(6.18, #173) | 회차 목록은 맡은 공연장의 회차 중 지금 한국 날짜가 공연 날인 회차만 startsAt 오름차순(같으면 id)으로 주고, 시작한 회차를 넣으며 다음 날·전날 회차와 맡지 않은 공연장의 회차는 빼고, 모든 공연장 직원은 모든 공연장이며 없으면 []다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/CheckInApiTest.java`) |
| 예매 상세(5, 6.8, 6.14, #173) | ReservationDetail에 entryCode와 checkedInAt(입장 전 null)이, MyReservation에 checkedInAt이 있고 entryCode는 없다. 입장 처리한 뒤의 checkedInAt은 CheckIn의 시각과 같다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/EntryCodeApiTest.java`, `backend/src/test/java/com/curtaincall/reservation/api/ReservationDetailApiTest.java`, `backend/src/test/java/com/curtaincall/reservation/api/ReservationApiTest.java`) |
| 입장 처리 스키마(2.1, 결정 0702, #173) | 새 마이그레이션 뒤 예매의 입장 코드는 비지 않고 모든 예매에서 고유하며, 입장 코드를 넣지 않은 예매 INSERT(직전 판 백엔드)도 기본값으로 입장 코드를 받는다. 지난 입장 코드·직원·맡은 공연장 표가 있다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/checkin/EntryCodeMigrationTest.java`) |
| 시드(2.5, #173) | local·e2e 시드에 직원 계정(staff.demo, 닉네임 '입장 직원', 모든 공연장)이 있고 로그인 응답의 staff가 true다. 회원 시드 계정은 staff가 false다. 그 닉네임으로 회원가입하면 400 INVALID_INPUT이다(가입 규칙 밖. 위 '시드(2.5)' 행의 가입 규칙 검사는 지금처럼 회원 시드 계정만 본다) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/E2eProfileAuthTest.java`) |
| 운영 시연 데이터(2.5, 결정 0702의 8번, #173) | prod 프로필에서 직원 계정(staff.demo, 닉네임 '입장 직원', 모든 공연장)이 들어가고 다시 실행해도 그대로이며, 같은 닉네임의 다른 계정이 있으면 마이그레이션이 실패한다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/ProdProfileTest.java`, `backend/src/test/java/com/curtaincall/ProdMigrationOrderTest.java`) |
| 오류 응답(3.1, 7.6, #173) | 새 code 8개(FORBIDDEN, CHECK_IN_CLOSED, TICKET_NOT_FOUND, TICKET_REPLACED, TICKET_CANCELED, WRONG_PERFORMANCE, ALREADY_CHECKED_IN, RESERVATION_CHECKED_IN)를 루트 CLAUDE.md의 오류 코드 표에 더하고, 백엔드 ErrorCode의 상태와 프론트엔드 문구가 그 표·명세 7.6과 같다(ErrorCodeTest, errorMessages.test.ts) | 백엔드 단위, 프론트 | 작성(`backend/src/test/java/com/curtaincall/common/api/ErrorCodeTest.java`, `frontend/src/api/errorMessages.test.ts`) |
| 되돌리기 호환(결정 0713, #175) | 이 판이 마이그레이션한 운영 DB에서, 직전 판(가장 큰 스키마 마이그레이션과 그 뒤 버전의 시연 데이터, 운영에 배포되지 않은 반복 마이그레이션을 모름)의 Flyway가 prod 설정 그대로 검증을 지나고 아무것도 실행하지 않으며, 시연 데이터의 반복 마이그레이션은 운영에 배포된 둘뿐이다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/ProdMigrationOrderTest.java`) |
| 입장 코드 로그(2.7, #175) | 입장 처리·선물·예매 상세의 응답과 거절(형식이 틀린 입장 코드의 400 포함)이 입장 코드(지금 값, 지난 값, 지어낸 값)를 로그(앱 DEBUG, 스프링 웹 TRACE)에 남기지 않고, 요청 오류 로그의 검증 실패 요약은 항목 이름만 담는다. 입장 코드를 담는 요청·응답 DTO의 toString은 입장 코드를 가린다(CC1-…) | 백엔드 통합, 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/checkin/EntryCodeLoggingTest.java`, `backend/src/test/java/com/curtaincall/common/api/RequestErrorLogSummaryTest.java`, `backend/src/test/java/com/curtaincall/reservation/domain/EntryCodeMaskTest.java`) |
| 입장 처리 판정(6.18, #175) | 표의 판정은 지난 입장 코드 → 취소 → 다른 회차 → 이미 입장 순서이고, 직원 권한은 익명은 거절, 직원만·직원이 아닌 회원만을 요청마다 직원 표로 가른다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/checkin/domain/TicketCheckTest.java`, `backend/src/test/java/com/curtaincall/staff/infra/StaffAuthorizationTest.java`) |
| 로그인 저장(7.1, 7.8, #173) | 로그인에 성공하면 staff를 토큰·닉네임과 함께 저장하고, staff가 없는 응답과 이 기능 전에 저장한 값은 false로 보며, 로그아웃·AUTH_REQUIRED에서 함께 지운다. 직원이 로그인하면 돌아갈 화면이 있어도 /staff로 간다 | 프론트 | 작성(`frontend/src/auth/tokenStorage.test.ts`, `frontend/src/api/auth.test.ts`, `frontend/src/pages/login/LoginPage.test.tsx`) |
| 헤더(7.8, #173) | 직원으로 로그인하면 헤더의 '내 예매' 대신 '입장 처리'(/staff 링크)를 두고, 회원이면 지금 그대로다 | 프론트 | 작성(`frontend/src/components/Header.test.tsx`) |
| 예매 상세 화면(7.12, #173) | 입장한 예매(checkedInAt 있음)는 QR 코드와 그 안내 대신 '입장 완료 · {일시}'를 보이고, 내 예매 목록에는 입장 완료를 보이지 않는다 | 프론트 | 작성(`frontend/src/pages/reservations/ReservationDetailPage.test.tsx`, `frontend/src/pages/reservations/MyReservationsPage.test.tsx`) |
| 직원 API 함수(6.18, #173) | 회차 목록은 GET /api/staff/performances, 입장 처리는 POST /api/staff/performances/{id}/check-ins에 { entryCode } 또는 { reservationNumber } 하나를 보내고 200 CheckIn을 성공으로, 오류는 code와 덧붙임(performance, checkedInAt)을 담은 ApiError로 본다 | 프론트 | 작성(`frontend/src/api/staff.test.ts`, `frontend/src/api/client.test.ts`) |
| 화면 공통(7.14, #186) | 360px 폭에서 회차 고르기에 공연장마다 같은 날 19:30·23:55 두 회차(회차 목록 응답에 더한 8개)가 있어도 가로 스크롤이 없고 회차 링크가 넘치지 않는다(시나리오 5) | E2E | 작성(`e2e/tests/responsive.spec.ts`의 R15 테스트) |
| 화면 공통(7.5·7.12·7.14, #173) | 360px 폭에서 예매 상세의 QR 코드 카드, 직원 화면의 회차 고르기와 입장 처리(결과가 뜬 뒤 포함)에 가로 스크롤이 없다(시나리오 5에 더함) | E2E | 작성(`e2e/tests/responsive.spec.ts`의 R15 테스트: QR 코드 카드, 회차 고르기(긴 제목·장소), 카메라 켬, 긴 '다른 회차' 거절, 회차 문제 거절의 '회차 바꾸기', 결정 0732의 5번) |

- 좌석 골라 선물하기(#164): 위 #164 행을 미작성으로 더했다. 백엔드 행은 백엔드 Issue, 프론트 행은 프론트엔드 Issue(#167에서 작성), 360px 행은 E2E Issue가 쓴다. 가짜 토스의 일부 취소는 판정을 스스로 하는 흉내 내는 실행기라 구현 전에 설계 메모를 쓴다(결정 0650).
- 토스 결제(#147): 위 '결제(6.7)' 백엔드 행은 결제 준비 → 결제 승인으로 바꿨다. '결제 화면(7.3)' 프론트 행 중 `POST /api/payments`(holdId)로 바로 결제하거나 멱등 키 헤더를 보는 행은 프론트엔드 Issue #148이 결제 준비 → 결제창 → 승인으로 바꿨다. 결제창 취소·카드 거절 E2E(시나리오 13)는 그 뒤 E2E Issue #150이 썼다(결정 0600).
- 입장 QR 코드와 입장 처리(#173): 위 #173 행을 미작성으로 더했다. 백엔드 행은 백엔드 Issue, 프론트 행은 프론트엔드 Issue, 360px 행은 E2E Issue가 쓴다. 백엔드 #175에서 백엔드 행을 작성하고 되돌리기 호환·입장 코드 로그·판정 단위 행을 더했다. 새 오류 code는 명세(3.1, 6.13, 6.15, 6.18, 7.6)에만 적었고, 루트 `CLAUDE.md`의 오류 코드 표·백엔드·프론트엔드 목록은 구현 Issue가 같은 PR에서 함께 고친다([결정 0705](decisions/0705-check-in-test-matrix-and-docs.md)).

## 테스트 기반과 설정

규칙·명세 동작이 아니라, 규칙 테스트가 기대는 기반(주입한 시계, 운영과 같은 종류의 DB, 테스트마다 데이터 정리, 프론트엔드의 MSW 설정)과 프로필 설정을 검증한다.

| 대상 | 테스트 | 계층 | 상태 |
|---|---|---|---|
| 프로필 | 프로필을 주지 않으면 local로 뜨고, local은 환경변수 없이 compose DB와 시드를 쓴다. e2e는 시드를 쓰지만 DB 주소를 정하지 않는다(E2E 실행기가 실행마다 임시 DB를 붙인다, 결정 0161) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/ApplicationProfilesTest.java`) |
| 프로필 | test는 DB 주소를 정하지 않고 시드를 쓰지 않으며, prod는 DB 접속 정보를 기본값 없이 환경변수로만 받고 로컬 시드(db/seed) 대신 운영 시연 데이터(db/demo)를 쓴다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/ApplicationProfilesTest.java`) |
| 프로필 | local·e2e는 시드가 적용된 DB에 나중에 추가된 마이그레이션도 적용하도록 Flyway out-of-order를 켜고, test·prod는 끈다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/ApplicationProfilesTest.java`) |
| 프로필 | 모든 프로필에서 open-in-view를 끄고 ddl-auto는 validate다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/ApplicationProfilesTest.java`) |
| 프로필 | local·e2e·test는 저장소에 둔 개발 전용 JWT 서명 키(이름에 dev, 32바이트 이상)를 쓰고, prod는 JWT_SECRET으로만 받으며 없으면 값을 정할 수 없다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/ApplicationProfilesTest.java`) |
| 컨테이너 이미지 | `backend/Dockerfile`로 만든 이미지가 루트가 아닌 사용자, prod 프로필로 PostgreSQL 17에 붙어 뜨고 health `{"status":"UP"}`, HEALTHCHECK healthy, 시연 계정 로그인 200, 토큰 없는 초기화 401, docker stop의 SIGTERM으로 끝난다(결정 0215) | 이미지 확인(수동, `verify.sh` 밖) | 작성(`backend/scripts/check-image.sh`) |
| CI·CD 워크플로(#81) | CI(`ci.yml`, 이름 CI)는 `pull_request`에서만 브랜치·경로 필터 없이(대상 브랜치가 develop이든 main이든) 돌고 잡은 `verify` 하나다(배포 잡 없음, 결정 0260) | 하네스 | 작성(`scripts/harness.test.sh`) |
| CI·CD 워크플로(#81, #141, #143) | CD(`cd.yml`, 이름 CD)는 main·develop `push`에서만 경로 필터 없이 돌고 잡은 `verify`, `deploy`, `deploy-staging`이다(결정 0260·0553·0563) | 하네스 | 작성(`scripts/harness.test.sh`) |
| CI·CD 워크플로(#81) | 두 워크플로의 `verify` 잡은 주석까지 같고, 두 파일 모두 맨 위 셸이 bash(pipefail)다(결정 0262) | 하네스 | 작성(`scripts/harness.test.sh`) |
| CI·CD 워크플로(#81, #141) | '검증 범위' 단계를 워크플로에서 꺼내 문서만 바뀐 커밋에서 돌리면 PR(CI)과 develop push(CD)는 `harness`, main push(CD)는 `all`이다. develop push는 push 전 커밋부터 비교해 앞 커밋이 코드를 바꿨으면 `all`, push 전 커밋을 모르거나(0이 40개) 비면 `all`이다(결정 0190·0262·0553) | 하네스 | 작성(`scripts/harness.test.sh`) |
| 배포 잡(#74, #81, #141) | CD 워크플로의 deploy 잡은 verify가 통과한 main push에서만(조건이 정확히 `github.event_name == 'push' && github.ref == 'refs/heads/main'`이라 develop push에서는 건너뜀), main 전용 production 환경으로, 한 번에 하나씩(진행 중인 배포는 취소하지 않음) 이력 전체를 받아 `./deploy/deploy.sh`를 부르고, 다른 워크플로는 `deploy/deploy.sh`를 부르지 않는다(결정 0240·0261) | 하네스 | 작성(`scripts/harness.test.sh`) |
| 배포 잡(#143) | CD 워크플로의 deploy-staging 잡은 verify가 통과한 develop push에서만(조건이 정확히 `github.event_name == 'push' && github.ref == 'refs/heads/develop'`이라 main push에서는 건너뜀), staging 환경으로, 스테이징끼리 한 번에 하나씩(그룹 `deploy-staging`, 진행 중인 배포는 취소하지 않음) `DEPLOY_TARGET: staging`으로 `./deploy/deploy.sh`를 부른다. 운영 deploy 잡은 production 환경·그룹 `deploy-production`·`DEPLOY_TARGET: production`이다. 환경을 쓰는 잡은 이 둘뿐이고, 두 잡의 단계는 `DEPLOY_TARGET` 한 줄 말고 주석까지 같다(결정 0563) | 하네스 | 작성(`scripts/harness.test.sh`) |
| 배포 잡(#74, #81, #143) | 비밀값과 환경 변수(`vars`)는 CD 워크플로의 두 배포 잡(deploy, deploy-staging)에서만 쓴다. 검증 잡(PR의 코드가 도는 곳)과 다른 워크플로는 쓰지 않는다(결정 0243·0261·0563) | 하네스 | 작성(`scripts/harness.test.sh`) |
| 운영 Compose(#74, #143) | 백엔드는 DB 상태 확인(pg_isready)이 통과한 뒤, 웹은 백엔드가 healthy가 된 뒤 시작하고, 세 서비스 모두 재시작 정책이 있으며, 바깥에는 웹의 80·443만 연다(결정 0210·0214). 서버 종류(`CURTAINCALL_ENVIRONMENT`, 없으면 production)는 웹만 받는다(결정 0564) | 하네스 | 작성(`scripts/harness.test.sh`) |
| 배포 스크립트(#74) | 첫 배포는 두 이미지를 만들어(백엔드는 확인 스크립트로 본 뒤) 서버로 보내고, 서버가 compose를 올리고 커밋·태그를 기록한 뒤, 공개 주소로 화면과 API를 확인한다. ssh는 deploy 사용자로, 등록한 호스트 키만 믿고 비밀번호를 묻지 않는다 | 하네스(가짜 docker·ssh·curl) | 작성(`scripts/harness.test.sh`) |
| 배포 스크립트(#74) | 바뀐 폴더의 이미지만 만들어 보내고 문서만 바뀌면 보내지 않으며, 직전 배포를 되돌리기용으로 남기고, 같은 이미지의 배포(문서만 바뀜, 다시 실행)는 직전 배포 기록을 덮지 않는다 | 하네스(가짜 docker·ssh·curl) | 작성(`scripts/harness.test.sh`) |
| 배포 스크립트(#74) | 서버에 더 새 커밋이 배포돼 있으면 옛 커밋은 건너뛴다(늦게 끝난 이전 커밋의 배포) | 하네스(가짜 docker·ssh·curl) | 작성(`scripts/harness.test.sh`) |
| 배포 스크립트(#74) | 새 컨테이너가 상태 확인에 실패하면 직전 이미지·Compose로 되돌리고 실패로 끝나며 배포 기록을 바꾸지 않는다. 서버는 정상인데 공개 주소 확인이 실패하면 되돌리지 않고 실패로 끝난다 | 하네스(가짜 docker·ssh·curl) | 작성(`scripts/harness.test.sh`) |
| 배포 스크립트(#74) | 필요한 값이 없거나, 백엔드 이미지 확인이 실패하거나, 서버 준비(.env)가 안 됐으면 서버에 올리지 않는다. 사람이 서버에서 직전 배포로 되돌리고 다시 되돌릴 수 있다 | 하네스(가짜 docker·ssh·curl) | 작성(`scripts/harness.test.sh`) |
| 배포 스크립트(#143) | 대상이 staging이면 같은 과정(이미지 확인·전송, 서버 교체, 운영과 같은 Compose)으로 스테이징 주소의 화면과 API를 확인하고, 배포 요약 첫 줄에 대상(운영·스테이징)을 적는다(실패해도). 스테이징 화면에 `X-Robots-Tag: noindex`나 `curtaincall-environment=staging`이 없거나, 운영 화면에 둘 중 하나가 있으면 실패한다 | 하네스(가짜 docker·ssh·curl) | 작성(`scripts/harness.test.sh`) |
| 배포 스크립트(#143) | 대상(`DEPLOY_TARGET`)이 없거나 production·staging이 아니면, 스테이징 대상의 도메인이 `staging.`으로 시작하지 않거나 운영 대상의 도메인이 그렇게 시작하면 서버에 접속하지 않는다. 서버 .env의 서버 종류가 대상과 다르면 이미지를 보내거나 compose를 올리지 않는다 | 하네스(가짜 docker·ssh·curl) | 작성(`scripts/harness.test.sh`) |
| 서버 준비(#74, #143) | 새 Ubuntu 24.04에 Docker·Compose, 배포 사용자(키 로그인만, restrict), 배포 폴더와 서버 안에서 만든 비밀값의 .env(도메인, 서버 종류)를 준비하고, 다시 실행하면 비밀값은 두고 도메인과 서버 종류만 바꾼다 | 수동(Ubuntu 컨테이너, `verify.sh` 밖) | 확인(`deploy/setup-server.sh`, 진행 기록 #74·#143) |
| 셸 스크립트(#79) | 저장소의 모든 `*.sh`(git에 더하지 않은 새 파일 포함, 줄 전체가 주석인 줄 제외)에 `$이름` 바로 뒤에 한글 등 ASCII 밖 문자가 붙은 줄이 없다(macOS bash 3.2의 UTF-8 로캘, 결정 0251) | 하네스 | 작성(`scripts/harness.test.sh`) |
| 셸 스크립트(#79) | 변수 검사는 UTF-8 로캘에서 불러도 `$이름` 바로 뒤의 한글·`·`·`—`와 이스케이프한 `\$이름`을 잡고, `${이름}`·위치·특수 매개변수·주석 줄은 잡지 않는다. 검사 목록에는 추적 중인 `*.sh`와 새 `*.sh`(하위 폴더, 한글·공백 이름)가 있고 무시 목록·지운 파일·다른 확장자는 없다 | 하네스 | 작성(`scripts/harness.test.sh`) |
| 부하 검사 모드(#91) | `verify.sh load`는 Docker 확인 뒤 `load/run.sh check`를, `load-full`은 `run.sh full`을 부르고 실패하면 백엔드 로그·보고서 경로를 보여 준다. `all`은 E2E 뒤에 `check`만 넣고(앞 단계가 실패하면 건너뜀) `quick`에는 없으며, 백엔드가 없으면 SKIP이다(결정 0311·0312) | 하네스 | 작성(`scripts/harness.test.sh`) |
| 부하 실행기(#91) | 백엔드를 `bootE2eRun`으로 127.0.0.1의 빈 포트(20000~31999, 또는 준 포트)에 띄우고, 그 주소로 k6(`check.js`·`full.js`)를 사용 통계 없이 돌린 뒤 백엔드를 내린다. 모드가 틀리면 2로 끝난다(결정 0310) | 하네스(가짜 gradlew·curl·k6) | 작성(`scripts/harness.test.sh`) |
| 부하 실행기(#91) | k6의 종료 코드(임계값 실패 99)를 그대로 돌려주고 백엔드를 내린다. 백엔드가 뜨지 못하면 k6를 돌리지 않고 로그 끝을 보여 주며 실패한다 | 하네스(가짜 gradlew·curl·k6) | 작성(`scripts/harness.test.sh`) |
| 부하 실행기(#91) | 받은 k6의 SHA-256이 고정값과 다르면 쓰지 않고 캐시에 넣지 않으며 백엔드도 띄우지 않는다(결정 0310) | 하네스(가짜 curl) | 작성(`scripts/harness.test.sh`) |
| 부하 실행기(#143) | 전체 측정의 대상이 staging이면 백엔드를 띄우지 않고 스테이징 API가 응답하는지 본 뒤 `https://staging.curtain-call.cloud`로 `full.js`를 `TARGET=staging`과 함께 돌리고, 응답이 없으면 k6를 돌리지 않는다. local이면 지금처럼 백엔드를 띄운다 | 하네스(가짜 gradlew·curl·k6) | 작성(`scripts/harness.test.sh`) |
| 부하 실행기(#143) | 대상은 local과 staging만 받는다. 운영 주소(`curtain-call.cloud`, `https://…`), 그 밖의 값, 주소 직접 입력, 정확성 검사(check)의 staging은 2로 끝나고 백엔드·k6·curl을 부르지 않는다. 실행기에 스테이징·k6 릴리스·127.0.0.1 밖의 주소가 없다(결정 0565) | 하네스 | 작성(`scripts/harness.test.sh`) |
| verify.sh 부하(#143) | `load-full`의 대상이 staging이면 Docker를 확인하지 않고 `run.sh full`에 대상을 넘긴다. 정확성 검사(`load`, `all`)는 `LOAD_TARGET`이 있어도 넘기지 않아 늘 임시 환경이다. local이면 지금처럼 Docker를 확인한다 | 하네스 | 작성(`scripts/harness.test.sh`) |
| 부하 워크플로(#143) | `load.yml`의 입력은 고르기(choice) `target` 하나(local 기본, staging)이고 `LOAD_TARGET`으로 넘기며, 워크플로에 운영 주소가 없다 | 하네스 | 작성(`scripts/harness.test.sh`) |
| 부하 워크플로(#91) | `load.yml`(이름 Load)은 `workflow_dispatch`만 받고 `./scripts/verify.sh load-full`을 부르며(k6·Gradle·실행기를 직접 부르지 않음) 측정 결과(`load/results/`)를 산출물로 남긴다. CI·CD는 k6·실행기를 직접 부르지 않고, 두 `verify` 잡의 실패 산출물에 `load/results/`가 있다(결정 0311·0312) | 하네스 | 작성(`scripts/harness.test.sh`) |
| 보안 설정 | JWT 서명 키가 없거나 32바이트보다 짧으면 키를 만들지 않아 애플리케이션이 시작되지 않는다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/auth/infra/JwtConfigTest.java`) |
| 보안 설정 | 공백뿐인 JWT 서명 키는 32바이트 이상이어도 키를 만들지 않는다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/auth/infra/JwtConfigTest.java`) |
| 보안 설정 | 인증된 요청에도 세션과 쿠키를 만들지 않는다(STATELESS) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/AuthenticationTest.java`) |
| 인증 도우미 | 컨트롤러의 @CurrentUserId는 로그인 토큰의 사용자 id이고, 테스트 도우미 AuthRequests.asUser(id)로 만든 요청이면 그 id다(공개 경로에서도) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/auth/api/CurrentUserIdTest.java`) |
| 시계 | 운영 Clock 빈은 UTC 시스템 시계다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/common/infra/ClockConfigTest.java`) |
| 시계 | 테스트 시계는 시각을 정하거나 옮길 수 있고 되돌리면 정해진 시각으로 돌아간다 | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/support/MutableClockTest.java`) |
| 통합 기반 | 운영 코드에 주입되는 Clock은 테스트 시계이고, 테스트마다 정해진 시각으로 되돌린다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/support/IntegrationTestSupportTest.java`) |
| 통합 기반 | 테스트마다 시작 전에 테이블을 비우고, Flyway 이력 테이블은 남긴다 | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/support/IntegrationTestSupportTest.java`) |
| 통합 기반 | test 프로필의 운영 코드에 주입되는 TossPayments는 가짜 토스이고, 테스트마다 시작 전에 가짜 토스의 설정(거절·결과 모름·실패, 멈추기)과 호출 횟수, 흉내 낸 결제·멱등 기록을 초기화한다(spec 6.7.2, #147) | 백엔드 통합 | 작성(`backend/src/test/java/com/curtaincall/support/IntegrationTestSupportTest.java`) |
| 가짜 토스(6.7.2, #147) | 아무것도 지정하지 않으면 어떤 결제 키든 승인·취소하고(테스트가 아닌 프로필의 동작), 승인·결제 취소·조회마다 따로 다음 호출 거절, 결과 모름(토스에서 처리됨·안 됨), 우리 쪽 예외(토스가 처리한 뒤), 멈추기, 호출 횟수, 새로 처리한 횟수, 받은 요청, 조회 결과 지정, 초기화를 할 수 있고, 같은 토스 멱등 키에는 처음 결과를 되풀이한다(결정 0573, 0581. #147 전의 모의 결제·모의 환불을 옮김) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/payment/infra/FakeTossPaymentsTest.java`) |
| 시드 실행 | 시드 테스트와 E2E 초기화는 시드 파일을 파일 이름 문자열이 아니라 버전 번호 순서로 실행하고(V10000은 V1001 뒤), 버전 번호를 읽을 수 없는 이름은 거부한다(둘이 함께 쓰는 운영 코드 `SeedScripts`, 결정 0160) | 백엔드 단위 | 작성(`backend/src/test/java/com/curtaincall/support/SeedFilesTest.java`) |
| 프론트 MSW | 핸들러가 없는 요청은 실제 네트워크로 나가지 않고 실패한다 | 프론트 | 작성(`frontend/src/test/lifecycle.test.ts`) |
| 프론트 MSW | 테스트가 끝날 때 핸들러가 없는 요청이 있었으면(아직 처리 중이던 요청 포함) 테스트를 실패로 만든다 | 프론트 | 작성(`frontend/src/test/lifecycle.test.ts`) |
| 프론트 MSW | 테스트가 끝날 때 처리 중인 요청은 그 테스트의 핸들러로 처리한다 | 프론트 | 작성(`frontend/src/test/lifecycle.test.ts`) |
| 프론트 라우터 | 첫 화면 경로(/)에서 오류 없이 공통 레이아웃을 그린다 | 프론트 | 작성(`frontend/src/App.test.tsx`) |
| 프론트 라우터 | /login 경로에서 로그인 화면을 그린다 | 프론트 | 작성(`frontend/src/App.test.tsx`) |
| 디자인 토큰(#84) | 화면에서 만나는 글자색·바탕색 조합이 WCAG AA 대비(본문 4.5:1, 테두리·초점·고른 좌석 3:1)를 넘고, 모든 글자색 토큰이 조합에 있거나 빼는 이유가 적혀 있다(결정 0282) | 프론트 | 작성(`frontend/src/styles/tokens.test.ts`) |
| 디자인 토큰(#84) | src의 모든 CSS가 색 값을 직접 쓰지 않고, 글꼴·글자 크기·굵기·줄 간격·자간·간격·모서리·그림자는 토큰(var)과 키워드만 쓰며, 검사 규칙이 직접 쓴 값을 잡는다 | 프론트 | 작성(`frontend/src/styles/tokens.test.ts`) |
| 디자인 토큰(#84) | WCAG 대비율 계산: 21:1·1:1, 순서 무관, 4.5:1 경계(#767676·#777777), #rgb, 상대 휘도의 감마 구간, 잘못된 색은 오류 | 프론트 | 작성(`frontend/src/styles/contrast.test.ts`) |

## E2E 시나리오 대응

`e2e/CLAUDE.md`의 시나리오를 이 명세의 화면 흐름으로 옮긴 것이다.

| 시나리오 | 규칙 | 진행 | 상태 |
|---|---|---|---|
| 1 | 기본 흐름 | 로그인 → 공연 목록의 작품 카드 → 작품 화면의 날짜 → 시간으로 공연 선택(#97) → 좌석 2석 선택 → '좌석 선택 완료'(묶음 선점) → '결제하기' → 예매 완료 → 내 예매에 같은 좌석이 보임 | 작성(`e2e/tests/booking.spec.ts`) |
| 2 | R1 | 좌석 알림 경로를 막고(`page.route`, 실시간 반영이 끊긴 동안, 결정 0463) 좌석 화면을 연 뒤 다른 사용자가 `request` 픽스처로 좌석 하나를 선점 → 그 좌석과 빈 좌석 하나를 고르고 '좌석 선택 완료' → 안내 문구가 보이고, 결제 화면으로 넘어가지 않으며, 그 좌석이 '선택 불가'로 바뀜(함께 고른 좌석은 '선택 가능'이고 API에서도 AVAILABLE) | 작성(`e2e/tests/seat-conflict.spec.ts`) |
| 3 | R2 | 4석을 고른 뒤 5번째 좌석을 누름 → 선택되지 않고 안내 문구가 보임(고른 좌석은 4석 그대로) | 작성(`e2e/tests/seat-limit.spec.ts`) |
| 4 | R6 | 로그인하지 않고 `/performances/:performanceId`에 들어감 → `/login`으로 이동 → 로그인하면 그 좌석 선택 화면으로 돌아옴(spec 7.1) | 작성(`e2e/tests/auth-guard.spec.ts`) |
| 5 | 반응형(#84, #87, #89, #97, #100, #108, #116, #124, #127, #170) | 360×740 화면으로 공연 목록(로그인 전, 작품 카드가 화면 폭을 넘거나 글자가 넘치지 않음) → 작품마다 작품 화면(날짜·시간 버튼도 같음, #97. 시간 버튼에 남은 좌석 수가 붙음, #127. 포스터 줄은 줄 안에서만 넘기고 줄 상자는 화면 폭 안, 끝까지 넘기면 마지막 포스터가 다 보임, #100) → 로그인 → 공연 목록 → 로그인 화면 → 공연장마다 좌석 선택 → 2석 '좌석 선택 완료' → 결제 → '결제하기' → 예매 완료 → 내 예매 → 없는 경로. 화면마다 가로 스크롤이 없고, 로그인 전후 헤더가 한 줄. 두 번째 테스트: 회원가입 화면(처음, 칸 아래 문구) → API로 10자 한글 닉네임 계정을 만들어 화면으로 로그인 → 헤더가 한 줄이고 닉네임만 줄어듦 → 1280px에서는 줄지 않음. 세 번째 테스트(#89): 360×640 화면으로 로그인 → 공연장마다 좌석 선택 → 맨 위에서 아래 고정 바('선택한 좌석'·'합계'·'좌석 선택 완료')가 다 보임 → 좌석 하나를 고르면 바의 글자가 바뀜 → 끝까지 스크롤해도 바가 보이고 마지막 줄 좌석이 가려지지 않으며 가로 스크롤이 없음. 네 번째 테스트(#108): 공연장마다 첫 공연의 두 석을 API로 예매 → 360×740 화면으로 로그인 → 공연장마다 예매 상세(가로 스크롤 없음, 티켓 카드가 화면 폭을 넘거나 글자가 넘치거나 무대에 잘리지 않음, 버튼 세 개가 한 줄이고 넘치지 않음) → '예매 취소'의 확인 창('닫기'에 초점, 가로 스크롤 없음, 창이 화면 폭 안, 버튼이 넘치지 않음) → '닫기' → '좌석 보기' 창(배치도 전체와 내 좌석 두 개, 창·배치도 안 가로 스크롤 없음, 창이 화면 폭 안) → '닫기'. 다섯 번째 테스트(#116): API로 10자 한글 닉네임의 보낸 사람·받는 사람을 만들고 공연장마다 첫 공연의 네 석을 보낸 사람이 API로 예매(#170) → 360×740 화면으로 보낸 사람 로그인 → 공연장마다 예매 상세(아래 안내 네 줄의 글자, 가로 스크롤 없음, 안내가 넘치지 않음) → '선물하기'의 1단계(칸에 초점, 가로 스크롤 없음, 창이 화면 폭 안, 버튼이 넘치지 않음) → 빈칸으로 '다음'(칸 아래 문구, 다시 잼) → 뒤 세 좌석·받는 사람 닉네임 → '다음' → 2단계('이전'에 초점, '보내는 좌석'·'내게 남는 좌석' 두 줄, 제목·좌석 줄·버튼이 넘치지 않음) → '선물하기' → 같은 예매 상세에 머문 나눠 선물 안내(가로 스크롤 없음, 넘치거나 잘리지 않음, 버튼 세 개가 한 줄) → 남은 1석의 '선물하기'(좌석 자리 없음, 닉네임 칸에 초점) → 통째 선물 → 내 예매의 선물 안내(넘치지 않음) → '로그아웃' → 받는 사람 로그인 → 내 예매(꼬리표가 있는 카드가 공연장 수의 두 배(#170), 카드·꼬리표가 넘치거나 잘리지 않음) → 받은 예매마다(공연장마다 3석·1석, #170) 예매 상세(꼬리표가 있는 티켓 카드가 넘치거나 무대에 잘리지 않음, 다시 선물 안내, 버튼 세 개가 한 줄, 아래 안내 네 줄) → '예매 취소'의 확인 창('환불은 결제한 …님에게 됩니다.', 창이 화면 폭 안) → '닫기'. 여섯 번째 테스트(#124): 좌석 알림 경로를 막고(`page.route`) 첫 공연장의 좌석 선택 → 화면을 연 지 5초가 넘어 끊김 안내(화면 안에 다 보임, 가로 스크롤·글자 넘침·잘림 없음) → 경로를 풂 → 공연장마다 좌석 선택: 4석 고름 → 5번째(한도 안내) → 다른 사용자가 고른 좌석 하나를 API로 선점 → 한도 안내 아래 줄에 잡힘 안내, 그 좌석 '선택 불가', 남은 3석 → 맨 위와 끝까지 스크롤한 뒤 두 줄 안내와 '좌석 선택 완료'가 화면 안에 다 보이고 가로 스크롤·상자와 줄마다의 글자 넘침·잘림 없음 | 작성(`e2e/tests/responsive.spec.ts`) |
| 6 | 공연 포스터(#89, #97) | 작품 목록 API에서 포스터가 있는 작품을 찾음 → 공연 목록 화면에서 그 작품 카드의 포스터(대체 글이 빈 꾸밈 그림)를 화면에 보이게 함 → 그림을 다 받았고 크기가 0이 아니며 주소가 API의 posterUrl 그대로 | 작성(`e2e/tests/poster.spec.ts`) |
| 7 | R6, R8, 회원가입(#92) | 첫 테스트(R6): 로그인하지 않고 `/performances/:performanceId` → `/login` → 화면 아래 '회원가입' 링크 → `/signup`에서 네 칸 입력 후 '가입하기' → 그 좌석 선택 화면으로 돌아오고 헤더에 "OO님"·'로그아웃' → 2석 '좌석 선택 완료' → '결제하기' → 예매 완료 → 내 예매에 같은 좌석. 두 번째: `/signup`에서 가입 → 공연 목록, 헤더에 "OO님" → '로그아웃'("OO님"이 사라짐) → 화면에서 다시 로그인 → 같은 "OO님". 세 번째(R8): API로 먼저 가입한 계정과 같은 아이디로 가입 → 아이디 칸 아래 '이미 사용 중인 아이디입니다.', 커서는 아이디 칸, alert 없음, 회원가입 화면에 남고 로그인 API 401(먼저 있던 계정은 그대로) → 아이디를 고치면 문구가 사라지고 '가입하기' → 가입됨. 네 번째(R8): 같은 닉네임 → 닉네임 칸 아래 '이미 사용 중인 닉네임입니다.' → 대소문자만 다른 닉네임으로 고치면 문구가 사라짐 → '가입하기' → 다시 그 문구, 가입되지 않음(로그인 API 401) | 작성(`e2e/tests/signup.spec.ts`) |
| 8 | R6, 작품별 공연 목록과 작품 화면(#97, #127) | 로그인하지 않고 공연 목록 → 작품 카드가 작품 목록 API 순서이고 이름·주소(`/works/{id}`)가 맞음 → 날짜가 이틀 이상인 작품의 카드 → 작품 화면: 날짜 버튼 수가 회차의 한국 날짜 수, 첫 날 눌림, 그날 시간 수 → 마지막 날(눌림이 옮겨감, 시간 버튼이 그날 회차를 순서대로 가리키고 각 회차의 남은 좌석 수가 API 값과 같음, #127) → 다른 사용자가 마지막 회차의 2석을 API로 선점 → 새로 고침(고른 날짜 그대로, 마지막 회차의 남은 좌석이 2 줄어듦) → 마지막 시간 → `/login` → 로그인 → 그 회차의 좌석 선택 화면(주소의 id, 작품 제목, 좌석) | 작성(`e2e/tests/works-list.spec.ts`) |
| 9 | 작품 화면에서 다른 작품 고르기(#100) | 작품 목록 API에서 두 작품이 함께 가진 날 중 바꿀 작품의 첫 날이 아닌 날을 찾음 → 로그인 → 앞 작품의 작품 화면: 포스터 줄이 API 순서이고 이름이 작품 제목, 지금 작품만 `aria-current` → 그 날짜(주소 `?date=` 한국 날짜) → 다른 작품의 포스터 → 주소가 그 작품과 같은 날짜, 제목, `aria-current`가 옮겨감, 같은 날짜가 눌림(이름이 바꾸기 전과 같음, 첫 날은 눌리지 않음), 시간 버튼이 그날 그 작품의 회차 → 뒤로가기(앞 작품, 그 날짜) → 앞으로가기 → 마지막 시간 → 그 회차의 좌석 선택 화면(작품 제목, 좌석) → 뒤로(날짜 그대로) | 작성(`e2e/tests/works-list.spec.ts`) |
| 10 | R9, R1, 예매 취소(#108) | 로그인 → 작품 카드 → 날짜 → 시간 → 2석 '좌석 선택 완료' → '결제하기' → 예매 완료 → '내 예매' → 예매 카드 하나(제목, 좌석, 금액) → 카드를 누름 → 예매 상세: 티켓 카드의 예매번호·장소가 예매 상세 API 값, 제목, 일시(내 예매 카드의 글자), 매수·좌석, 금액(가격 × 좌석 수) → '좌석 보기' 창: 좌석 수가 API `seatMap`과 같고 고른 두 좌석만 '내 좌석' → '닫기' → (API로 두 좌석이 `SOLD`) → '예매 취소' → 확인 창(공연 제목, 일시·장소, 좌석, 환불 금액) → 창의 '예매 취소' → `/reservations`에 '예매를 취소했습니다. …원이 환불됩니다.'와 '예매 내역이 없습니다.', 카드 없음 → '공연 목록' 링크 → 같은 회차의 좌석 선택 화면에서 두 좌석이 '선택 가능'이고 고를 수 있음 → 다른 사용자가 `request` 픽스처로 두 좌석 선점(201, `HELD`) | 작성(`e2e/tests/reservation-cancel.spec.ts`) |
| 11 | R10, R9, 예매 선물하기(#116) | API로 받는 사람 가입(닉네임 '선물받는관객'), 보낸 사람의 닉네임은 로그인 API로 앎 → 보낸 사람 로그인 → 작품 카드 → 날짜 → 시간 → 2석 '좌석 선택 완료' → '결제하기' → 예매 완료 → '내 예매' → 예매 카드 하나(꼬리표 없음, `일시 · 장소` 글자를 기억) → 카드를 누름 → 예매 상세: 예매번호가 예매 상세 API 값, 꼬리표·안내 없음, '선물하기'를 누를 수 있음 → (예매 상세 API: `splittable`이 true) → '선물하기' → 1단계 '예매 선물하기'('선물할 좌석' 버튼 두 개가 아무것도 고르지 않은 채 첫 좌석에 초점, 칸의 설명 '한글·영문·숫자 2~10자') → 두 좌석을 모두 고름 → 받는 사람 닉네임 → '다음' → 2단계 '{닉네임}님에게 선물할까요?'(공연 제목, 카드와 같은 일시·장소, '보내는 좌석'(내게 남는 좌석 줄 없음), 안내 두 줄, '이전'에 초점, #167에서 새 선물 창에 맞춤) → '선물하기' → `/reservations`에 '{닉네임}님에게 예매를 선물했습니다.'와 '예매 내역이 없습니다.', 카드 없음 → (받는 사람의 예매 상세 API: `giftedBy`가 보낸 사람, 예매번호·좌석·금액 그대로) → '로그아웃' → 받는 사람 로그인(헤더에 "OO님") → 헤더의 '내 예매' → 카드 하나(링크 이름이 '{보낸 사람}님이 보낸 선물'로 시작, 꼬리표·제목·일시·장소·좌석·금액이 보낸 사람이 본 것과 같음) → 카드를 누름 → 같은 예매 id의 예매 상세: 티켓 카드의 예매번호(보낸 사람이 본 값)·꼬리표·좌석·금액, '선물하기'는 누를 수 없고 '선물받은 예매는 다시 선물할 수 없습니다.', '예매 취소'는 누를 수 있음 → '예매 취소' → 확인 창(환불 금액, '환불은 결제한 {보낸 사람}님에게 됩니다.') → 창의 '예매 취소' → `/reservations`에 '예매를 취소했습니다. 결제한 {보낸 사람}님에게 …원이 환불됩니다.'와 '예매 내역이 없습니다.', 카드 없음 | 작성(`e2e/tests/reservation-gift.spec.ts`) |
| 12 | R11, 좌석 실시간 반영(#124) | 로그인 → 작품 카드 → 날짜 → 시간 → 좌석 선택 화면이 좌석 알림에 연결(200)하고 그 뒤 공연 상세로 맞출 때까지 기다림 → A·B를 고름(합계 2석) → 다른 사용자가 `request` 픽스처로 A·C(고르지 않은 좌석)를 한 묶음으로 선점 → 새로고침 없이 A·C '선택 불가'(비활성), B는 '선택됨' 그대로, 안내 자리에 '{A} 좌석을 다른 고객이 먼저 선택해 선택에서 뺐습니다.', '선택한 좌석 {B}', 1석 합계 → 다른 사용자가 해제(`DELETE /api/holds/{id}`) → A·C '선택 가능'(활성), B는 '선택됨' 그대로 → '좌석 선택 완료' → 결제 화면에 '좌석 {B}'와 1석 금액 | 작성(`e2e/tests/realtime-seats.spec.ts`) |
| 13 | R4·R5, 토스 결제창 취소·카드 거절(#145, #150) | 로그인 → 작품 카드 → 날짜 → 시간 → 2석 '좌석 선택 완료' → '결제하기'(결제 준비 201) → 가짜 결제창 '결제 취소' → 창이 닫히고 '결제를 취소했습니다.'(status, alert 없음), 주소는 결과가 붙지 않은 `/holds/{id}`, '결제하기'를 누를 수 있음 → '결제하기'(새 주문, 201) → '카드 거절' → '결제가 승인되지 않았습니다. 다시 시도해 주세요.'(alert, 앞의 status는 사라짐), 같은 주소, '결제하기'를 누를 수 있음 → '결제하기'(새 주문, 201) → '승인' → 예매 완료(좌석, 금액 = 가격 × 2) → 결제 준비 세 번의 주문 번호가 모두 다르고 승인 요청은 '승인'한 주문으로 한 번 → '내 예매'에 예매 하나(제목, 좌석). 결제하는 시나리오 1·5·7·10·11은 #148이 가짜 결제창의 '승인'을 거치도록 고쳤다 | 작성(`e2e/tests/payment-retry.spec.ts`) |
| 14 | R12·R13, 대기열(#153) | 다른 사용자들을 API로 한 명씩 줄 세워 누군가 기다리는 회차를 찾음(앞의 입장한 사용자 둘은 그대로, 기다린 사람은 나감, `findCrowdedPerformance`, 결정 0642) → 사용자 둘이 입장해 있음 → 세 번째 사용자가 API로 선점하면 409 ADMISSION_REQUIRED → 그 사용자가 로그인 → 작품 화면 → 그 회차 시간 → 대기 표시 '입장을 기다리고 있습니다'·'다음 차례입니다'(배치도 없음) → 앞 사용자 하나가 나감(API DELETE) → 새로고침 없이(페이지 load 없음) 배치도와 '입장 후 5분 안에…'가 보임 → 2석 '좌석 선택 완료' → '결제하기' → 가짜 결제창 '승인' → 예매 완료 | 작성(`e2e/tests/queue.spec.ts`) |
| 15 | R10, R9, R2, 좌석 골라 선물하기(#164, #170) | API로 받는 사람 가입 → 보낸 사람 로그인 → 작품 카드 → 날짜 → 시간 → 3석 '좌석 선택 완료' → '결제하기' → 가짜 결제창 '승인' → 내 예매 → 예매 상세(예매번호·좌석·금액이 예매 상세 API 값, 결제 금액 = 나뉘기 전 `amount` = 가격 × 3, 1석 금액 = 그 ÷ 3) → '선물하기' → 1단계(좌석 버튼 셋이 예매 좌석 순서, 첫 좌석에 초점)에서 마지막 좌석을 누름·받는 분 닉네임 → '다음' → 2단계의 '보내는 좌석 A3'·'내게 남는 좌석 A1, A2'·안내 두 줄('이전'에 초점) → '선물하기' → 같은 예매 상세에 머물러 예매번호 그대로, '매수 2매', 남은 두 좌석, 두 좌석 금액과 '…님에게 A3을 선물했습니다.'(조사는 마지막 좌석 번호의 소리, 결정 0680의 4번) → (실제 서버: 원래 예매는 두 좌석·두 좌석 금액, 받는 사람에게 새 예매 하나(새 id, 형식이 맞는 새 예매번호, 그 좌석, 1석 금액, `giftedBy` 보낸 사람), 받는 사람의 다른 4석 선점은 409 HOLD_LIMIT_EXCEEDED이고 좌석 그대로(R2)) → '로그아웃' → 받는 사람 로그인 → 내 예매에 그 좌석 카드('…님이 보낸 선물', 좌석, 1석 금액) → 새 예매의 상세(새 예매번호, 보낸 사람의 예매번호 없음, '매수 1매', '선물하기'를 누를 수 없음) → '예매 취소' → 확인 창(좌석, '환불 금액 {1석 금액}', '환불은 결제한 …님에게 됩니다.') → 창의 '예매 취소' → 내 예매에 '예매를 취소했습니다. 결제한 …님에게 {1석 금액}원이 환불됩니다.'와 빈 목록 → (실제 서버: 그 좌석만 `AVAILABLE`, 남은 두 좌석은 `SOLD`이고 원래 예매 그대로) → '로그아웃' → 보낸 사람 로그인 → 내 예매에 남은 예매 카드 하나(꼬리표 없음, 두 좌석, 두 좌석 금액) → 예매 상세 → 남은 두 좌석 중 가운데 좌석을 골라 선물(2단계의 보내는 좌석·내게 남는 좌석) → 같은 상세에 예매번호 그대로, 남은 한 좌석과 1석 금액, '…님에게 A2를 선물했습니다.' → (실제 서버: 원래 예매는 한 좌석, 받는 사람에게 다시 새 예매(앞의 두 예매번호와 다름)) | 작성(`e2e/tests/reservation-split-gift.spec.ts`) |
| 16 | R15, R14, R9·R10, 입장 QR 코드와 직원용 입장 처리(#173) | 입장 처리 시험 회차를 만듦(6.9, 남은 시간이 10분보다 짧으면 그 날이 끝날 때까지 기다렸다가 다시 만듦) → 관객이 화면으로 그 회차를 예매 → 예매 상세의 '입장 QR 코드'(그린 값이 예매 상세 API의 entryCode) → 직원(staff.demo)이 로그인하면 /staff → 그 회차 → 표 확인(카메라를 대신하는 방법은 E2E Issue가 정함) → '입장 완료'·예매번호·좌석 → '다음 표 찍기'(초점은 카메라 화면이고 예매번호 칸이 아님, #181) → 같은 표 → '이미 입장한 표입니다 (HH:mm 입장)' → 관객의 예매 상세가 '입장 완료'이고 '예매 취소'·'선물하기'를 누를 수 없음. 나눠 선물·통째 선물·취소 뒤 예전 QR 코드는 '예전 QR 코드'·'취소한 예매'로 거절(이 표들은 공연 주기 생성의 내일 이후 회차로 만들어, 취소 마감·공연 시작에 걸리지 않는다. 판정 순서상 두 이유가 다른 회차보다 먼저라 오늘 회차에서 찍어도 그 이유로 거절된다) | 작성(`e2e/tests/check-in.spec.ts`. 카메라는 가짜 카메라: 관객 화면이 그린 QR 코드 svg를 직원 화면의 카메라 영상으로 넣고 실제 읽기(@zxing/browser)가 읽음, 입장 코드는 요청 본문과 예매 상세 API로 비교, 결정 0731·0732) |

R9의 예매 취소 시나리오(#102가 정한 R9 절과 규칙 밖 명세 동작의 E2E 행)는 #108이 시나리오 10과 시나리오 5의 네 번째 테스트로 썼다(결정 0390). 마감·시작 경계, 환불 거절, 같은 예매 동시 취소는 E2E에서 다루지 않는다(결정 0363).
R10의 예매 선물 시나리오(#110이 정한 R10 절과 규칙 밖 명세 동작의 E2E 행)는 #116이 시나리오 11과 시나리오 5의 다섯 번째 테스트로 썼다(결정 0430). 시작·4석 경계, 동시 요청, 선물 창의 오류 응답별 처리는 E2E에서 다루지 않는다(결정 0403).
시나리오 11의 환불 안내는 화면이 `giftedBy`로 만든 글자다. 환불이 실제로 결제한 사람의 결제로 가는지는 토스 결제 취소가 API로 드러나지 않아 R9 절의 백엔드 통합 테스트가 맡는다.
R11의 좌석 실시간 반영 시나리오(#118이 정한 R11 절과 규칙 밖 명세 동작의 E2E 행)는 #124가 시나리오 12와 시나리오 5의 여섯 번째 테스트로 썼다(결정 0470). 다른 사용자의 선점·해제는 `request` 픽스처로 만든다.
토스 결제의 결제창 취소·카드 거절 시나리오(#145가 정한 규칙 밖 명세 동작의 E2E 행)는 #150이 시나리오 13으로 썼다(결정 0600). 승인 결과 모름(502)과 '다시 시도'는 가짜 토스를 결과 모름으로 바꾸는 길이 백엔드 테스트 안에만 있어 E2E에서 다루지 않는다.
시나리오 12는 화면이 알림 연결로 맞춘 뒤에 선점해, 변화가 맞추기가 아니라 좌석 알림으로 화면에 닿는지 본다. 시나리오 5의 끊김 안내는 경계가 아니라 뜬 안내의 배치를 재려고 5초를 실제로 기다린다.
1초 모아 보내기, 만료·시작 알림, 새 연결 15초, 끊김 안내 5초, 다시 연결 간격은 E2E에서 다루지 않는다(결정 0443).
시나리오 2(R1)는 좌석 알림이 들어가면 그 흐름(다른 사용자가 잡은 좌석을 고름)이 성립하지 않아, 프론트엔드 Issue #121이 그 테스트에서만 좌석 알림 경로를 막아 고쳤다(R11 절 아래, 결정 0443·0463).

대기열(#153): 좌석 선택 화면이 줄 서기를 거치므로, 화면으로 결제하는 시나리오는 입장 인원이 큰 회차에서 바로 입장해 흐름이 같다. 다른 사용자의 선점을 `request` 픽스처로 만드는 시나리오(2, 8, 12 등)는
그 사용자를 먼저 줄 세워 입장시켜야 한다(대기열 프론트엔드 Issue가 고친다). 시나리오 14는 E2E Issue가 쓴다.

입장 QR 코드와 입장 처리(#173): 시나리오 16은 E2E Issue가 쓴다. 카메라를 대신하는 방법(Chromium 가짜 카메라 영상, 예매번호 입력, 읽은 값을 넣는 시험 장치)과 예전 QR 코드를 만드는 방법(API로 선물·취소)은 E2E Issue가 정한다([결정 0705](decisions/0705-check-in-test-matrix-and-docs.md)의 4번).
E2E Issue #179에서 썼다. 카메라는 `getUserMedia`를 캔버스 영상으로 바꿔 끼운 가짜 카메라이고, 캔버스에 관객 화면이 그린 QR 코드를 그대로 그려 직원 화면의 실제 읽기가 읽는다(권한·장치는 스테이징의 사람 휴대폰 확인, 결정 0730·0731).
예전 QR 코드는 API로 나눠 선물·통째 선물·취소하고, 그 전에 관객 화면의 QR 코드를 캡처해 둔다. 시험 회차의 자정 근처 기다림은 흉내 낸 시계로 `e2e/tests/check-in-wait.spec.ts`가 본다. 같은 시험이 k6의 짝(`load/lib/check-in-wait.js`의 `obtainCheckInTrial`)도 같은 경우로 본다(자정을 넘겨 받은 지난 회차를 다시 받기, #179 리뷰).
입장 가능 시간의 경계와 동시 입장 처리는 시간을 옮기거나 요청을 겹쳐야 해서 E2E에서 다루지 않고 백엔드(통합, k6)에서 본다.

시나리오 2에서 다른 사용자의 선점은 좌석 화면을 연 뒤에 만든다. 먼저 선점된 좌석은 처음부터 '선택 불가'로 비활성이라 고를 수 없기 때문이다.

모든 테스트는 `beforeEach`에서 초기화 API(6.9)를 부르고, 공연·좌석은 id나 시드 값을 가정하지 않고 공연 목록·상세 API로 찾는다(결정 0163).
R1·R2·R6 시나리오는 구현의 해당 부분을 잠시 되돌려 실패하는 것을 확인했다(`docs/history/0059-e2e-setup.md` '규칙 시나리오 되돌림 확인').
시나리오 5는 main의 화면 코드로 돌리면 좌석 선택에서 실패하고(배치도 `내용 444px > 상자 344px`), 헤더를 두 줄로 바꾸면 헤더 검사가 실패하는 것을 확인했다(`docs/history/0084-ui-foundation.md`).
두 번째 테스트(#87)는 "OO님"이 줄어들 수 있게 한 설정(`min-width: 0`)을 빼면 `10자 닉네임으로 로그인한 공연 목록: 가로 스크롤`로 실패하는 것을 확인했다(`docs/history/0087-signup-screen.md`).
세 번째 테스트와 시나리오 6(#89)은 개편 전 화면에서 실패하는 것을 확인했다(맨 위에서 '선택한 좌석'이 55%만 보임, 포스터가 없음). 바를 고정하지 않거나(`position: static`) 끝에 제자리로 돌아오지 않게(`position: fixed`) 바꿔도 실패한다(`docs/history/0089-screen-redesign.md`).
시나리오 5의 10자 닉네임 계정은 배치를 보려는 준비라 회원가입 API로 만든다. 화면으로 가입하는 것은 시나리오 7이다.
시나리오 8과 바뀐 시나리오 1·5(#97)는 작품 카드가 모두 첫 작품으로 가거나, 날짜를 눌러도 시간이 바뀌지 않거나, 시간 버튼이 다른 회차로 가거나, 360px에서 날짜 띠가 화면 폭을 넘게 바꾸면 실패하는 것을 확인했다(`docs/history/0097-works-list-screen.md`, #96 브랜치를 합친 임시 브랜치에서).
시나리오 9와 바뀐 시나리오 5(#100)는 포스터 링크가 날짜를 넘기지 않게 하면(주소 `/works/2`에 날짜 없음) 시나리오 9가, 포스터 줄이 줄 안에서 넘기지 않고 화면으로 넘치게 하면(`overflow-x: visible`, `문서: 내용 392px > 화면 360px`) 시나리오 5가 실패하는 것을 확인했다(`docs/history/0100-work-switcher.md`).
시나리오 7(#92)의 먼저 있는 계정은 회원가입 API로 만들고, 시드 계정의 닉네임에 기대지 않는다(결정 0320). 가입 뒤 돌아갈 화면, 로그인 화면의 회원가입 링크가 넘기는 돌아갈 화면, 가입·로그인 응답의 닉네임 저장, 중복 오류의 칸 대응·커서 이동·고치면 사라짐, 백엔드의 중복 code와 대소문자를 무시하는 닉네임 조회, 로그인 응답의 닉네임을 하나씩 되돌려 실패하는 것을 확인했다(`docs/history/0092-e2e-signup.md` '되돌림 확인').
시나리오 10과 시나리오 5의 네 번째 테스트(#108)는 취소가 좌석을 돌려주지 않게, 내 예매가 취소한 예매를 빼지 않게, 취소 안내 값을 넘기지 않게, 좌석 보기의 내 좌석 id가 어긋나게, 확인 창의 환불 금액·티켓 카드의 예매번호를 다른 값으로, 버튼 줄이 접히거나 넘치게, 창이 화면보다 넓게, 휴대폰의 창 여백을 넓게, 티켓 카드가 무대보다 넓게 바꾸면 실패하는 것을 확인했다(`docs/history/0108-e2e-reservation-cancel.md` '되돌림 확인').

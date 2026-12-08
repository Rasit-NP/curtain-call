import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { describe, expect, it, vi } from 'vitest';
import { getAccessToken, saveAccessToken } from '../../auth/tokenStorage';
import { camera } from '../../test/camera';
import { aCheckIn, aPerformance, ENTRY_CODE } from '../../test/data';
import {
  checkInHandler,
  problem,
  problemWith,
  STAFF_PERFORMANCES_PATH,
  staffPerformancesHandler,
  worksHandler,
  type CheckInRequestRecord,
} from '../../test/handlers';
import { renderApp } from '../../test/renderApp';
import { server, settleRequests } from '../../test/server';

// 직원 화면: 입장 처리(/staff/performances/:performanceId, spec 7.14, R15, 결정 0722).
// 카메라와 QR 코드 읽기는 흉내 카메라·흉내 읽기로 본다(결정 0721). camera.show(text)는 읽는 중인 읽기에만 글자를 넘기고 넘긴 수를 돌려준다.
vi.mock('./qrReader', async () => (await import('../../test/camera')).fakeQrReaderModule);

const PAGE_PATH = '/staff/performances/1';
const performance = aPerformance({ id: 1, title: '작은 방의 햄릿', venue: '대학로 커튼홀', startsAt: '2026-12-20T10:30:00Z' });
const STAFF_ONLY = '직원만 쓸 수 있는 화면입니다.';
const CAMERA_UNAVAILABLE = '카메라를 쓸 수 없습니다. 브라우저에서 카메라를 허용하거나 예매번호로 확인해 주세요.';
const REJECTED = '입장할 수 없습니다';
const MESSAGE = {
  TICKET_NOT_FOUND: '확인할 수 없는 표입니다.',
  TICKET_REPLACED: '예전 QR 코드입니다. 관객에게 앱에서 티켓을 다시 열어 달라고 해 주세요.',
  TICKET_CANCELED: '취소한 예매입니다.',
  CHECK_IN_CLOSED: '이 회차는 입장 시간이 아닙니다. 회차를 다시 골라 주세요.',
  NOT_FOUND: '요청한 정보를 찾을 수 없습니다.',
  INVALID_INPUT: '입력한 내용을 확인해 주세요.',
  INTERNAL_ERROR: '일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.',
  NO_RESPONSE: '서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.',
};

type Respond = (body: unknown) => Response | Promise<Response>;
type User = ReturnType<typeof renderApp>['user'];

function page() {
  return within(screen.getByRole('main'));
}

function numberInput() {
  return page().getByRole('textbox', { name: '예매번호' });
}

function confirmButton() {
  return page().getByRole('button', { name: '확인' });
}

/**
 * 카메라 화면(<video>). 이름이 바뀌어도 이름 확인(toHaveAccessibleName)에서 실패하도록 이름이 아니라 태그로 찾는다.
 * <video>에는 역할이 없어 역할로 찾을 수 없다.
 */
function cameraView(): HTMLVideoElement {
  const video = screen.getByRole('main').querySelector('video');
  if (video === null) throw new Error('카메라 화면(<video>)이 없다');
  return video;
}

/** 결과 자리(입장 완료는 status, 거절·오류는 alert) */
function result() {
  return page().queryByRole('status') ?? page().queryByRole('alert');
}

/** 응답을 테스트가 풀 때까지 붙잡아 두는 약속. */
function gate() {
  let open!: () => void;
  const opened = new Promise<void>((resolve) => (open = resolve));
  return { open, opened };
}

/** 입장 처리 요청을 차례로 responses로 응답하고(마지막 응답을 되풀이) 받은 요청을 쌓는다. */
function checkIns(...responses: Respond[]) {
  const requests: CheckInRequestRecord[] = [];
  let count = 0;
  server.use(
    checkInHandler((body) => {
      const respond = responses[Math.min(count, responses.length - 1)];
      count += 1;
      return respond(body);
    }, requests),
  );
  return requests;
}

const ok: Respond = () => HttpResponse.json(aCheckIn());

/** 직원으로 입장 처리 화면을 열어 고른 회차가 그려질 때까지 기다린다. */
async function openPage(performances = [performance]) {
  saveAccessToken('token-1', '입장 직원', true);
  server.use(staffPerformancesHandler(performances));
  const rendered = renderApp(PAGE_PATH);
  await page().findByRole('button', { name: '카메라 켜기' });
  return rendered;
}

/** '카메라 켜기'를 눌러 읽기가 시작될 때까지 기다린다. */
async function turnOnCamera(user: User) {
  await user.click(page().getByRole('button', { name: '카메라 켜기' }));
  await waitFor(() => expect(camera.activeReaders()).toBe(1));
}

/** 카메라 앞에 QR 코드를 보인다(act 안에서). 넘긴 읽기 수를 돌려준다. */
function show(text: string): number {
  let delivered = 0;
  act(() => {
    delivered = camera.show(text);
  });
  return delivered;
}

describe('입장 처리 화면: 고른 회차', () => {
  it('R15: 제목 "입장 처리" 아래에 고른 회차(제목, 일시 · 장소)와 "회차 바꾸기"(/staff), "카메라 켜기", 예매번호 칸(숫자 자판)과 누를 수 없는 "확인"을 둔다', async () => {
    await openPage([aPerformance({ id: 2 }), performance]);

    expect(page().getByRole('heading', { level: 1, name: '입장 처리' })).toBeInTheDocument();
    expect(page().getByText('작은 방의 햄릿')).toBeInTheDocument();
    expect(page().getByText('2026. 12. 20.(일) 19:30 · 대학로 커튼홀')).toBeInTheDocument();
    expect(page().getByRole('link', { name: '회차 바꾸기' })).toHaveAttribute('href', '/staff');
    expect(numberInput()).toHaveAttribute('inputmode', 'numeric');
    expect(numberInput()).toHaveValue('');
    expect(confirmButton()).toBeDisabled();
    expect(result()).toBeNull();
    // 카메라는 누르기 전에는 켜지 않는다.
    expect(camera.requests).toEqual([]);
  });

  it('R15: 회차 목록에 없는 회차(날짜가 바뀜, 맡지 않은 회차, 없는 회차)면 7.6 문구와 "회차 바꾸기"만 보인다', async () => {
    saveAccessToken('token-1', '입장 직원', true);
    server.use(staffPerformancesHandler([aPerformance({ id: 2 })]));
    renderApp(PAGE_PATH);

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.NOT_FOUND);
    expect(page().getByRole('link', { name: '회차 바꾸기' })).toHaveAttribute('href', '/staff');
    expect(page().queryByRole('button', { name: '카메라 켜기' })).not.toBeInTheDocument();
    expect(page().queryByRole('textbox', { name: '예매번호' })).not.toBeInTheDocument();
  });

  it('회차 목록을 불러오지 못하면 7.6 문구를 보인다', async () => {
    saveAccessToken('token-1', '입장 직원', true);
    server.use(http.get(STAFF_PERFORMANCES_PATH, () => HttpResponse.error()));
    renderApp(PAGE_PATH);

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.NO_RESPONSE);
    expect(page().queryByRole('button', { name: '카메라 켜기' })).not.toBeInTheDocument();
  });

  it('R6: 직원이 아니면 요청 없이 제목 "입장 처리"와 "직원만 쓸 수 있는 화면입니다."만 보여 준다', async () => {
    saveAccessToken('token-1', '시연관객');
    renderApp(PAGE_PATH);

    expect(page().getByRole('heading', { level: 1, name: '입장 처리' })).toBeInTheDocument();
    expect(page().getByRole('alert')).toHaveTextContent(STAFF_ONLY);
    expect(page().queryByRole('button', { name: '카메라 켜기' })).not.toBeInTheDocument();
    await settleRequests();
  });

  it('R6: 회차 목록이 403 FORBIDDEN이면 "직원만 쓸 수 있는 화면입니다."로 바꾼다', async () => {
    saveAccessToken('token-1', '입장 직원', true);
    server.use(http.get(STAFF_PERFORMANCES_PATH, () => problem(403, 'FORBIDDEN')));
    renderApp(PAGE_PATH);

    expect(await page().findByRole('alert')).toHaveTextContent(STAFF_ONLY);
  });
});

describe('입장 처리 화면: 카메라', () => {
  it('R15: "카메라 켜기"를 누르면 뒤 카메라를 열어 카메라 화면을 보이고 읽기를 시작하며, 버튼은 "카메라 끄기"가 된다', async () => {
    const { user } = await openPage();

    await turnOnCamera(user);

    expect(camera.requests).toEqual([{ video: { facingMode: 'environment' }, audio: false }]);
    expect(page().getByLabelText('카메라 화면')).toBeInTheDocument();
    expect(page().getByRole('button', { name: '카메라 끄기' })).toBeInTheDocument();
    expect(page().queryByRole('button', { name: '카메라 켜기' })).not.toBeInTheDocument();
    expect(camera.liveTracks()).toBe(1);
  });

  it('"카메라 끄기"를 누르면 카메라를 끄고(트랙을 멈춤) 카메라 화면이 사라지며 다시 "카메라 켜기"가 보인다(결정 0722의 1번)', async () => {
    const { user } = await openPage();
    await turnOnCamera(user);

    await user.click(page().getByRole('button', { name: '카메라 끄기' }));

    expect(camera.liveTracks()).toBe(0);
    expect(camera.activeReaders()).toBe(0);
    expect(page().queryByLabelText('카메라 화면')).not.toBeInTheDocument();
    expect(page().getByRole('button', { name: '카메라 켜기' })).toHaveFocus();
  });

  it('카메라를 여는 동안에는 "카메라 켜기"를 누를 수 없다', async () => {
    const { user } = await openPage();
    const release = camera.hold();

    await user.click(page().getByRole('button', { name: '카메라 켜기' }));

    expect(page().getByRole('button', { name: '카메라 켜기' })).toBeDisabled();
    release();
    await waitFor(() => expect(camera.activeReaders()).toBe(1));
  });

  it.each([
    ['거절함(NotAllowedError)', () => camera.setMode('deny')],
    ['카메라가 없음(NotFoundError)', () => camera.setMode('none')],
    ['브라우저가 카메라를 열지 못함(보안 출처가 아님)', () => camera.setMode('unsupported')],
    ['읽기 라이브러리를 불러오지 못함', () => camera.failDecoderLoad()],
  ])('R15: 카메라를 %s이면 카메라 자리에 안내를 보이고 그 아래 "카메라 켜기"를 남기며, 예매번호 칸은 그대로 쓸 수 있다', async (_, arrange) => {
    const { user } = await openPage();
    arrange();

    await user.click(page().getByRole('button', { name: '카메라 켜기' }));

    expect(await page().findByText(CAMERA_UNAVAILABLE)).toBeInTheDocument();
    expect(page().getByRole('button', { name: '카메라 켜기' })).toBeEnabled();
    expect(page().queryByLabelText('카메라 화면')).not.toBeInTheDocument();
    expect(camera.liveTracks()).toBe(0);
    expect(camera.activeReaders()).toBe(0);
    expect(numberInput()).toBeEnabled();
  });

  it('카메라를 쓸 수 없다는 안내 뒤 허용으로 바꾸고 "카메라 켜기"를 다시 누르면 켜진다(결정 0722의 2번)', async () => {
    const { user } = await openPage();
    camera.setMode('deny');
    await user.click(page().getByRole('button', { name: '카메라 켜기' }));
    await page().findByText(CAMERA_UNAVAILABLE);

    camera.setMode('allow');
    await turnOnCamera(user);

    expect(page().queryByText(CAMERA_UNAVAILABLE)).not.toBeInTheDocument();
    expect(page().getByLabelText('카메라 화면')).toBeInTheDocument();
  });

  it('켜 둔 카메라가 저절로 끊기면(앱 바꿈, 권한 회수, 다른 앱이 가져감) 읽기를 멈추고 카메라를 쓸 수 없다는 안내와 "카메라 켜기"를 보인다', async () => {
    const { user } = await openPage();
    await turnOnCamera(user);

    act(() => {
      camera.disconnect();
    });

    expect(await page().findByText(CAMERA_UNAVAILABLE)).toBeInTheDocument();
    expect(page().getByRole('button', { name: '카메라 켜기' })).toBeEnabled();
    expect(page().queryByRole('button', { name: '카메라 끄기' })).not.toBeInTheDocument();
    expect(page().queryByLabelText('카메라 화면')).not.toBeInTheDocument();
    expect(camera.activeReaders()).toBe(0);
    expect(camera.liveTracks()).toBe(0);

    // 다시 켤 수 있다.
    await turnOnCamera(user);
    expect(page().queryByText(CAMERA_UNAVAILABLE)).not.toBeInTheDocument();
  });

  it('직원이 "카메라 끄기"로 끈 뒤에는 카메라를 쓸 수 없다는 안내를 보이지 않는다', async () => {
    const { user } = await openPage();
    await turnOnCamera(user);

    await user.click(page().getByRole('button', { name: '카메라 끄기' }));
    act(() => {
      camera.disconnect();
    });

    expect(page().queryByText(CAMERA_UNAVAILABLE)).not.toBeInTheDocument();
    expect(page().getByRole('button', { name: '카메라 켜기' })).toBeInTheDocument();
  });

  it('카메라를 쓸 수 없다는 안내는 처음부터 있던 빈 알림 영역(aria-live)에 글만 넣어 화면 읽기 프로그램이 읽게 한다', async () => {
    const { user } = await openPage();
    const live = screen.getByRole('main').querySelector('[aria-live="polite"]');
    expect(live).not.toBeNull();
    expect(live).toHaveTextContent('');
    camera.setMode('deny');

    await user.click(page().getByRole('button', { name: '카메라 켜기' }));

    expect(await page().findByText(CAMERA_UNAVAILABLE)).toBeInTheDocument();
    expect(screen.getByRole('main').querySelector('[aria-live="polite"]')).toBe(live);
    expect(live).toHaveTextContent(CAMERA_UNAVAILABLE);
  });

  it('R15: 카메라를 켠 채 화면을 떠나면 카메라를 끄고 읽기를 멈춘다', async () => {
    server.use(staffPerformancesHandler([performance]));
    const { router, user } = await openPage();
    await turnOnCamera(user);

    await act(() => router.navigate('/staff'));

    await page().findByText('입장할 회차를 골라 주세요.');
    await waitFor(() => expect(camera.liveTracks()).toBe(0));
    expect(camera.activeReaders()).toBe(0);
  });

  it('카메라를 여는 중에 화면을 떠나면 늦게 열린 카메라도 바로 끈다', async () => {
    const { router, user } = await openPage();
    const release = camera.hold();
    await user.click(page().getByRole('button', { name: '카메라 켜기' }));

    await act(() => router.navigate('/staff'));
    await page().findByText('입장할 회차를 골라 주세요.');
    release();

    await waitFor(() => expect(camera.requests).toHaveLength(1));
    await act(() => Promise.resolve());
    await waitFor(() => expect(camera.liveTracks()).toBe(0));
    expect(camera.activeReaders()).toBe(0);
  });
});

describe('입장 처리 화면: QR 코드로 입장 처리', () => {
  it('R15: QR 코드를 읽으면 읽기를 멈추고 그 입장 코드로 고른 회차에 입장 처리를 보내, 초록 "입장 완료"와 예매번호·좌석·매수를 보인다', async () => {
    const { user } = await openPage();
    const requests = checkIns(ok);
    await turnOnCamera(user);

    expect(show(ENTRY_CODE)).toBe(1);

    const done = await page().findByRole('status');
    expect(done).toHaveTextContent('입장 완료');
    expect(done).toHaveTextContent('예매번호 2026-1201-4839-2071');
    expect(done).toHaveTextContent('좌석 A1, A2 · 2매');
    expect(requests).toEqual([{ performanceId: '1', authorization: 'Bearer token-1', body: { entryCode: ENTRY_CODE } }]);
    expect(page().getByRole('button', { name: '다음 표 찍기' })).toBeEnabled();
    // 결과가 떠 있어도 카메라 화면은 켜 둔다(읽기만 멈춘다).
    expect(page().getByLabelText('카메라 화면')).toBeInTheDocument();
    expect(camera.liveTracks()).toBe(1);
  });

  it('R15: 결과가 떠 있는 동안에는 같은 QR 코드가 카메라 앞에 남아도 읽지 않고, "다음 표 찍기"를 누르면 결과를 비우고 다시 읽는다', async () => {
    const { user } = await openPage();
    const requests = checkIns(ok, () => problemWith(409, 'ALREADY_CHECKED_IN', { checkedInAt: '2026-12-20T09:30:00Z' }));
    await turnOnCamera(user);
    show(ENTRY_CODE);
    await page().findByRole('status');

    expect(show(ENTRY_CODE)).toBe(0);
    await settleRequests();
    expect(requests).toHaveLength(1);

    await user.click(page().getByRole('button', { name: '다음 표 찍기' }));

    expect(result()).toBeNull();
    expect(camera.activeReaders()).toBe(1);
    // 카메라를 켠 채면 초점은 카메라 화면이고 예매번호 칸이 아니다(휴대폰 키패드가 뜨지 않게, 결정 0734).
    expect(cameraView()).toHaveFocus();
    expect(numberInput()).not.toHaveFocus();
    expect(show(ENTRY_CODE)).toBe(1);
    expect(await page().findByRole('alert')).toHaveTextContent('이미 입장한 표입니다 (18:30 입장)');
    expect(requests).toHaveLength(2);
  });

  it('R15: 요청 중에는 읽지 않고 "확인"을 누를 수 없으며, 같은 QR 코드를 연달아 보여도 요청은 하나다', async () => {
    const { open, opened } = gate();
    const { user } = await openPage();
    const requests = checkIns(async () => {
      await opened;
      return ok(undefined);
    });
    await turnOnCamera(user);
    await user.type(numberInput(), '2026120148392071');

    expect(show(ENTRY_CODE)).toBe(1);
    expect(show(ENTRY_CODE)).toBe(0);

    await waitFor(() => expect(confirmButton()).toBeDisabled());
    expect(camera.activeReaders()).toBe(0);
    open();
    await page().findByRole('status');
    expect(requests).toHaveLength(1);
    expect(camera.activeReaders()).toBe(0);
  });

  it.each([
    ['다른 주소의 QR 코드', 'https://example.com/ticket'],
    ['소문자 입장 코드', ENTRY_CODE.toLowerCase()],
    ['31자 입장 코드', ENTRY_CODE.slice(0, -1)],
    ['33자 입장 코드', `${ENTRY_CODE}0`],
    ['16진수가 아닌 글자', ENTRY_CODE.replace(/.$/, 'G')],
    ['앞에 빈칸', ` ${ENTRY_CODE}`],
  ])('R15: 읽은 글자가 입장 코드 모양이 아니면(%s) 요청 없이 "확인할 수 없는 표입니다."를 거절로 보인다', async (_, text) => {
    const { user } = await openPage();
    const requests = checkIns(ok);
    await turnOnCamera(user);

    show(text);

    const rejected = await page().findByRole('alert');
    expect(rejected).toHaveTextContent(REJECTED);
    expect(rejected).toHaveTextContent(MESSAGE.TICKET_NOT_FOUND);
    expect(page().getByRole('button', { name: '다음 표 찍기' })).toBeInTheDocument();
    expect(camera.activeReaders()).toBe(0);
    await settleRequests();
    expect(requests).toEqual([]);
  });

  it.each([
    ['404 TICKET_NOT_FOUND', () => problem(404, 'TICKET_NOT_FOUND'), MESSAGE.TICKET_NOT_FOUND],
    ['409 TICKET_REPLACED', () => problem(409, 'TICKET_REPLACED'), MESSAGE.TICKET_REPLACED],
    ['409 TICKET_CANCELED', () => problem(409, 'TICKET_CANCELED'), MESSAGE.TICKET_CANCELED],
    [
      '409 WRONG_PERFORMANCE',
      () =>
        problemWith(409, 'WRONG_PERFORMANCE', {
          performance: aPerformance({ id: 2, startsAt: '2026-12-21T10:30:00Z', venue: '대학로 커튼홀' }),
        }),
      '다른 회차의 표입니다 (2026. 12. 21.(월) 19:30 · 대학로 커튼홀)',
    ],
    [
      '409 WRONG_PERFORMANCE(같은 공연장·같은 날 23:55 회차, #186)',
      () =>
        problemWith(409, 'WRONG_PERFORMANCE', {
          performance: aPerformance({ id: 2, startsAt: '2026-12-20T14:55:00Z', venue: '대학로 커튼홀' }),
        }),
      '다른 회차의 표입니다 (2026. 12. 20.(일) 23:55 · 대학로 커튼홀)',
    ],
    ['409 WRONG_PERFORMANCE(덧붙임 항목 없음)', () => problem(409, 'WRONG_PERFORMANCE'), '다른 회차의 표입니다.'],
    [
      '409 ALREADY_CHECKED_IN',
      () => problemWith(409, 'ALREADY_CHECKED_IN', { checkedInAt: '2026-12-20T09:32:00Z' }),
      '이미 입장한 표입니다 (18:32 입장)',
    ],
    ['409 ALREADY_CHECKED_IN(덧붙임 항목 없음)', () => problem(409, 'ALREADY_CHECKED_IN'), '이미 입장한 표입니다.'],
  ])('R15: 표의 거절 %s면 빨강 "입장할 수 없습니다" 아래에 이유를 보이고 "다음 표 찍기"를 둔다', async (_, respond, message) => {
    const { user } = await openPage();
    checkIns(respond);
    await turnOnCamera(user);

    show(ENTRY_CODE);

    const rejected = await page().findByRole('alert');
    expect(rejected).toHaveTextContent(REJECTED);
    expect(within(rejected).getByText(message)).toBeInTheDocument();
    expect(page().getByRole('button', { name: '다음 표 찍기' })).toBeEnabled();
    expect(page().queryByRole('status')).not.toBeInTheDocument();
  });

  it.each([
    ['409 CHECK_IN_CLOSED', () => problem(409, 'CHECK_IN_CLOSED'), MESSAGE.CHECK_IN_CLOSED],
    ['404 NOT_FOUND(회차)', () => problem(404, 'NOT_FOUND'), MESSAGE.NOT_FOUND],
  ])('R15: %s면 거절 아래 버튼이 "다음 표 찍기" 대신 "회차 바꾸기"(/staff)다(결정 0722의 4번)', async (_, respond, message) => {
    const { user } = await openPage();
    checkIns(respond);
    await turnOnCamera(user);

    show(ENTRY_CODE);

    const rejected = await page().findByRole('alert');
    expect(rejected).toHaveTextContent(REJECTED);
    expect(rejected).toHaveTextContent(message);
    expect(page().queryByRole('button', { name: '다음 표 찍기' })).not.toBeInTheDocument();
    const links = page().getAllByRole('link', { name: '회차 바꾸기' });
    expect(links).toHaveLength(2);
    expect(links[1]).toHaveAttribute('href', '/staff');
    expect(camera.activeReaders()).toBe(0);
  });

  it.each([
    ['400 INVALID_INPUT', () => problem(400, 'INVALID_INPUT'), MESSAGE.INVALID_INPUT],
    ['500 INTERNAL_ERROR', () => problem(500, 'INTERNAL_ERROR'), MESSAGE.INTERNAL_ERROR],
    ['응답 없음', () => HttpResponse.error(), MESSAGE.NO_RESPONSE],
  ])('%s면 결과 자리에 7.6 문구만 보이고(입장할 수 없다고 하지 않는다) "다음 표 찍기"로 다시 찍는다', async (_, respond, message) => {
    const { user } = await openPage();
    const requests = checkIns(respond, ok);
    await turnOnCamera(user);

    show(ENTRY_CODE);

    const error = await page().findByRole('alert');
    expect(error).toHaveTextContent(message);
    expect(error).not.toHaveTextContent(REJECTED);
    await user.click(page().getByRole('button', { name: '다음 표 찍기' }));
    show(ENTRY_CODE);
    expect(await page().findByRole('status')).toHaveTextContent('입장 완료');
    expect(requests).toHaveLength(2);
  });

  it('R6: 입장 처리가 403 FORBIDDEN이면 "직원만 쓸 수 있는 화면입니다."로 바꾸고 카메라를 끈다', async () => {
    const { user } = await openPage();
    checkIns(() => problem(403, 'FORBIDDEN'));
    await turnOnCamera(user);

    show(ENTRY_CODE);

    expect(await page().findByRole('alert')).toHaveTextContent(STAFF_ONLY);
    expect(page().queryByRole('button', { name: /카메라/ })).not.toBeInTheDocument();
    expect(page().queryByRole('textbox', { name: '예매번호' })).not.toBeInTheDocument();
    await waitFor(() => expect(camera.liveTracks()).toBe(0));
  });

  it('R6: 입장 처리가 401 AUTH_REQUIRED면 토큰을 지우고 로그인 화면으로 보내며 카메라를 끈다', async () => {
    const { router, user } = await openPage();
    checkIns(() => problem(401, 'AUTH_REQUIRED'));
    await turnOnCamera(user);

    show(ENTRY_CODE);

    expect(await screen.findByText('로그인이 필요합니다.')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/login');
    expect(getAccessToken()).toBeNull();
    await waitFor(() => expect(camera.liveTracks()).toBe(0));
  });

  it('요청 중에 화면을 떠났다가 늦게 온 응답으로는 아무것도 하지 않는다', async () => {
    const { open, opened } = gate();
    server.use(worksHandler([]));
    const { router, user } = await openPage();
    checkIns(async () => {
      await opened;
      return ok(undefined);
    });
    await turnOnCamera(user);
    show(ENTRY_CODE);

    await act(() => router.navigate('/'));
    await page().findByRole('heading', { level: 1, name: '공연 목록' });
    open();
    await act(() => settleRequests());

    expect(router.state.location.pathname).toBe('/');
    expect(screen.queryByText('입장 완료')).not.toBeInTheDocument();
  });
});

describe('입장 처리 화면: 예매번호로 입장 처리', () => {
  it.each([
    ['숫자만', '2026120148392071'],
    ['하이픈을 친 번호', '2026-1201-4839-2071'],
  ])('R15: %s 쳐도 4·8·12자리 뒤에 하이픈을 넣어 보이고, 16자리가 되면 "확인"을 누를 수 있다', async (_, typed) => {
    const { user } = await openPage();

    await user.type(numberInput(), typed.slice(0, -1));
    expect(confirmButton()).toBeDisabled();
    await user.type(numberInput(), typed.slice(-1));

    expect(numberInput()).toHaveValue('2026-1201-4839-2071');
    expect(confirmButton()).toBeEnabled();
  });

  it('숫자를 치는 동안의 모양: 4자리 뒤에 친 하이픈은 남고, 다음 숫자를 치면 하이픈이 들어가며, 지우면 거꾸로 돌아간다', async () => {
    const { user } = await openPage();

    await user.type(numberInput(), '2026');
    expect(numberInput()).toHaveValue('2026');
    await user.type(numberInput(), '-');
    expect(numberInput()).toHaveValue('2026-');
    await user.type(numberInput(), '1');
    expect(numberInput()).toHaveValue('2026-1');
    await user.type(numberInput(), '{Backspace}');
    expect(numberInput()).toHaveValue('2026-');
    await user.type(numberInput(), '{Backspace}');
    expect(numberInput()).toHaveValue('2026');
    await user.type(numberInput(), '1201');
    expect(numberInput()).toHaveValue('2026-1201');
  });

  it.each([
    ['빈칸으로 나눈 번호', '2026 1201 4839 2071', '2026-1201-4839-2071'],
    ['숫자가 아닌 글자', '2026a1201b4839c2071', '2026-1201-4839-2071'],
    ['16자리를 넘는 숫자', '20261201483920719999', '2026-1201-4839-2071'],
  ])('%s를 붙여 넣으면 숫자 16자리까지만 하이픈을 넣어 보인다', async (_, pasted, shown) => {
    const { user } = await openPage();

    await user.click(numberInput());
    await user.paste(pasted);

    expect(numberInput()).toHaveValue(shown);
    expect(confirmButton()).toBeEnabled();
  });

  it('R15: "확인"은 하이픈을 넣은 예매번호를 { reservationNumber }로 보내고, 결과 뒤 초점은 예매번호 칸이다', async () => {
    const { user } = await openPage();
    const requests = checkIns(ok);
    await user.type(numberInput(), '2026120148392071');

    await user.click(confirmButton());

    expect(await page().findByRole('status')).toHaveTextContent('입장 완료');
    expect(requests.map((request) => request.body)).toEqual([{ reservationNumber: '2026-1201-4839-2071' }]);
    // 결과 뒤 초점은 결과를 그린 뒤의 effect가 옮기므로, 결과가 보인 순간이 아니라 초점이 옮겨질 때까지 기다린다(#192).
    await waitFor(() => expect(numberInput()).toHaveFocus());
  });

  it('R15: Enter도 "확인"과 같고, 16자리가 아니면 Enter로도 보내지 않는다', async () => {
    const { user } = await openPage();
    const requests = checkIns(ok);

    await user.type(numberInput(), '202612014839207{Enter}');
    await settleRequests();
    expect(requests).toEqual([]);

    await user.type(numberInput(), '1{Enter}');
    expect(await page().findByRole('status')).toHaveTextContent('입장 완료');
    expect(requests.map((request) => request.body)).toEqual([{ reservationNumber: '2026-1201-4839-2071' }]);
  });

  it('결과가 떠 있어도 칸에 쳐서 "확인"을 누르면 새 결과로 바꾸고, 카메라는 그래도 읽지 않는다(결정 0722의 3번)', async () => {
    const { user } = await openPage();
    const requests = checkIns(ok, () => problem(409, 'TICKET_CANCELED'));
    await turnOnCamera(user);
    show(ENTRY_CODE);
    await page().findByRole('status');

    await user.type(numberInput(), '2026120148392072{Enter}');

    const rejected = await page().findByRole('alert');
    expect(rejected).toHaveTextContent(MESSAGE.TICKET_CANCELED);
    expect(page().queryByRole('status')).not.toBeInTheDocument();
    expect(requests.map((request) => request.body)).toEqual([{ entryCode: ENTRY_CODE }, { reservationNumber: '2026-1201-4839-2072' }]);
    expect(camera.activeReaders()).toBe(0);
  });

  it('"다음 표 찍기"는 결과와 예매번호 칸을 비우고 초점을 칸에 두며, 카메라를 끈 상태면 읽기를 시작하지 않는다', async () => {
    const { user } = await openPage();
    checkIns(ok);
    await user.type(numberInput(), '2026120148392071{Enter}');
    await page().findByRole('status');

    await user.click(page().getByRole('button', { name: '다음 표 찍기' }));

    expect(result()).toBeNull();
    expect(numberInput()).toHaveValue('');
    expect(numberInput()).toHaveFocus();
    expect(camera.activeReaders()).toBe(0);
    expect(camera.requests).toEqual([]);
  });

  it('R15: 예매번호로 입장 완료가 뜨면 칸을 비워, 다음 번호를 바로 쳐서 Enter로 보낼 수 있다(같은 번호를 다시 보내지 않는다)', async () => {
    const { user } = await openPage();
    const requests = checkIns(ok);
    await user.type(numberInput(), '2026120148392071{Enter}');
    expect(await page().findByRole('status')).toHaveTextContent('입장 완료');

    expect(numberInput()).toHaveValue('');
    expect(numberInput()).toHaveFocus();
    await user.keyboard('{Enter}');
    await settleRequests();
    expect(requests).toHaveLength(1);
    expect(page().getByRole('status')).toHaveTextContent('입장 완료');

    await user.keyboard('2026120148392072{Enter}');

    await waitFor(() => expect(requests).toHaveLength(2));
    expect(requests.map((request) => request.body)).toEqual([
      { reservationNumber: '2026-1201-4839-2071' },
      { reservationNumber: '2026-1201-4839-2072' },
    ]);
  });

  it.each([
    ['표의 거절(확인할 수 없는 표)', () => problem(404, 'TICKET_NOT_FOUND')],
    ['그 밖의 오류(응답 없음)', () => HttpResponse.error()],
  ])('R15: 예매번호로 보낸 결과가 %s면 번호를 남긴 채 전체 선택해, 바로 치면 새 번호로 바뀐다', async (_, respond) => {
    const { user } = await openPage();
    const requests = checkIns(respond, ok);
    await user.type(numberInput(), '2026120148392071{Enter}');
    await page().findByRole('alert');

    const input = numberInput() as HTMLInputElement;
    expect(input).toHaveValue('2026-1201-4839-2071');
    // 칸은 번호를 치는 동안 이미 초점을 가져, 초점만 기다리면 결과 뒤 effect(초점·전체 선택) 전에도 참이다. 전체 선택될 때까지 기다린다(#192).
    await waitFor(() => expect([input.selectionStart, input.selectionEnd]).toEqual([0, input.value.length]));
    expect(input).toHaveFocus();

    await user.keyboard('2026120148392072{Enter}');

    expect(await page().findByRole('status')).toHaveTextContent('입장 완료');
    expect(requests.map((request) => request.body)).toEqual([
      { reservationNumber: '2026-1201-4839-2071' },
      { reservationNumber: '2026-1201-4839-2072' },
    ]);
  });

  it.each([
    ['입장 완료', ok],
    ['거절', () => problem(404, 'TICKET_NOT_FOUND')],
  ])('R15: 요청 중에 칸을 고쳐 치기 시작했으면 결과(%s)가 와도 친 글자를 비우거나 전체 선택하지 않는다', async (_, respond) => {
    const { open, opened } = gate();
    const { user } = await openPage();
    checkIns(async (body) => {
      await opened;
      return respond(body);
    });
    await user.type(numberInput(), '2026120148392071{Enter}');
    await user.type(numberInput(), '{Backspace}{Backspace}{Backspace}{Backspace}{Backspace}9');

    open();

    await waitFor(() => expect(result()).not.toBeNull());
    const input = numberInput() as HTMLInputElement;
    expect(input).toHaveValue('2026-1201-4839-9');
    expect(input.selectionStart).toBe(input.value.length);
  });

  it('카메라로 읽은 결과가 와도 예매번호 칸에 치던 글자는 그대로 둔다', async () => {
    const { user } = await openPage();
    checkIns(ok);
    await turnOnCamera(user);
    await user.type(numberInput(), '2026');

    show(ENTRY_CODE);

    expect(await page().findByRole('status')).toHaveTextContent('입장 완료');
    expect(numberInput()).toHaveValue('2026');
  });

  it('결과가 떠 있는 동안 칸으로 보낸 요청이 끝나기 전에는 "다음 표 찍기"를 누를 수 없다', async () => {
    const { open, opened } = gate();
    const { user } = await openPage();
    let count = 0;
    checkIns(async () => {
      count += 1;
      if (count === 2) await opened;
      return ok(undefined);
    });
    await user.type(numberInput(), '2026120148392071{Enter}');
    await page().findByRole('status');

    // 입장 완료 뒤 칸이 비므로 다음 번호를 쳐서 보낸다.
    await user.type(numberInput(), '2026120148392072{Enter}');

    await waitFor(() => expect(page().getByRole('button', { name: '다음 표 찍기' })).toBeDisabled());
    open();
    await waitFor(() => expect(page().getByRole('button', { name: '다음 표 찍기' })).toBeEnabled());
  });

  it('요청 중에는 "확인"과 Enter로 다시 보내지 않는다', async () => {
    const { open, opened } = gate();
    const { user } = await openPage();
    const requests = checkIns(async () => {
      await opened;
      return ok(undefined);
    });
    await user.type(numberInput(), '2026120148392071');

    fireEvent.submit(numberInput());
    fireEvent.submit(numberInput());

    await waitFor(() => expect(confirmButton()).toBeDisabled());
    open();
    await page().findByRole('status');
    expect(requests).toHaveLength(1);
  });
});

// '다음 표 찍기' 뒤 초점(결정 0734, 사람이 정함): 카메라 화면이 보이면 카메라 화면, 없으면(꺼짐, 켜는 중, 쓸 수 없음 안내) 예매번호 칸.
// 휴대폰은 입력 칸에 초점이 가면 키패드를 띄우므로, 카메라로 연달아 찍을 때는 칸에 초점을 두지 않는다. 키패드는 자동 검사로 볼 수 없어 초점의 자리로 본다.
describe('입장 처리 화면: "다음 표 찍기" 뒤 초점', () => {
  /** 요소가 초점을 받는 순간에 결과 자리가 이미 비었는지 기록한다(결과가 사라지기 전에 초점을 옮기면 사라질 결과 아래로 화면이 밀린다). */
  function recordResultAtFocus(element: HTMLElement) {
    const seen: boolean[] = [];
    element.addEventListener('focus', () => seen.push(result() === null));
    return seen;
  }

  function nextTicketButton() {
    return page().getByRole('button', { name: '다음 표 찍기' });
  }

  it('R15: 카메라를 켠 채 누르면 초점은 이름이 "카메라 화면"인 카메라 화면이고 예매번호 칸이 아니며, 결과가 사라진 뒤에 옮긴다', async () => {
    const { user } = await openPage();
    checkIns(ok);
    await turnOnCamera(user);
    show(ENTRY_CODE);
    await page().findByRole('status');
    const seen = recordResultAtFocus(cameraView());

    await user.click(nextTicketButton());

    expect(cameraView()).toHaveFocus();
    expect(cameraView()).toHaveAccessibleName('카메라 화면');
    expect(numberInput()).not.toHaveFocus();
    expect(seen).toEqual([true]);
    // 카메라 화면은 Tab 순서에 들지 않는다(초점은 '다음 표 찍기'가 옮길 때만 받는다).
    expect(cameraView()).toHaveAttribute('tabindex', '-1');
  });

  it('R15: 카메라 화면에 초점이 있을 때 카메라로 읽은 결과가 와도 초점을 옮기지 않는다', async () => {
    const { user } = await openPage();
    checkIns(ok, () => problem(409, 'TICKET_CANCELED'));
    await turnOnCamera(user);
    show(ENTRY_CODE);
    await page().findByRole('status');
    await user.click(nextTicketButton());

    show(ENTRY_CODE);

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.TICKET_CANCELED);
    expect(cameraView()).toHaveFocus();
  });

  it('R15: 카메라를 끈 채 누르면 초점은 예매번호 칸이고, 결과가 사라진 뒤에 옮긴다', async () => {
    const { user } = await openPage();
    checkIns(() => problem(404, 'TICKET_NOT_FOUND'));
    await user.type(numberInput(), '2026120148392071{Enter}');
    await page().findByRole('alert');
    // 결과 뒤 effect가 칸에 초점을 두고 전체 선택할 때까지 기다린다. 그 전에 초점을 옮겨 두면 effect가 칸으로 되돌린다(#192).
    const input = numberInput() as HTMLInputElement;
    await waitFor(() => expect([input.selectionStart, input.selectionEnd]).toEqual([0, input.value.length]));
    // 결과 뒤 초점이 이미 칸이라, '다음 표 찍기'로 옮겨 둔 뒤 누른다.
    nextTicketButton().focus();
    const seen = recordResultAtFocus(numberInput());

    await user.click(nextTicketButton());

    expect(numberInput()).toHaveFocus();
    expect(seen).toEqual([true]);
  });

  it('R15: 결과가 뜬 동안 "카메라 끄기"로 끈 뒤 누르면 초점은 예매번호 칸이다', async () => {
    const { user } = await openPage();
    checkIns(ok);
    await turnOnCamera(user);
    show(ENTRY_CODE);
    await page().findByRole('status');
    await user.click(page().getByRole('button', { name: '카메라 끄기' }));
    expect(page().getByRole('button', { name: '카메라 켜기' })).toHaveFocus();

    await user.click(nextTicketButton());

    expect(numberInput()).toHaveFocus();
    expect(camera.activeReaders()).toBe(0);
  });

  it('R15: 결과가 뜬 동안 카메라를 켠 뒤 누르면 초점은 카메라 화면이다', async () => {
    const { user } = await openPage();
    checkIns(ok);
    await user.type(numberInput(), '2026120148392071{Enter}');
    await page().findByRole('status');
    await user.click(page().getByRole('button', { name: '카메라 켜기' }));
    await page().findByRole('button', { name: '카메라 끄기' });
    // 결과가 떠 있으니 아직 읽지 않는다.
    expect(camera.activeReaders()).toBe(0);

    await user.click(nextTicketButton());

    expect(cameraView()).toHaveFocus();
    expect(camera.activeReaders()).toBe(1);
  });

  it('R15: 카메라를 켜는 중에 누르면 초점은 예매번호 칸이고, 그 뒤 카메라가 켜져도 초점을 옮기지 않는다', async () => {
    const { user } = await openPage();
    checkIns(ok);
    await user.type(numberInput(), '2026120148392071{Enter}');
    await page().findByRole('status');
    const release = camera.hold();
    await user.click(page().getByRole('button', { name: '카메라 켜기' }));
    expect(page().getByRole('button', { name: '카메라 켜기' })).toBeDisabled();

    await user.click(nextTicketButton());

    expect(numberInput()).toHaveFocus();
    release();
    await waitFor(() => expect(camera.activeReaders()).toBe(1));
    expect(numberInput()).toHaveFocus();
  });

  it('R15: 카메라를 쓸 수 없다는 안내가 보일 때 누르면 초점은 예매번호 칸이다', async () => {
    const { user } = await openPage();
    checkIns(ok);
    camera.setMode('deny');
    await user.click(page().getByRole('button', { name: '카메라 켜기' }));
    await page().findByText(CAMERA_UNAVAILABLE);
    await user.type(numberInput(), '2026120148392071{Enter}');
    await page().findByRole('status');
    nextTicketButton().focus();

    await user.click(nextTicketButton());

    expect(numberInput()).toHaveFocus();
  });

  it('R15: 결과가 뜬 동안 켜 둔 카메라가 저절로 끊긴 뒤 누르면 초점은 예매번호 칸이다', async () => {
    const { user } = await openPage();
    checkIns(ok);
    await turnOnCamera(user);
    show(ENTRY_CODE);
    await page().findByRole('status');
    act(() => {
      camera.disconnect();
    });
    await page().findByText(CAMERA_UNAVAILABLE);

    await user.click(nextTicketButton());

    expect(numberInput()).toHaveFocus();
    expect(page().queryByLabelText('카메라 화면')).not.toBeInTheDocument();
  });
});

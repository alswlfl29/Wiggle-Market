import { expect, test, type Page } from '@playwright/test';

const META = { request_id: 'req-trade-reservation-150', server_time: '2026-12-22T05:00:00Z' };

const TINY_PNG_BUFFER = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+X2dIAAAAASUVORK5CYII=',
  'base64',
);

const AUTHOR_PROFILE = {
  id: '7',
  role: 'MEMBER',
  name: '봄이맘',
  nickname: '봄이네',
  email: 'bom@example.com',
  phone: '01012345678',
  region: '서교동',
  profile_image_url: null,
};

const BUYER_PROFILE = {
  id: '8',
  role: 'MEMBER',
  name: '달래맘',
  nickname: '달래맘',
  email: 'dallae@example.com',
  phone: '01087654321',
  region: '서교동',
  profile_image_url: null,
};

function createTradeDetail(overrides: Record<string, unknown> = {}) {
  return {
    id: '101',
    title: '아이 원목 장난감 정리해요',
    trade_type: 'USED',
    price: 15000,
    status: 'AVAILABLE',
    region: {
      id: '31',
      code: '1144010400',
      name: '서교동',
      level: 'DONG',
      path: [
        { id: '1', name: '서울특별시', level: 'SIDO' },
        { id: '14', name: '마포구', level: 'SIGUNGU' },
        { id: '31', name: '서교동', level: 'DONG' },
      ],
    },
    category_id: '11',
    representative_image: {
      id: '501',
      purpose: 'TRADE_IMAGE',
      mime_type: 'image/jpeg',
      byte_size: 184320,
      content_url: '/api/v1/files/501/content',
    },
    created_at: '2026-12-22T01:00:00.000000Z',
    body: '아이가 아끼며 사용한 원목 장난감이에요.',
    meeting_place: '마포역 2번 출구',
    images: [
      {
        id: '501',
        purpose: 'TRADE_IMAGE',
        mime_type: 'image/jpeg',
        byte_size: 184320,
        content_url: '/api/v1/files/501/content',
      },
    ],
    author: { id: '7', nickname: '봄이네' },
    viewer: { is_author: true, can_edit: true, can_delete: true, can_message: false },
    ...overrides,
  };
}

function createConversationDetail(overrides: Record<string, unknown> = {}) {
  return {
    id: '401',
    post: {
      id: '101',
      title: '아이 원목 장난감 정리해요',
      trade_type: 'USED',
      price: 15000,
      status: 'AVAILABLE',
      deleted: false,
      representative_image: {
        id: '501',
        purpose: 'TRADE_IMAGE',
        mime_type: 'image/jpeg',
        byte_size: 184320,
        content_url: '/api/v1/files/501/content',
      },
    },
    other_member: { id: '8', nickname: '달래맘' },
    last_message: {
      id: '900',
      conversation_id: '401',
      kind: 'USER',
      sender: { id: '8', nickname: '달래맘' },
      sequence_no: '1',
      body: '안녕하세요! 오늘 직거래 가능할까요?',
      system_event: null,
      created_at: '2026-12-22T02:00:00Z',
    },
    last_message_at: '2026-12-22T02:00:00Z',
    new_message_count: 0,
    seen_sequence: '1',
    last_sequence: '1',
    can_send: true,
    can_confirm: true,
    can_cancel: false,
    can_complete: false,
    reservation: null,
    ...overrides,
  };
}

async function setupStaticAssetRoutes(page: Page) {
  await page.route('**/api/v1/files/*/content', (route) =>
    route.fulfill({ status: 200, contentType: 'image/png', body: TINY_PNG_BUFFER }),
  );
  await page.route('**/api/v1/conversations/*/seen', (route) => {
    const body = route.request().postDataJSON() as { seen_sequence?: string } | null;
    return route.fulfill({
      json: {
        data: {
          conversation_id: '401',
          seen_sequence: body?.seen_sequence ?? '1',
          new_message_count: 0,
        },
        meta: META,
      },
    });
  });
  await page.route('**/api/v1/conversations/*/stream', (route) =>
    route.fulfill({
      contentType: 'text/event-stream',
      body: 'event: connected\ndata: {"conversation_id":"401"}\n\n',
    }),
  );
}

test('author completes full reservation lifecycle (confirm -> cancel -> re-confirm with expected_latest_reservation_id -> complete -> post-complete messaging & detail badge)', async ({
  page,
}) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await setupStaticAssetRoutes(page);

  let currentStatus: 'AVAILABLE' | 'RESERVED' | 'COMPLETED' = 'AVAILABLE';
  let currentReservation: Record<string, unknown> | null = null;
  let latestReservationHistory: Record<string, unknown> | null = null;
  let nextSequence = 2;
  let nextMessageId = 901;

  const confirmBodies: Array<Record<string, unknown>> = [];
  const cancelReservationIds: string[] = [];
  const completeReservationIds: string[] = [];
  const sentMessageBodies: string[] = [];

  const messages: Array<Record<string, unknown>> = [
    {
      id: '900',
      conversation_id: '401',
      kind: 'USER',
      sender: { id: '8', nickname: '달래맘' },
      sequence_no: '1',
      body: '안녕하세요! 오늘 직거래 가능할까요?',
      system_event: null,
      created_at: '2026-12-22T02:00:00Z',
    },
  ];

  await page.route('**/api/v1/me', (route) =>
    route.fulfill({ json: { data: AUTHOR_PROFILE, meta: META } }),
  );

  await page.route('**/api/v1/me/trades*', (route) =>
    route.fulfill({
      json: {
        data: {
          items: latestReservationHistory ? [latestReservationHistory] : [],
          page: 1,
          size: 50,
          has_next: false,
        },
        meta: META,
      },
    }),
  );

  await page.route('**/api/v1/trade-posts/101', (route) =>
    route.fulfill({
      json: {
        data: createTradeDetail({
          status: currentStatus,
          viewer: {
            is_author: true,
            can_edit: currentStatus === 'AVAILABLE',
            can_delete: currentStatus === 'AVAILABLE',
            can_message: false,
          },
        }),
        meta: META,
      },
    }),
  );

  await page.route('**/api/v1/conversations/401', (route) =>
    route.fulfill({
      json: {
        data: createConversationDetail({
          post: {
            id: '101',
            title: '아이 원목 장난감 정리해요',
            trade_type: 'USED',
            price: 15000,
            status: currentStatus,
            deleted: false,
            representative_image: {
              id: '501',
              purpose: 'TRADE_IMAGE',
              mime_type: 'image/jpeg',
              byte_size: 184320,
              content_url: '/api/v1/files/501/content',
            },
          },
          last_message: messages[messages.length - 1],
          last_message_at: messages[messages.length - 1].created_at,
          last_sequence: String(nextSequence - 1),
          seen_sequence: String(nextSequence - 1),
          can_send: true,
          can_confirm: currentStatus === 'AVAILABLE',
          can_cancel: currentStatus === 'RESERVED',
          can_complete: currentStatus === 'RESERVED',
          reservation: currentReservation,
        }),
        meta: META,
      },
    }),
  );

  await page.route('**/api/v1/conversations/401/messages*', async (route) => {
    if (route.request().method() === 'POST') {
      const payload = route.request().postDataJSON() as { body: string };
      sentMessageBodies.push(payload.body);
      const created = {
        id: String(nextMessageId++),
        conversation_id: '401',
        kind: 'USER',
        sender: { id: '7', nickname: '봄이네' },
        sequence_no: String(nextSequence++),
        body: payload.body,
        system_event: null,
        created_at: '2026-12-22T05:40:00Z',
      };
      messages.push(created);
      return route.fulfill({ status: 201, json: { data: created, meta: META } });
    }
    const afterSeq = new URL(route.request().url()).searchParams.get('after_sequence');
    const filtered = afterSeq
      ? messages.filter((m) => Number(m.sequence_no) > Number(afterSeq))
      : messages;
    const lastReturnedSeq =
      (filtered[filtered.length - 1]?.sequence_no as string | undefined) ?? afterSeq ?? '0';
    return route.fulfill({
      json: {
        data: {
          items: filtered,
          has_more: false,
          next_after_sequence: lastReturnedSeq,
          next_before_sequence: (filtered[0]?.sequence_no as string | undefined) ?? null,
          last_sequence: String(nextSequence - 1),
        },
        meta: META,
      },
    });
  });

  await page.route('**/api/v1/trade-posts/101/reservations', async (route) => {
    const body = route.request().postDataJSON() as Record<string, unknown>;
    confirmBodies.push(body);
    const reservationId = confirmBodies.length === 1 ? '211' : '212';
    currentStatus = 'RESERVED';
    currentReservation = {
      id: reservationId,
      post_id: '101',
      scope: 'THIS_CONVERSATION',
      reserved_member: { id: '8', nickname: '달래맘' },
      status: 'RESERVED',
      created_at: '2026-12-22T05:10:00Z',
      ended_at: null,
    };
    latestReservationHistory = {
      post: {
        id: '101',
        title: '아이 원목 장난감 정리해요',
        trade_type: 'USED',
        price: 15000,
        status: 'RESERVED',
      },
      reservation: {
        id: reservationId,
        post_id: '101',
        reserved_member: { id: '8', nickname: '달래맘' },
        status: 'RESERVED',
        created_at: '2026-12-22T05:10:00Z',
        ended_at: null,
      },
      perspective: 'AUTHOR',
    };
    const systemMessage = {
      id: String(nextMessageId++),
      conversation_id: '401',
      kind: 'SYSTEM',
      sender: null,
      sequence_no: String(nextSequence++),
      body: '달래맘님이 거래 상대로 확정되어 게시글이 예약 중으로 변경됐어요.',
      system_event: 'RESERVED',
      created_at: '2026-12-22T05:10:00Z',
    };
    messages.push(systemMessage);
    return route.fulfill({
      status: 201,
      json: {
        data: {
          reservation: latestReservationHistory.reservation,
          post_status: 'RESERVED',
          system_message: systemMessage,
        },
        meta: META,
      },
    });
  });

  await page.route('**/api/v1/trade-reservations/*/cancel', async (route) => {
    const urlParts = route.request().url().split('/');
    const reservationId = urlParts[urlParts.length - 2];
    cancelReservationIds.push(reservationId);
    currentStatus = 'AVAILABLE';
    currentReservation = null;
    latestReservationHistory = {
      post: {
        id: '101',
        title: '아이 원목 장난감 정리해요',
        trade_type: 'USED',
        price: 15000,
        status: 'AVAILABLE',
      },
      reservation: {
        id: reservationId,
        post_id: '101',
        reserved_member: { id: '8', nickname: '달래맘' },
        status: 'CANCELLED',
        created_at: '2026-12-22T05:10:00Z',
        ended_at: '2026-12-22T05:15:00Z',
      },
      perspective: 'AUTHOR',
    };
    const systemMessage = {
      id: String(nextMessageId++),
      conversation_id: '401',
      kind: 'SYSTEM',
      sender: null,
      sequence_no: String(nextSequence++),
      body: '예약이 취소되어 게시글이 거래 가능으로 돌아갔어요.',
      system_event: 'CANCELLED',
      created_at: '2026-12-22T05:15:00Z',
    };
    messages.push(systemMessage);
    return route.fulfill({
      json: {
        data: {
          reservation: latestReservationHistory.reservation,
          post_status: 'AVAILABLE',
          system_message: systemMessage,
        },
        meta: META,
      },
    });
  });

  await page.route('**/api/v1/trade-reservations/*/complete', async (route) => {
    const urlParts = route.request().url().split('/');
    const reservationId = urlParts[urlParts.length - 2];
    completeReservationIds.push(reservationId);
    currentStatus = 'COMPLETED';
    currentReservation = {
      id: reservationId,
      post_id: '101',
      scope: 'THIS_CONVERSATION',
      reserved_member: { id: '8', nickname: '달래맘' },
      status: 'COMPLETED',
      created_at: '2026-12-22T05:20:00Z',
      ended_at: '2026-12-22T05:30:00Z',
    };
    const systemMessage = {
      id: String(nextMessageId++),
      conversation_id: '401',
      kind: 'SYSTEM',
      sender: null,
      sequence_no: String(nextSequence++),
      body: '달래맘님과 물품 전달을 완료했어요.',
      system_event: 'COMPLETED',
      created_at: '2026-12-22T05:30:00Z',
    };
    messages.push(systemMessage);
    return route.fulfill({
      json: {
        data: {
          reservation: {
            id: reservationId,
            post_id: '101',
            reserved_member: { id: '8', nickname: '달래맘' },
            status: 'COMPLETED',
            created_at: '2026-12-22T05:20:00Z',
            ended_at: '2026-12-22T05:30:00Z',
          },
          post_status: 'COMPLETED',
          system_message: systemMessage,
        },
        meta: META,
      },
    });
  });

  // 1) E02S -> D04 확정 -> D05 이동
  await page.goto('/messages/401');
  await page.getByTestId('e02s-confirm-button').click();
  await expect(page).toHaveURL(/\/messages\/401\/confirm$/);
  await page.getByTestId('trade-confirm-submit-button').click();

  await expect(page).toHaveURL(/\/messages\/401\/reservation$/);
  expect(confirmBodies[0]).toEqual({
    conversation_id: '401',
    expected_latest_reservation_id: null,
  });

  // 2) D05 예약 취소 -> P03 -> 예약 취소하기 -> 대화방 복귀 & 거래 가능 + 시스템 카드
  await page.getByTestId('d05-cancel-button').click();
  await expect(page).toHaveURL(/\/messages\/401\/cancel-confirm$/);
  await page.getByTestId('p03-confirm-cancel-button').click();

  await expect(page).toHaveURL(/\/messages\/401$/);
  expect(cancelReservationIds).toEqual(['211']);
  await expect(page.getByTestId('trade-summary-status-badge')).toHaveText('거래 가능');
  await expect(
    page.locator('[data-testid="system-message"][data-system-event="CANCELLED"]'),
  ).toContainText('예약 취소');

  // 3) E02S 재확정 -> D04 (expected_latest_reservation_id: '211') -> 새 예약 '212'로 D05 이동
  await page.getByTestId('e02s-confirm-button').click();
  await expect(page).toHaveURL(/\/messages\/401\/confirm$/);
  await page.getByTestId('trade-confirm-submit-button').click();

  await expect(page).toHaveURL(/\/messages\/401\/reservation$/);
  expect(confirmBodies[1]).toEqual({
    conversation_id: '401',
    expected_latest_reservation_id: '211',
  });

  // 4) D05 거래 완료 -> P02 -> 거래 완료로 변경 -> D06 완료 화면
  await page.getByTestId('d05-complete-button').click();
  await expect(page).toHaveURL(/\/messages\/401\/complete-confirm$/);
  await page.getByTestId('p02-confirm-complete-button').click();

  await expect(page).toHaveURL(/\/messages\/401\/complete$/);
  expect(completeReservationIds).toEqual(['212']);
  await expect(page.getByTestId('trade-complete-page')).toBeVisible();
  await expect(page.getByTestId('d06-complete-summary')).toContainText(
    '달래맘님과 거래를 완료했어요.',
  );

  // 5) D06 대화 내역 보기 -> E02SC 배너 + 완료 뒤 새 쪽지 입력/전송 성공(대화 유지)
  await page.getByTestId('d06-view-conversation-button').click();
  await expect(page).toHaveURL(/\/messages\/401$/);
  await expect(page.getByTestId('e02sc-completed-banner')).toContainText('거래가 완료됐어요');

  const input = page.getByLabel('쪽지 내용');
  await expect(input).toBeEnabled();
  await input.fill('감사합니다! 조심히 들어가세요.');
  await page.getByTestId('message-send-button').click();

  await expect(page.getByTestId('message-user-bubble').last()).toContainText(
    '감사합니다! 조심히 들어가세요.',
  );
  expect(sentMessageBodies).toEqual(['감사합니다! 조심히 들어가세요.']);

  // 6) 게시글 보기 -> /trades/101 상세에서 거래 완료 배지 반영 확인
  await page.getByTestId('message-open-post-detail').click();
  await expect(page).toHaveURL(/\/trades\/101$/);
  await expect(page.getByTestId('trade-status-badge')).toHaveText('거래 완료');
});

test('blocks buyer actions in conversation and on confirm/cancel/complete direct routes with zero mutation calls', async ({
  page,
}) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await setupStaticAssetRoutes(page);

  let currentStatus: 'AVAILABLE' | 'RESERVED' = 'AVAILABLE';
  let confirmCalls = 0;
  let cancelCalls = 0;
  let completeCalls = 0;

  await page.route('**/api/v1/me', (route) =>
    route.fulfill({ json: { data: BUYER_PROFILE, meta: META } }),
  );
  await page.route('**/api/v1/trade-posts/101', (route) =>
    route.fulfill({
      json: {
        data: createTradeDetail({
          status: currentStatus,
          viewer: { is_author: false, can_edit: false, can_delete: false, can_message: true },
        }),
        meta: META,
      },
    }),
  );
  await page.route('**/api/v1/conversations/401', (route) =>
    route.fulfill({
      json: {
        data: createConversationDetail({
          post: {
            id: '101',
            title: '아이 원목 장난감 정리해요',
            trade_type: 'USED',
            price: 15000,
            status: currentStatus,
            deleted: false,
            representative_image: null,
          },
          other_member: { id: '7', nickname: '봄이네' },
          can_confirm: false,
          can_cancel: false,
          can_complete: false,
          reservation:
            currentStatus === 'RESERVED'
              ? {
                  id: '211',
                  post_id: '101',
                  scope: 'THIS_CONVERSATION',
                  reserved_member: { id: '8', nickname: '달래맘' },
                  status: 'RESERVED',
                }
              : null,
        }),
        meta: META,
      },
    }),
  );
  await page.route('**/api/v1/conversations/401/messages*', (route) => {
    const afterSeq = new URL(route.request().url()).searchParams.get('after_sequence');
    return route.fulfill({
      json: {
        data: {
          items: [],
          has_more: false,
          next_after_sequence: afterSeq ?? '0',
          next_before_sequence: null,
          last_sequence: '0',
        },
        meta: META,
      },
    });
  });

  await page.route('**/api/v1/trade-posts/*/reservations', (route) => {
    confirmCalls += 1;
    return route.fulfill({ status: 403, json: { error: { code: 'FORBIDDEN', message: '금지' } } });
  });
  await page.route('**/api/v1/trade-reservations/*/cancel', (route) => {
    cancelCalls += 1;
    return route.fulfill({ status: 403, json: { error: { code: 'FORBIDDEN', message: '금지' } } });
  });
  await page.route('**/api/v1/trade-reservations/*/complete', (route) => {
    completeCalls += 1;
    return route.fulfill({ status: 403, json: { error: { code: 'FORBIDDEN', message: '금지' } } });
  });

  // 1) /messages/401 대화방: 액션 버튼 없음 + buyer-action-notice + 작성자에게 쪽지로 요청하기 포커스
  await page.goto('/messages/401');
  await expect(page.getByTestId('buyer-action-notice')).toBeVisible();
  await expect(page.getByTestId('e02s-confirm-button')).toHaveCount(0);
  await expect(page.getByTestId('e02sr-cancel-button')).toHaveCount(0);
  await expect(page.getByTestId('e02sr-complete-button')).toHaveCount(0);

  await page.getByTestId('buyer-request-message-button').click();
  await expect(page.getByLabel('쪽지 내용')).toBeFocused();

  // 2) /messages/401/confirm 직접 진입 차단
  await page.goto('/messages/401/confirm');
  await expect(page.getByTestId('trade-confirm-buyer-blocked')).toBeVisible();
  await expect(page.getByTestId('trade-confirm-submit-button')).toHaveCount(0);

  // 3) 예약 중 상태에서 /messages/401/cancel-confirm, /complete-confirm 직접 진입 차단
  currentStatus = 'RESERVED';
  await page.goto('/messages/401/cancel-confirm');
  await expect(page.getByTestId('p03-buyer-blocked')).toBeVisible();
  await expect(page.getByTestId('p03-confirm-cancel-button')).toHaveCount(0);

  await page.goto('/messages/401/complete-confirm');
  await expect(page.getByTestId('p02-buyer-blocked')).toBeVisible();
  await expect(page.getByTestId('p02-confirm-complete-button')).toHaveCount(0);

  expect(confirmCalls).toBe(0);
  expect(cancelCalls).toBe(0);
  expect(completeCalls).toBe(0);
});

test('guards duplicate clicks while submitting and handles 409 conflict without reverting state', async ({
  page,
}) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await setupStaticAssetRoutes(page);

  let serverStatus: 'AVAILABLE' | 'RESERVED' | 'COMPLETED' = 'AVAILABLE';
  let serverReservation: Record<string, unknown> | null = null;
  let confirmMode: 'SLOW_SUCCESS' | 'CONFLICT_ALREADY_RESERVED' = 'SLOW_SUCCESS';
  let confirmCallCount = 0;
  let resolveSlowConfirm: () => void = () => {};

  await page.route('**/api/v1/me', (route) =>
    route.fulfill({ json: { data: AUTHOR_PROFILE, meta: META } }),
  );
  await page.route('**/api/v1/me/trades*', (route) =>
    route.fulfill({
      json: { data: { items: [], page: 1, size: 50, has_next: false }, meta: META },
    }),
  );
  await page.route('**/api/v1/trade-posts/101', (route) =>
    route.fulfill({
      json: {
        data: createTradeDetail({
          status: serverStatus,
          viewer: {
            is_author: true,
            can_edit: serverStatus === 'AVAILABLE',
            can_delete: serverStatus === 'AVAILABLE',
            can_message: false,
          },
        }),
        meta: META,
      },
    }),
  );
  await page.route('**/api/v1/conversations/401', (route) =>
    route.fulfill({
      json: {
        data: createConversationDetail({
          post: {
            id: '101',
            title: '아이 원목 장난감 정리해요',
            trade_type: 'USED',
            price: 15000,
            status: serverStatus,
            deleted: false,
            representative_image: null,
          },
          can_confirm: serverStatus === 'AVAILABLE',
          can_cancel:
            serverStatus === 'RESERVED' && serverReservation?.scope === 'THIS_CONVERSATION',
          can_complete:
            serverStatus === 'RESERVED' && serverReservation?.scope === 'THIS_CONVERSATION',
          reservation: serverReservation,
        }),
        meta: META,
      },
    }),
  );
  await page.route('**/api/v1/conversations/401/messages*', (route) => {
    const afterSeq = new URL(route.request().url()).searchParams.get('after_sequence');
    return route.fulfill({
      json: {
        data: {
          items: [],
          has_more: false,
          next_after_sequence: afterSeq ?? '0',
          next_before_sequence: null,
          last_sequence: '0',
        },
        meta: META,
      },
    });
  });

  await page.route('**/api/v1/trade-posts/101/reservations', async (route) => {
    confirmCallCount += 1;
    if (confirmMode === 'SLOW_SUCCESS') {
      await new Promise<void>((resolve) => {
        resolveSlowConfirm = resolve;
      });
      serverStatus = 'RESERVED';
      serverReservation = {
        id: '211',
        post_id: '101',
        scope: 'THIS_CONVERSATION',
        reserved_member: { id: '8', nickname: '달래맘' },
        status: 'RESERVED',
      };
      return route.fulfill({
        status: 201,
        json: {
          data: {
            reservation: { id: '211', post_id: '101', status: 'RESERVED' },
            post_status: 'RESERVED',
            system_message: {
              id: '901',
              conversation_id: '401',
              kind: 'SYSTEM',
              sender: null,
              sequence_no: '2',
              body: '거래 확정',
              system_event: 'RESERVED',
              created_at: '2026-12-22T05:10:00Z',
            },
          },
          meta: META,
        },
      });
    }

    // 409 ALREADY_RESERVED 경합: 서버 최신 상태는 다른 대화와 RESERVED
    serverStatus = 'RESERVED';
    serverReservation = {
      id: '215',
      post_id: '101',
      scope: 'OTHER',
      reserved_member: { id: '9', nickname: '햇살맘' },
      status: 'RESERVED',
    };
    return route.fulfill({
      status: 409,
      json: {
        error: {
          code: 'ALREADY_RESERVED',
          message: '이미 다른 대화 상대와 예약 중이에요.',
          fields: [],
          action: 'RELOAD',
        },
        meta: META,
      },
    });
  });

  await page.route('**/api/v1/trade-reservations/216/cancel', (route) => {
    // 409 RESERVATION_ALREADY_COMPLETED 경합: 서버 최신 상태는 COMPLETED
    serverStatus = 'COMPLETED';
    serverReservation = {
      id: '216',
      post_id: '101',
      scope: 'THIS_CONVERSATION',
      reserved_member: { id: '8', nickname: '달래맘' },
      status: 'COMPLETED',
      ended_at: '2026-12-22T05:25:00Z',
    };
    return route.fulfill({
      status: 409,
      json: {
        error: {
          code: 'RESERVATION_ALREADY_COMPLETED',
          message: '이미 완료된 거래예요.',
          fields: [],
          action: 'RELOAD',
        },
        meta: META,
      },
    });
  });

  // 1) D04 처리 중 중복 클릭 차단
  await page.goto('/messages/401/confirm');
  const confirmButton = page.getByTestId('trade-confirm-submit-button');
  await confirmButton.click();
  await expect(confirmButton).toBeDisabled();
  await expect.poll(() => confirmCallCount).toBe(1);
  await confirmButton.click({ force: true });
  expect(confirmCallCount).toBe(1);

  resolveSlowConfirm();
  await expect(page).toHaveURL(/\/messages\/401\/reservation$/);

  // 2) D04에서 409 ALREADY_RESERVED 발생 -> 최신 상태(RESERVED, OTHER) 재조회 후 중복 예약 차단 UI 전환
  serverStatus = 'AVAILABLE';
  serverReservation = null;
  confirmMode = 'CONFLICT_ALREADY_RESERVED';
  await page.goto('/messages/401/confirm');
  await page.getByTestId('trade-confirm-submit-button').click();

  await expect(page.getByTestId('trade-confirm-state-blocked')).toContainText(
    '이미 다른 구매자와 예약 중이에요',
  );

  // 3) P03 예약 취소에서 409 RESERVATION_ALREADY_COMPLETED -> COMPLETED 상태로 재조회되어 되돌리지 않음
  serverStatus = 'RESERVED';
  serverReservation = {
    id: '216',
    post_id: '101',
    scope: 'THIS_CONVERSATION',
    reserved_member: { id: '8', nickname: '달래맘' },
    status: 'RESERVED',
  };
  await page.goto('/messages/401/cancel-confirm');
  await page.getByTestId('p03-confirm-cancel-button').click();

  await expect(page.getByTestId('p03-state-blocked')).toContainText('이미 완료된 거래예요');
  await page.getByTestId('p03-return-chat').click();
  await expect(page).toHaveURL(/\/messages\/401$/);
  await expect(page.getByTestId('trade-summary-status-badge')).toHaveText('거래 완료');
  await expect(page.getByTestId('e02sc-completed-banner')).toBeVisible();
});

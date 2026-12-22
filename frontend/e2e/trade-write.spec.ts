import { expect, test, type Page } from '@playwright/test';

const META = { request_id: 'req-trade-write-138', server_time: '2026-12-22T02:00:00Z' };

const TINY_PNG_BUFFER = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+X2dIAAAAASUVORK5CYII=',
  'base64',
);

const CATEGORIES_RESPONSE = {
  data: {
    items: [
      {
        id: '1',
        code: 'TOY',
        name: '장난감·놀이',
        display_order: 1,
        children: [
          { id: '11', code: 'WOOD_TOY', name: '원목 장난감', display_order: 1 },
          { id: '12', code: 'BLOCK', name: '블록', display_order: 2 },
        ],
      },
    ],
  },
  meta: META,
};

const MEMBER_PROFILE = {
  id: '7',
  role: 'MEMBER',
  name: '봄이맘',
  nickname: '봄이네',
  email: 'bom@example.com',
  phone: '01012345678',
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
      {
        id: '502',
        purpose: 'TRADE_IMAGE',
        mime_type: 'image/png',
        byte_size: 92160,
        content_url: '/api/v1/files/502/content',
      },
    ],
    author: { id: '7', nickname: '봄이네' },
    viewer: { is_author: true, can_edit: true, can_delete: true, can_message: false },
    ...overrides,
  };
}

async function setupCommonRoutes(page: Page) {
  await page.route('**/api/v1/me', (route) =>
    route.fulfill({ json: { data: MEMBER_PROFILE, meta: META } }),
  );
  await page.route('**/api/v1/categories', (route) => route.fulfill({ json: CATEGORIES_RESPONSE }));
  await page.route('**/api/v1/regions*', (route) => {
    const url = new URL(route.request().url());
    const parentId = url.searchParams.get('parent_id');
    if (!parentId) {
      return route.fulfill({
        json: {
          data: { items: [{ id: '1', code: '1100000000', name: '서울특별시', level: 'SIDO' }] },
          meta: META,
        },
      });
    }
    if (parentId === '1') {
      return route.fulfill({
        json: {
          data: {
            items: [
              { id: '14', parent_id: '1', code: '1144000000', name: '마포구', level: 'SIGUNGU' },
            ],
          },
          meta: META,
        },
      });
    }
    if (parentId === '14') {
      return route.fulfill({
        json: {
          data: {
            items: [
              { id: '31', parent_id: '14', code: '1144010400', name: '서교동', level: 'DONG' },
            ],
          },
          meta: META,
        },
      });
    }
    return route.fulfill({ json: { data: { items: [] }, meta: META } });
  });
  await page.route('**/api/v1/files/*/content', (route) =>
    route.fulfill({ status: 200, contentType: 'image/png', body: TINY_PNG_BUFFER }),
  );
}

async function selectMapoSeogyoRegion(page: Page) {
  await page.getByTestId('trade-region-trigger').click();
  await page.getByTestId('trade-region-sido-1').click();
  await page.getByTestId('trade-region-sigungu-14').click();
  await page.getByTestId('trade-region-dong-31').click();
  await page.getByTestId('trade-region-confirm-button').click();
}

test('creates a 0-image giveaway post, validates length/0-won type, and guards duplicate submit', async ({
  page,
}) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await setupCommonRoutes(page);

  let createCallCount = 0;
  let capturedCreateBody: Record<string, unknown> | null = null;
  let resolveSlowCreate: () => void = () => {};

  await page.route('**/api/v1/trade-posts', async (route) => {
    if (route.request().method() === 'POST') {
      createCallCount += 1;
      capturedCreateBody = route.request().postDataJSON() as Record<string, unknown>;
      await new Promise<void>((resolve) => {
        resolveSlowCreate = resolve;
      });
      return route.fulfill({
        status: 201,
        json: {
          data: createTradeDetail({
            id: '301',
            title: capturedCreateBody.title,
            trade_type: capturedCreateBody.trade_type,
            price: capturedCreateBody.price,
            body: capturedCreateBody.body,
            images: [],
            representative_image: null,
          }),
          meta: META,
        },
      });
    }
    return route.fulfill({
      json: { data: { items: [], page: 1, size: 20, has_next: false }, meta: META },
    });
  });

  await page.route('**/api/v1/trade-posts/301', (route) =>
    route.fulfill({
      json: {
        data: createTradeDetail({
          id: '301',
          title: '나눔 원목 교구 드려요',
          trade_type: 'GIVEAWAY',
          price: 0,
          images: [],
          representative_image: null,
        }),
        meta: META,
      },
    }),
  );

  await page.goto('/trades/new');

  // 1) 길이 오류(101자 제목, 751자 설명) 검증
  await page.getByTestId('trade-title-input').locator('input').fill('가'.repeat(101));
  await page.getByTestId('trade-body-input').locator('textarea').fill('나'.repeat(751));
  await page.getByTestId('trade-write-submit-button').click();
  await expect(page.getByText('제목은 최대 100자까지 입력할 수 있어요.')).toBeVisible();
  await expect(page.getByText('설명은 최대 750자까지 입력할 수 있어요.')).toBeVisible();

  // 2) 0원 유형 안내 및 나눔 전환
  await page.getByTestId('trade-price-input').locator('input').fill('0');
  await expect(page.getByTestId('trade-zero-price-hint')).toBeVisible();
  await page.getByTestId('trade-convert-giveaway-button').click();
  await expect(page.getByTestId('trade-price-input').locator('input')).toBeDisabled();
  await expect(page.getByTestId('trade-price-input').locator('input')).toHaveValue('0');

  // 3) 유효 입력 (0장 사진) + 중복 클릭 차단
  await page.getByTestId('trade-title-input').locator('input').fill('나눔 원목 교구 드려요');
  await page.getByTestId('trade-parent-category-select').locator('select').selectOption('1');
  await page.getByTestId('trade-child-category-select').locator('select').selectOption('11');
  await page
    .getByTestId('trade-body-input')
    .locator('textarea')
    .fill('깨끗하게 사용했어요. 직거래 희망합니다.');
  await selectMapoSeogyoRegion(page);

  const submitButton = page.getByTestId('trade-write-submit-button');
  await submitButton.click();
  await expect(submitButton).toBeDisabled();
  await expect.poll(() => createCallCount).toBe(1);
  // 두 번째 클릭은 disabled/submitting으로 차단됨
  await submitButton.click({ force: true });
  expect(createCallCount).toBe(1);

  resolveSlowCreate();
  await expect(page).toHaveURL(/\/trades\/301$/);
  expect(capturedCreateBody).toMatchObject({
    trade_type: 'GIVEAWAY',
    price: 0,
    category_id: '11',
    region_id: '31',
    image_ids: [],
  });
});

test('enforces 10/11 image limit, size/mime validation, upload failure preservation, and image reorder', async ({
  page,
}) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await setupCommonRoutes(page);

  let nextFileId = 700;
  let failNextUpload = false;

  await page.route('**/api/v1/files', async (route) => {
    if (failNextUpload) {
      failNextUpload = false;
      return route.fulfill({
        status: 503,
        json: {
          error: {
            code: 'FILE_STORAGE_UNAVAILABLE',
            message: '파일 저장소 일시 오류',
            fields: [],
            action: 'RETRY_LATER',
          },
          meta: META,
        },
      });
    }
    const id = String(++nextFileId);
    return route.fulfill({
      status: 201,
      json: {
        data: {
          id,
          purpose: 'TRADE_IMAGE',
          mime_type: 'image/png',
          byte_size: TINY_PNG_BUFFER.length,
          content_url: `/api/v1/files/${id}/content`,
        },
        meta: META,
      },
    });
  });

  await page.goto('/trades/new');
  await page.getByTestId('trade-title-input').locator('input').fill('사진 10장 테스트 글');

  const fileInput = page.getByTestId('trade-image-file-input');

  // 1) 형식 오류(GIF) 차단
  await fileInput.setInputFiles({
    name: 'bad.gif',
    mimeType: 'image/gif',
    buffer: Buffer.from('GIF89a'),
  });
  await expect(page.getByTestId('trade-image-upload-error')).toContainText('JPEG 또는 PNG');

  // 2) 용량 초과(5MiB+) 차단
  await fileInput.setInputFiles({
    name: 'too-big.png',
    mimeType: 'image/png',
    buffer: Buffer.alloc(5 * 1024 * 1024 + 10, 1),
  });
  await expect(page.getByTestId('trade-image-upload-error')).toContainText('5MiB');

  // 3) 2장일 때는 일반 영역, 3장 이상(10장)에서는 스크롤 영역으로 전환
  await fileInput.setInputFiles(
    Array.from({ length: 2 }, (_, idx) => ({
      name: `photo-${idx + 1}.png`,
      mimeType: 'image/png',
      buffer: TINY_PNG_BUFFER,
    })),
  );
  await expect(page.getByTestId('trade-image-scroll-area')).toHaveAttribute(
    'data-scrollable',
    'false',
  );
  await expect(page.getByTestId('trade-image-scroll-hint')).toHaveCount(0);

  await fileInput.setInputFiles(
    Array.from({ length: 8 }, (_, idx) => ({
      name: `photo-${idx + 3}.png`,
      mimeType: 'image/png',
      buffer: TINY_PNG_BUFFER,
    })),
  );
  await expect(page.getByTestId('trade-image-list').locator('li')).toHaveCount(10);
  await expect(page.getByTestId('trade-image-scroll-area')).toHaveAttribute(
    'data-scrollable',
    'true',
  );
  await expect(page.getByTestId('trade-image-scroll-hint')).toBeVisible();
  const scrollMetrics = await page.getByTestId('trade-image-list').evaluate((el) => ({
    overflowY: getComputedStyle(el).overflowY,
    scrollHeight: el.scrollHeight,
    clientHeight: el.clientHeight,
  }));
  expect(scrollMetrics.overflowY).toBe('auto');
  expect(scrollMetrics.scrollHeight).toBeGreaterThan(scrollMetrics.clientHeight);
  await expect(page.getByTestId('trade-image-full-notice')).toBeVisible();

  // 4) 11장째 추가 시도 차단 (기존 10장 & 제목 유지)
  await fileInput.setInputFiles({
    name: 'photo-11.png',
    mimeType: 'image/png',
    buffer: TINY_PNG_BUFFER,
  });
  await expect(page.getByTestId('trade-image-upload-error')).toContainText('최대 10장');
  await expect(page.getByTestId('trade-image-list').locator('li')).toHaveCount(10);
  await expect(page.getByTestId('trade-title-input').locator('input')).toHaveValue(
    '사진 10장 테스트 글',
  );

  // 5) 순서 변경(대표 지정) + 삭제 후 업로드만 실패(503) 시 기존 입력/사진 보존
  const secondIdBefore = await page.getByTestId('trade-image-item-1').getAttribute('data-file-id');
  await page.getByTestId('trade-image-set-rep-1').click();
  await expect(page.getByTestId('trade-image-item-0')).toHaveAttribute(
    'data-file-id',
    secondIdBefore ?? '',
  );

  await page.getByTestId('trade-image-remove-9').click();
  await expect(page.getByTestId('trade-image-list').locator('li')).toHaveCount(9);

  failNextUpload = true;
  await fileInput.setInputFiles({
    name: 'fail-upload.png',
    mimeType: 'image/png',
    buffer: TINY_PNG_BUFFER,
  });
  await expect(page.getByTestId('trade-image-upload-error')).toContainText('사진 저장소');
  await expect(page.getByTestId('trade-image-list').locator('li')).toHaveCount(9);
  await expect(page.getByTestId('trade-title-input').locator('input')).toHaveValue(
    '사진 10장 테스트 글',
  );
});

test('handles save failure, response-lost without auto-retry, reservation conflict, and delete', async ({
  page,
}) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await setupCommonRoutes(page);

  let createAttempts = 0;

  await page.route('**/api/v1/trade-posts', async (route) => {
    if (route.request().method() === 'POST') {
      createAttempts += 1;
      if (createAttempts === 1) {
        // 1차 시도: 저장 장애 (500)
        return route.fulfill({
          status: 500,
          json: {
            error: {
              code: 'INTERNAL_ERROR',
              message: '일시적인 저장 오류가 발생했습니다.',
              fields: [],
              action: 'RETRY_LATER',
            },
            meta: META,
          },
        });
      }
      // 2차 시도: 응답 유실 (504 Gateway Timeout)
      return route.fulfill({
        status: 504,
        json: {
          error: {
            code: 'GATEWAY_TIMEOUT',
            message: '응답 시간이 초과되었습니다.',
            fields: [],
            action: 'NONE',
          },
          meta: META,
        },
      });
    }
    return route.fulfill({
      json: { data: { items: [], page: 1, size: 20, has_next: false }, meta: META },
    });
  });

  await page.route('**/api/v1/me/trade-posts*', (route) =>
    route.fulfill({
      json: {
        data: {
          items: [
            {
              id: '404',
              title: '응답 유실 확인 대상 글',
              trade_type: 'USED',
              price: 12000,
              status: 'AVAILABLE',
              region: { id: '31', code: '1144010400', name: '서교동', level: 'DONG' },
              category_id: '11',
              created_at: '2026-12-22T02:00:00Z',
            },
          ],
          page: 1,
          size: 10,
          has_next: false,
        },
        meta: META,
      },
    }),
  );

  // 1) 등록 저장 장애(500) → 입력 보존, 이후 응답 유실(504) → 자동 재등록 없이 내 글 확인
  await page.goto('/trades/new');
  await page.getByTestId('trade-title-input').locator('input').fill('응답 유실 확인 대상 글');
  await page.getByTestId('trade-parent-category-select').locator('select').selectOption('1');
  await page.getByTestId('trade-child-category-select').locator('select').selectOption('11');
  await page.getByTestId('trade-price-input').locator('input').fill('12000');
  await page.getByTestId('trade-body-input').locator('textarea').fill('입력 보존 테스트 본문');
  await selectMapoSeogyoRegion(page);

  await page.getByTestId('trade-write-submit-button').click();
  await expect(page.getByTestId('trade-write-submit-banner')).toContainText(
    '일시적인 저장 오류가 발생했습니다.',
  );
  await expect(page.getByTestId('trade-title-input').locator('input')).toHaveValue(
    '응답 유실 확인 대상 글',
  );

  await page.getByTestId('trade-write-submit-button').click();
  await expect(page.getByTestId('trade-write-submit-banner')).toHaveAttribute(
    'data-banner-kind',
    'RESPONSE_LOST',
  );
  expect(createAttempts).toBe(2);

  await page.getByTestId('trade-write-check-my-posts-button').click();
  await expect(page.getByTestId('trade-my-posts-sheet')).toBeVisible();
  await expect(page.getByTestId('trade-my-post-item-404')).toBeVisible();

  // 2) 수정 화면 예약 충돌(409) 시 입력·기존 사진 보존 + 최신 상태(예약 중) 안내
  let detailFetchCount = 0;
  await page.route('**/api/v1/trade-posts/101', async (route) => {
    const method = route.request().method();
    if (method === 'GET') {
      detailFetchCount += 1;
      if (detailFetchCount === 1) {
        return route.fulfill({ json: { data: createTradeDetail(), meta: META } });
      }
      return route.fulfill({
        json: {
          data: createTradeDetail({
            status: 'RESERVED',
            viewer: { is_author: true, can_edit: false, can_delete: false, can_message: false },
          }),
          meta: META,
        },
      });
    }
    if (method === 'PATCH') {
      return route.fulfill({
        status: 409,
        json: {
          error: {
            code: 'TRADE_NOT_EDITABLE',
            message: '예약 중인 게시글은 수정할 수 없습니다.',
            fields: [],
            action: 'RELOAD',
          },
          meta: META,
        },
      });
    }
    return route.fulfill({ status: 204, body: '' });
  });

  await page.goto('/trades/101/edit');
  await page.getByTestId('trade-title-input').locator('input').fill('예약 경합 수정 제목');
  await page.getByTestId('trade-write-submit-button').click();

  await expect(page.getByTestId('trade-write-submit-banner')).toHaveAttribute(
    'data-banner-kind',
    'CONFLICT',
  );
  await expect(page.getByTestId('trade-write-submit-banner')).toContainText('현재 상태: 예약 중');
  await expect(page.getByTestId('trade-title-input').locator('input')).toHaveValue(
    '예약 경합 수정 제목',
  );
  await expect(page.getByTestId('trade-image-list').locator('li')).toHaveCount(2);

  // 3) 거래 가능 본인 글 삭제 확인(D01) 후 목록 이동
  let deletedCalled = false;
  await page.route('**/api/v1/trade-posts/102', async (route) => {
    if (route.request().method() === 'DELETE') {
      deletedCalled = true;
      return route.fulfill({ status: 204, body: '' });
    }
    return route.fulfill({
      json: { data: createTradeDetail({ id: '102', title: '삭제 테스트 게시글' }), meta: META },
    });
  });

  await page.goto('/trades/102');
  await page.getByTestId('trade-author-delete-button').click();
  const deleteDialog = page.getByRole('dialog', { name: '게시글을 삭제할까요?' });
  await expect(deleteDialog).toBeVisible();
  await deleteDialog.getByRole('button', { name: '삭제하기' }).click();
  await expect(page).toHaveURL(/\/trades$/);
  expect(deletedCalled).toBe(true);
});

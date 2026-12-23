import { expect, test } from '@playwright/test';

const META = {
  request_id: 'req-e2e-reports',
  server_time: '2026-12-23T01:00:00.000000Z',
};

const MEMBER_PROFILE = {
  id: '101',
  role: 'MEMBER',
  name: '김꼬물',
  email: 'member@example.com',
  phone: '01012345678',
  nickname: '꼬물맘',
  profile_image_url: null,
  region: '서울특별시 강남구 역삼동',
};

const SELLER_PROFILE = {
  id: '201',
  role: 'SELLER',
  name: '박판매',
  email: 'seller@example.com',
  phone: '0212345678',
  nickname: '꼬물상점',
  profile_image_url: null,
  region: null,
};

const REGION_DONG = {
  id: '1168010100',
  code: '1168010100',
  name: '역삼동',
  level: 'DONG',
  path: [
    { id: '11', name: '서울특별시', level: 'SIDO' },
    { id: '11680', name: '강남구', level: 'SIGUNGU' },
    { id: '1168010100', name: '역삼동', level: 'DONG' },
  ],
};

const TRADE_DETAIL_101 = {
  id: '101',
  title: '스토케 트립트랩 하이체어',
  trade_type: 'USED',
  price: 180000,
  status: 'AVAILABLE',
  region: REGION_DONG,
  category_id: '10',
  representative_image: null,
  created_at: '2026-12-20T01:00:00.000000Z',
  body: '깨끗하게 사용한 하이체어입니다.',
  meeting_place: '역삼역 3번 출구',
  images: [],
  author: { id: '102', nickname: '판매이웃' },
  viewer: {
    is_author: false,
    can_edit: false,
    can_delete: false,
    can_message: true,
  },
};

const CONVERSATION_201 = {
  id: '201',
  perspective: 'INQUIRER',
  post: {
    id: '101',
    title: '스토케 트립트랩 하이체어',
    trade_type: 'USED',
    price: 180000,
    status: 'AVAILABLE',
    deleted: false,
    representative_image: null,
  },
  other_member: {
    id: '102',
    nickname: '판매이웃',
  },
  reservation: null,
  seen_sequence: '1',
  can_send: true,
  can_confirm: false,
  can_cancel: false,
  can_complete: false,
};

test.describe('reports create, complete, and my reports (390x844)', () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test('submits a trade report without file upload, shows completion, and inspects /my/reports detail', async ({
    page,
  }) => {
    const submittedPayloads: Array<Record<string, unknown>> = [];
    const createdReport = {
      id: '1301',
      target: {
        type: 'TRADE_POST',
        id: '101',
        title: '스토케 트립트랩 하이체어',
      },
      conversation_id: null,
      reason_code: 'ADVANCE_PAYMENT',
      body: '거래 전 계좌 이체 선입금을 계속 요구했습니다.',
      created_at: '2026-12-23T01:10:00.000000Z',
    };

    await page.route('**/api/v1/me', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: MEMBER_PROFILE, meta: META }),
      });
    });

    await page.route('**/api/v1/trade-posts/101', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: TRADE_DETAIL_101, meta: META }),
      });
    });

    await page.route('**/api/v1/reports', async (route) => {
      if (route.request().method() !== 'POST') {
        await route.continue();
        return;
      }
      const payload = route.request().postDataJSON() as Record<string, unknown>;
      submittedPayloads.push(payload);
      await route.fulfill({
        status: 201,
        contentType: 'application/json',
        body: JSON.stringify({
          data: {
            id: createdReport.id,
            created_at: createdReport.created_at,
          },
          meta: META,
        }),
      });
    });

    await page.route('**/api/v1/me/reports?*', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: {
            items: [createdReport],
            page: 1,
            size: 20,
            has_next: false,
          },
          meta: META,
        }),
      });
    });

    await page.route('**/api/v1/me/reports/1301', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: createdReport, meta: META }),
      });
    });

    await page.goto('/trades/101/report');

    const targetSummary = page.getByTestId('report-target-summary');
    await expect(targetSummary).toContainText('신고 대상');
    await expect(targetSummary).toContainText('스토케 트립트랩 하이체어');
    await expect(targetSummary).toContainText('판매이웃');

    await expect(page.locator('input[type="file"]')).toHaveCount(0);
    await expect(page.getByRole('button', { name: '첨부 자료' })).toHaveCount(0);

    await page
      .getByTestId('report-reason-select')
      .locator('select')
      .selectOption('ADVANCE_PAYMENT');
    await page
      .getByTestId('report-body-textarea')
      .locator('textarea')
      .fill('거래 전 계좌 이체 선입금을 계속 요구했습니다.');
    await page.getByTestId('report-submit-button').click();

    await expect(page).toHaveURL(/\/reports\/complete\?reportId=1301/);
    expect(submittedPayloads).toHaveLength(1);
    expect(submittedPayloads[0]).toEqual({
      trade_post_id: '101',
      reason_code: 'ADVANCE_PAYMENT',
      body: '거래 전 계좌 이체 선입금을 계속 요구했습니다.',
    });
    expect(submittedPayloads[0]).not.toHaveProperty('conversation_id');

    const completeView = page.getByTestId('report-complete-view');
    await expect(completeView).toContainText('신고가 접수됐어요');
    await expect(page.getByTestId('report-complete-id')).toHaveText('#1301');
    await expect(page.getByTestId('report-complete-status-badge')).toHaveText('접수 완료');
    await expect(completeView).toContainText(
      '신고 접수만으로 거래가 자동 취소되거나 상대가 자동 제재되지 않아요.',
    );
    await expect(completeView).not.toContainText('관리자 메모');

    await page.getByTestId('report-complete-mypage-button').click();
    await expect(page).toHaveURL('/my');

    await page.getByTestId('mypage-menu-member-reports').click();
    await expect(page).toHaveURL('/my/reports');
    await expect(page.getByTestId('my-report-item')).toHaveCount(1);
    await expect(page.getByTestId('my-report-item').first()).toContainText(
      '스토케 트립트랩 하이체어',
    );

    await page.getByTestId('my-report-item').first().click();
    await expect(page).toHaveURL('/my/reports/1301');

    const detailView = page.getByTestId('my-report-detail-view');
    await expect(page.getByTestId('my-report-detail-status-badge')).toHaveText('접수 완료');
    await expect(page.getByTestId('my-report-detail-reason')).toHaveText('선입금 유도');
    await expect(page.getByTestId('my-report-detail-post-link')).toHaveText(
      '스토케 트립트랩 하이체어',
    );
    await expect(page.getByTestId('my-report-detail-body')).toHaveText(
      '거래 전 계좌 이체 선입금을 계속 요구했습니다.',
    );
    await expect(page.getByTestId('my-report-detail-created-at')).not.toHaveText('-');
    await expect(detailView).toContainText(
      '신고 접수만으로 거래가 자동 취소되거나 상대가 자동 제재되지 않아요.',
    );
    await expect(detailView).not.toContainText('관리자 메모');
  });

  test('navigates from message conversation to conversation report and submits both conversation_id and trade_post_id', async ({
    page,
  }) => {
    const submittedPayloads: Array<Record<string, unknown>> = [];

    await page.route('**/api/v1/me', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: MEMBER_PROFILE, meta: META }),
      });
    });

    await page.route('**/api/v1/conversations/201', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: CONVERSATION_201, meta: META }),
      });
    });

    await page.route('**/api/v1/conversations/201/messages*', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: {
            items: [
              {
                id: '3001',
                conversation_id: '201',
                sequence_no: '1',
                sender: { id: '102', nickname: '판매이웃' },
                kind: 'USER',
                body: '선입금 먼저 부탁드려요.',
                system_event: null,
                created_at: '2026-12-22T01:00:00.000000Z',
              },
            ],
            has_more: false,
            next_after_sequence: '1',
            next_before_sequence: null,
            last_sequence: '1',
          },
          meta: META,
        }),
      });
    });

    await page.route('**/api/v1/conversations/201/seen', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: {
            conversation_id: '201',
            seen_sequence: '1',
            new_message_count: 0,
          },
          meta: META,
        }),
      });
    });

    await page.route('**/api/v1/conversations/201/stream', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'text/event-stream',
        body: ': connected\n\n',
      });
    });

    await page.route('**/api/v1/trade-posts/101', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: TRADE_DETAIL_101, meta: META }),
      });
    });

    await page.route('**/api/v1/reports', async (route) => {
      const payload = route.request().postDataJSON() as Record<string, unknown>;
      submittedPayloads.push(payload);
      await route.fulfill({
        status: 201,
        contentType: 'application/json',
        body: JSON.stringify({
          data: {
            id: '1302',
            created_at: '2026-12-23T01:20:00.000000Z',
          },
          meta: META,
        }),
      });
    });

    await page.goto('/messages/201');
    await page.getByTestId('message-report-button').click();
    await expect(page).toHaveURL('/messages/201/report');

    const targetSummary = page.getByTestId('report-target-summary');
    await expect(targetSummary).toContainText('쪽지 대화 신고');
    await expect(targetSummary).toContainText('스토케 트립트랩 하이체어');
    await expect(targetSummary).toContainText('대화 상대');
    await expect(targetSummary).toContainText('판매이웃');

    await page.getByTestId('report-reason-select').locator('select').selectOption('PERSONAL_DATA');
    await page
      .getByTestId('report-body-textarea')
      .locator('textarea')
      .fill('대화 중 불필요한 주민등록번호를 요구했습니다.');
    await page.getByTestId('report-submit-button').click();

    await expect(page).toHaveURL(/\/reports\/complete\?reportId=1302/);
    expect(submittedPayloads).toHaveLength(1);
    expect(submittedPayloads[0]).toEqual({
      conversation_id: '201',
      trade_post_id: '101',
      reason_code: 'PERSONAL_DATA',
      body: '대화 중 불필요한 주민등록번호를 요구했습니다.',
    });

    await expect(page.getByTestId('report-complete-return-button')).toHaveText('쪽지로 돌아가기');
  });

  test('preserves selected reason and body across 503 failure and 409 DUPLICATE_REPORT', async ({
    page,
  }) => {
    let attempt = 0;

    await page.route('**/api/v1/me', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: MEMBER_PROFILE, meta: META }),
      });
    });

    await page.route('**/api/v1/trade-posts/101', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: TRADE_DETAIL_101, meta: META }),
      });
    });

    await page.route('**/api/v1/reports', async (route) => {
      attempt += 1;
      if (attempt === 1) {
        await route.fulfill({
          status: 503,
          contentType: 'application/json',
          body: JSON.stringify({
            error: {
              code: 'SERVICE_UNAVAILABLE',
              message: '일시적으로 신고를 처리할 수 없어요. 잠시 후 다시 시도해 주세요.',
            },
            meta: META,
          }),
        });
        return;
      }

      await route.fulfill({
        status: 409,
        contentType: 'application/json',
        body: JSON.stringify({
          error: {
            code: 'DUPLICATE_REPORT',
            message: '이미 동일한 대상에 대해 접수된 신고가 있습니다.',
          },
          meta: META,
        }),
      });
    });

    await page.goto('/trades/101/report');

    const reasonSelect = page.getByTestId('report-reason-select').locator('select');
    const bodyTextarea = page.getByTestId('report-body-textarea').locator('textarea');
    const preservedBody = '약속 장소에 30분 이상 나오지 않고 연락이 두절됐어요.';

    await reasonSelect.selectOption('NO_SHOW');
    await bodyTextarea.fill(preservedBody);

    await page.getByTestId('report-submit-button').click();
    await expect(page.getByTestId('report-submit-error')).toContainText(
      '일시적으로 신고를 처리할 수 없어요.',
    );
    await expect(reasonSelect).toHaveValue('NO_SHOW');
    await expect(bodyTextarea).toHaveValue(preservedBody);

    await page.getByTestId('report-submit-button').click();
    await expect(page.getByTestId('report-submit-error')).toContainText(
      '이미 동일한 대상에 대해 접수된 신고가 있어요.',
    );
    await expect(page.getByTestId('report-duplicate-my-reports-button')).toHaveText(
      '내 신고 확인하기',
    );
    await expect(reasonSelect).toHaveValue('NO_SHOW');
    await expect(bodyTextarea).toHaveValue(preservedBody);
  });

  test('blocks own post reporting, SELLER access to /my/reports, and foreign report detail', async ({
    page,
  }) => {
    let activeProfile: typeof MEMBER_PROFILE | typeof SELLER_PROFILE = MEMBER_PROFILE;

    await page.route('**/api/v1/me', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: activeProfile, meta: META }),
      });
    });

    await page.route('**/api/v1/trade-posts/101', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: {
            ...TRADE_DETAIL_101,
            author: { id: '101', nickname: '꼬물맘' },
            viewer: {
              is_author: true,
              can_edit: true,
              can_delete: true,
              can_message: false,
            },
          },
          meta: META,
        }),
      });
    });

    await page.route('**/api/v1/me/reports?*', async (route) => {
      await route.fulfill({
        status: 403,
        contentType: 'application/json',
        body: JSON.stringify({
          error: {
            code: 'FORBIDDEN',
            message: '일반 회원만 조회할 수 있습니다.',
          },
          meta: META,
        }),
      });
    });

    await page.route('**/api/v1/me/reports/9999', async (route) => {
      await route.fulfill({
        status: 404,
        contentType: 'application/json',
        body: JSON.stringify({
          error: {
            code: 'RESOURCE_NOT_FOUND',
            message: '신고 내역을 찾을 수 없습니다.',
          },
          meta: META,
        }),
      });
    });

    await page.goto('/trades/101/report');
    await expect(page.getByTestId('report-context-error')).toContainText(
      '본인 게시글은 직접 신고할 수 없어요',
    );

    activeProfile = SELLER_PROFILE;
    await page.goto('/my/reports');
    await expect(page.getByTestId('my-reports-error')).toContainText('일반 회원 전용 메뉴예요');

    activeProfile = MEMBER_PROFILE;
    await page.goto('/my/reports/9999');
    const detailError = page.getByTestId('my-report-detail-error');
    await expect(detailError).toContainText('신고 내역을 찾을 수 없어요');
    await expect(detailError).toContainText('본인이 접수한 신고만 확인할 수 있어요.');
  });
});

import { expect, test, type Page } from '@playwright/test';

const META = { request_id: 'req-submit-153', server_time: '2026-12-22T01:00:00Z' };

const SELLER_PROFILE = {
  id: '2',
  role: 'SELLER',
  nickname: '봄봄키즈',
  region: '역삼동',
  display_name: '봄봄키즈',
  customer_phone: '02-1234-5678',
  introduction: '안전한 육아용품 전문 스토어',
  store_url: null,
  legal_name: '김판매',
  birth_date: null,
  postal_code: '06000',
  road_address: '서울 강남구 테헤란로 1',
  detail_address: null,
};

const CATEGORIES_RESPONSE = {
  data: {
    items: [
      {
        id: '1',
        code: 'PLAY',
        name: '장난감·놀이',
        display_order: 1,
        children: [{ id: '11', code: 'TOY', name: '완구', display_order: 1 }],
      },
    ],
  },
  meta: META,
};

const POLICY_RESPONSE = {
  data: {
    category: { id: '11', code: 'TOY', name: '완구', parent_id: '1' },
    product_fields: [
      {
        field_key: 'model_name',
        label: '모델명',
        value_type: 'TEXT',
        required: true,
        source_field: 'model_name',
        validation: { max_length: 200 },
        display_order: 1,
      },
      {
        field_key: 'manufacturer',
        label: '제조사',
        value_type: 'TEXT',
        required: false,
        source_field: 'manufacturer',
        validation: { max_length: 200 },
        display_order: 2,
      },
    ],
    notice_group_code: 'CHILD_PRODUCT',
    notice_fields: [
      {
        field_key: 'name',
        label: '품명',
        value_type: 'TEXT',
        required: true,
        source_field: 'name',
        validation: { max_length: 100 },
        display_order: 1,
      },
      {
        field_key: 'quality_assurance',
        label: '품질보증기준',
        value_type: 'TEXT',
        required: true,
        source_field: 'quality_assurance',
        validation: { max_length: 2000 },
        display_order: 2,
      },
      {
        field_key: 'country_of_origin',
        label: '제조국',
        value_type: 'TEXT',
        required: true,
        source_field: null,
        validation: { max_length: 100 },
        display_order: 3,
      },
    ],
    certification_types: [
      {
        certification_type: 'SAFETY_CONFIRMATION',
        number_required: true,
        lookup_supported: true,
        allow_cert_empty: false,
        allow_unsupported: false,
        match_required: true,
        guidance: '어린이제품 안전확인 신고번호를 입력해 주세요.',
      },
    ],
    policy_ready: true,
  },
  meta: META,
};

const PASS_CHECK_RESPONSE = {
  data: {
    inputs: {
      category_id: '11',
      name: '아기 블록 기본 세트',
      model_name: 'BB-01',
      derivative_model: null,
      manufacturer: '꼬물완구',
      certification_type: 'SAFETY_CONFIRMATION',
      certification_number: 'CB067R3162-6001',
    },
    checks: [
      {
        check_kind: 'CERTIFICATION',
        result_status: 'SUCCESS',
        match_status: 'MATCH',
        checked_at: '2026-12-22T01:00:00Z',
        restriction_found: false,
        source: {
          provider: 'SAFETY_KOREA',
          api_id: 'SAFETY-01',
          display_name: 'SafetyKorea KC 인증 상세',
        },
        official_records: [
          {
            record_id: '1001',
            certification_number: 'CB067R3162-6001',
            certification_status: 'VALID',
            certification_status_raw: '적합',
            product_name: '아기 블록 기본 세트',
            model_name: 'BB-01',
          },
        ],
        differences: [],
      },
      {
        check_kind: 'RECALL',
        result_status: 'EMPTY',
        match_status: 'NOT_APPLICABLE',
        checked_at: '2026-12-22T01:00:01Z',
        restriction_found: false,
        domestic: {
          result_status: 'EMPTY',
          match_status: 'NOT_APPLICABLE',
          restriction_found: false,
          checked_at: '2026-12-22T01:00:00Z',
          source: {
            provider: 'SAFETY_KOREA',
            api_id: 'SAFETY-02',
            display_name: 'SafetyKorea 국내 리콜',
          },
          official_records: [],
          differences: [],
        },
        foreign: {
          result_status: 'EMPTY',
          match_status: 'NOT_APPLICABLE',
          restriction_found: false,
          checked_at: '2026-12-22T01:00:01Z',
          source: {
            provider: 'SAFETY_KOREA',
            api_id: 'SAFETY-03',
            display_name: 'SafetyKorea 국외 리콜',
          },
          official_records: [],
          differences: [],
        },
      },
    ],
    registration_allowed: true,
    blocking_codes: [],
    guidance: ['사전 검사 통과'],
  },
  meta: META,
};

function buildSavedSaleResponse(overrides: Record<string, unknown> = {}) {
  return {
    id: '501',
    product_id: '701',
    title: '아기 블록 기본 세트',
    category_id: '11',
    seller: {
      id: '2',
      display_name: '봄봄키즈',
      introduction: '안전한 육아용품 전문 스토어',
      customer_phone: '02-1234-5678',
      store_url: null,
    },
    representative_image: {
      id: '101',
      purpose: 'PRODUCT_GALLERY',
      mime_type: 'image/png',
      byte_size: 1024,
      content_url: '/api/v1/files/101/content',
      created_at: '2026-12-22T01:00:00Z',
    },
    unit_price: 24000,
    delivery_fee: 3000,
    starts_at: '2026-12-30T01:00:00Z',
    ends_at: '2026-12-30T09:00:00Z',
    display_status: 'SCHEDULED',
    remaining_quantity: 30,
    product: {
      id: '701',
      category_id: '11',
      name: '아기 블록 기본 세트',
      model_name: 'BB-01',
      seller_sku: null,
      brand: null,
      manufacturer: '꼬물완구',
      manufactured_date: null,
      manufacture_date_precision: null,
      attribute_values: {},
      notice_values: { country_of_origin: '대한민국' },
      quality_assurance: '관련 법령 및 소비자분쟁해결기준에 따름',
      description_doc: {
        type: 'doc',
        content: [
          { type: 'paragraph', content: [{ type: 'text', text: '안전한 아기 블록입니다.' }] },
        ],
      },
      certification_type: 'SAFETY_CONFIRMATION',
      certification_number: 'CB067R3162-6001',
      gallery_image_ids: ['101'],
      gallery: [
        {
          id: '101',
          purpose: 'PRODUCT_GALLERY',
          mime_type: 'image/png',
          byte_size: 1024,
          content_url: '/api/v1/files/101/content',
          created_at: '2026-12-22T01:00:00Z',
        },
      ],
    },
    per_member_limit: 2,
    dispatch_notice: '2026년 12월 31일 출고 예정',
    product_version: 1,
    sale_version: 1,
    supply_quantity: 30,
    held_quantity: 0,
    sold_quantity: 0,
    can_edit: true,
    created_at: '2026-12-22T01:00:00Z',
    updated_at: '2026-12-22T01:00:00Z',
    ...overrides,
  };
}

const PNG_1X1_BASE64 =
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO5+X1sAAAAASUVORK5CYII=';

async function setupBaseMocks(page: Page) {
  await page.route('**/api/v1/members/me', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        data: { id: '2', role: 'SELLER', nickname: '봄봄키즈', region: '역삼동' },
        meta: META,
      }),
    });
  });

  await page.route('**/api/v1/seller/profile', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ data: SELLER_PROFILE, meta: META }),
    });
  });

  await page.route('**/api/v1/categories', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify(CATEGORIES_RESPONSE),
    });
  });

  await page.route('**/api/v1/categories/11/registration-policy', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify(POLICY_RESPONSE),
    });
  });

  await page.route('**/api/v1/files', async (route) => {
    await route.fulfill({
      status: 201,
      contentType: 'application/json',
      body: JSON.stringify({
        data: {
          id: '101',
          purpose: 'PRODUCT_GALLERY',
          mime_type: 'image/png',
          byte_size: 1024,
          content_url: '/api/v1/files/101/content',
          created_at: '2026-12-22T01:00:00Z',
        },
        meta: META,
      }),
    });
  });

  await page.route('**/api/v1/files/101/content', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'image/png',
      body: Buffer.from(PNG_1X1_BASE64, 'base64'),
    });
  });

  await page.route('**/api/v1/seller/product-checks', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify(PASS_CHECK_RESPONSE),
    });
  });
}

async function advanceThroughSteps1To7(page: Page) {
  await page.goto('/seller/products/new');

  // Step 1: Category
  await page.locator('[data-category-id="11"]').click();
  await expect(page.getByTestId('step-next-button')).toBeEnabled();
  await page.getByTestId('step-next-button').click();

  // Step 2: Basic sale info
  await page.locator('#wm-sale-name').fill('아기 블록 기본 세트');
  await page.locator('#wm-sale-unit-price').fill('24000');
  await page.locator('#wm-sale-starts-at').fill('2026-12-30T10:00');
  await page.locator('#wm-sale-ends-at').fill('2026-12-30T18:00');
  await page.locator('#wm-sale-supply-quantity').fill('30');
  await page.locator('#wm-sale-per-member-limit').fill('2');
  await page.getByTestId('step-next-button').click();

  // Step 3: Images
  await page.getByTestId('gallery-file-input').setInputFiles({
    name: 'block.png',
    mimeType: 'image/png',
    buffer: Buffer.from(PNG_1X1_BASE64, 'base64'),
  });
  await expect(page.getByTestId('gallery-item-0')).toBeVisible();
  await page.getByTestId('step-next-button').click();

  // Step 4: Description
  await page.getByTestId('description-editor-content').click();
  await page.keyboard.type('안전한 아기 블록입니다.');
  await page.getByTestId('step-next-button').click();

  // Step 5: Details
  await page.locator('#wm-policy-product-model_name').fill('BB-01');
  await page.locator('#wm-policy-product-manufacturer').fill('꼬물완구');
  await page.getByTestId('step-next-button').click();

  // Step 6: Certification
  await page.locator('#wm-cert-type').selectOption('SAFETY_CONFIRMATION');
  await page.locator('#wm-cert-number').fill('CB067R3162-6001');
  await page.getByTestId('step-next-button').click();
  await expect(page.getByTestId('step-next-button')).toContainText('다음 · 상품정보제공고시');
  await page.getByTestId('step-next-button').click();

  // Step 7: Notice
  await page
    .locator('#wm-policy-notice-quality_assurance')
    .fill('관련 법령 및 소비자분쟁해결기준에 따름');
  await page.locator('#wm-policy-notice-country_of_origin').fill('대한민국');
  await page.getByTestId('step-next-button').click();
}

test('completes 8-step registration with single-charge delivery fee, preview, and completion navigation', async ({
  page,
}) => {
  await setupBaseMocks(page);

  const registerPayloads: Array<Record<string, unknown>> = [];
  await page.route('**/api/v1/seller/sales', async (route) => {
    if (route.request().method() === 'POST') {
      registerPayloads.push(route.request().postDataJSON() as Record<string, unknown>);
      await new Promise((resolve) => setTimeout(resolve, 150));
      await route.fulfill({
        status: 201,
        contentType: 'application/json',
        body: JSON.stringify({ data: buildSavedSaleResponse(), meta: META }),
      });
      return;
    }
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        data: {
          items: [],
          page: 1,
          size: 20,
          has_next: false,
          counts: { all: 0, scheduled: 0, on_sale: 0, sold_out: 0, ended: 0, restricted: 0 },
        },
        meta: META,
      }),
    });
  });

  await advanceThroughSteps1To7(page);

  // Step 8 (F05-2): Contact & Delivery
  await expect(page.getByTestId('seller-customer-phone')).toHaveText('02-1234-5678');
  await page.getByTestId('delivery-type-free').click();
  await expect(page.getByTestId('delivery-free-notice')).toBeVisible();
  await expect(page.getByTestId('buyer-price-guide-total')).toContainText('24,000원');

  await page.getByTestId('delivery-type-paid').click();
  await page.locator('#wm-sale-delivery-fee').fill('3000');
  await page.locator('#wm-sale-dispatch-notice').fill('2026년 12월 31일 출고 예정');
  await expect(page.getByTestId('buyer-price-guide')).toContainText('주문당 1회');
  await expect(page.getByTestId('buyer-price-guide-total')).toContainText('27,000원');

  // Move to F05 Review (still no POST)
  await page.getByTestId('step-next-button').click();
  await expect(page.getByTestId('registration-review-step')).toBeVisible();
  await expect(page.getByTestId('review-delivery-fee')).toContainText('3,000원 (주문당 1회)');
  expect(registerPayloads).toHaveLength(0);

  // Open F05PREVIEW (still no POST)
  await page.getByTestId('open-final-preview-button').click();
  await expect(page.getByTestId('product-mobile-preview')).toBeVisible();
  await expect(page.getByTestId('preview-logistics-summary')).toContainText('3,000원 (주문당 1회)');
  expect(registerPayloads).toHaveLength(0);

  // Return to F05 Review & submit (guard against duplicate clicks)
  await page.getByTestId('step-next-button').click();
  await expect(page.getByTestId('registration-review-step')).toBeVisible();
  await page.getByTestId('step-next-button').click();

  // P05 Completion view
  await expect(page.getByTestId('registration-complete-view')).toBeVisible();
  await expect(page.getByTestId('complete-sale-id')).toContainText('#501');
  expect(registerPayloads).toHaveLength(1);
  expect((registerPayloads[0].sale as Record<string, unknown>).delivery_fee).toBe(3000);
  expect((registerPayloads[0].sale as Record<string, unknown>).dispatch_notice).toBe(
    '2026년 12월 31일 출고 예정',
  );

  // Navigate to seller list
  await page.getByTestId('step-next-button').click();
  await expect(page).toHaveURL(/\/seller$/);
});

test('preserves input on final submit failure and lets seller check my sales on lost response', async ({
  page,
}) => {
  await setupBaseMocks(page);

  let postAttempts = 0;
  await page.route('**/api/v1/seller/sales**', async (route) => {
    if (route.request().method() === 'POST') {
      postAttempts += 1;
      if (postAttempts === 1) {
        await route.fulfill({
          status: 422,
          contentType: 'application/json',
          body: JSON.stringify({
            error: {
              code: 'PRODUCT_CHECK_REJECTED',
              message: '외부 검사 진행 중 판매 시작 시각이 경과하여 등록할 수 없습니다.',
              fields: [
                {
                  field: 'sale.starts_at',
                  reason: 'STARTS_AT_ELAPSED',
                  message: '판매 시작 시각은 현재 시각 이후여야 합니다.',
                },
              ],
              action: 'EDIT_INPUT',
              context: { blocking_codes: ['SALE_STARTS_AT_ELAPSED'] },
            },
            meta: META,
          }),
        });
        return;
      }
      await route.abort('failed');
      return;
    }

    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        data: {
          items: [
            {
              id: '502',
              title: '아기 블록 기본 세트',
              category_id: '11',
              seller: { id: '2', display_name: '봄봄키즈' },
              representative_image: null,
              unit_price: 24000,
              delivery_fee: 3000,
              starts_at: '2026-12-30T01:00:00Z',
              ends_at: '2026-12-30T09:00:00Z',
              display_status: 'SCHEDULED',
              remaining_quantity: 30,
              order_counts: {
                all: 0,
                payment_pending: 0,
                paid: 0,
                failed: 0,
                expired: 0,
                cancelled: 0,
              },
              question_counts: { all: 0, waiting: 0, answered: 0 },
            },
          ],
          page: 1,
          size: 20,
          has_next: false,
          counts: { all: 1, scheduled: 1, on_sale: 0, sold_out: 0, ended: 0, restricted: 0 },
        },
        meta: META,
      }),
    });
  });

  await advanceThroughSteps1To7(page);

  await page.locator('#wm-sale-delivery-fee').fill('3000');
  await page.locator('#wm-sale-dispatch-notice').fill('2026년 12월 31일 출고 예정');
  await page.getByTestId('step-next-button').click();

  // Attempt 1: 422 starts_at elapsed
  await page.getByTestId('step-next-button').click();
  await expect(page.getByTestId('submit-error-card')).toContainText('판매 시작 시각이 경과했어요');
  await expect(page.getByTestId('submit-error-go-step')).toContainText('2단계 기본 판매정보');
  await expect(page.getByTestId('review-dispatch-notice')).toContainText(
    '2026년 12월 31일 출고 예정',
  );

  // Attempt 2: Network failure -> response uncertain -> check my sales
  await page.getByTestId('step-next-button').click();
  await expect(page.getByTestId('submit-error-card')).toContainText('응답을 확인하지 못했어요');
  await page.getByTestId('check-my-sales-button').click();
  await expect(page.getByTestId('response-check-result')).toContainText('#502');
});

test('loads existing sale for edit, handles 409 version conflict and reload, and blocks started sales', async ({
  page,
}) => {
  await setupBaseMocks(page);

  let detailFetchCount = 0;
  let putAttemptCount = 0;
  const putPayloads: Array<Record<string, unknown>> = [];

  await page.route('**/api/v1/sales/501', async (route) => {
    detailFetchCount += 1;
    const productVersion = detailFetchCount === 1 ? 2 : 3;
    const saleVersion = detailFetchCount === 1 ? 3 : 4;
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        data: buildSavedSaleResponse({
          product_version: productVersion,
          sale_version: saleVersion,
        }),
        meta: META,
      }),
    });
  });

  await page.route('**/api/v1/sales/599', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        data: buildSavedSaleResponse({
          id: '599',
          display_status: 'ON_SALE',
          starts_at: '2026-12-20T01:00:00Z',
          can_edit: false,
        }),
        meta: META,
      }),
    });
  });

  await page.route('**/api/v1/seller/sales/501', async (route) => {
    if (route.request().method() === 'PUT') {
      putAttemptCount += 1;
      putPayloads.push(route.request().postDataJSON() as Record<string, unknown>);
      if (putAttemptCount === 1) {
        await route.fulfill({
          status: 409,
          contentType: 'application/json',
          body: JSON.stringify({
            error: {
              code: 'VERSION_CONFLICT',
              message: '다른 요청에서 먼저 수정되었습니다. 최신 정보를 다시 불러와 주세요.',
              action: 'RELOAD',
            },
            meta: META,
          }),
        });
        return;
      }
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: buildSavedSaleResponse({
            delivery_fee: 0,
            product_version: 4,
            sale_version: 5,
          }),
          meta: META,
        }),
      });
    }
  });

  // 1. Open edit page for scheduled sale
  await page.goto('/seller/sales/501/edit');
  await expect(page.getByTestId('registration-review-step')).toBeVisible();
  await expect(page.getByTestId('edit-version-badge')).toContainText('상품 v2 / 판매 v3');

  // Switch delivery to free and submit -> 409 conflict preserves input
  await page.getByTestId('edit-section-delivery').click();
  await page.getByTestId('delivery-type-free').click();
  await page.getByTestId('step-next-button').click();
  await expect(page.getByTestId('review-delivery-fee')).toContainText('무료배송');

  await page.getByTestId('step-next-button').click();
  await expect(page.getByTestId('submit-error-card')).toContainText('먼저 수정되었어요');
  await expect(page.getByTestId('review-delivery-fee')).toContainText('무료배송');
  expect(putPayloads[0].product_version).toBe(2);
  expect(putPayloads[0].sale_version).toBe(3);

  // Reload latest versions (v3/v4) and submit again
  await page.getByTestId('submit-error-reload-edit').click();
  await expect(page.getByTestId('edit-version-badge')).toContainText('상품 v3 / 판매 v4');
  await page.getByTestId('edit-section-delivery').click();
  await page.getByTestId('delivery-type-free').click();
  await page.getByTestId('step-next-button').click();
  await page.getByTestId('step-next-button').click();

  await expect(page.getByTestId('registration-complete-view')).toBeVisible();
  await expect(page.getByTestId('complete-title')).toContainText('수정됐어요');
  expect(putPayloads[1].product_version).toBe(3);
  expect(putPayloads[1].sale_version).toBe(4);

  // 2. Started sale cannot be edited
  await page.goto('/seller/sales/599/edit');
  await expect(page.getByTestId('edit-blocked-state')).toBeVisible();
});

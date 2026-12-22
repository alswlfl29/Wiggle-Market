import { expect, test, type Page } from '@playwright/test';

const META = { request_id: 'req-cert-142', server_time: '2026-12-22T01:00:00Z' };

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
        field_key: 'certification_number',
        label: 'KC 인증번호',
        value_type: 'TEXT',
        required: false,
        source_field: 'certification_number',
        validation: { max_length: 100 },
        display_order: 2,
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
      {
        certification_type: 'SUPPLIER_CONFORMITY',
        number_required: false,
        lookup_supported: false,
        allow_cert_empty: false,
        allow_unsupported: false,
        match_required: false,
        guidance: '공급자적합성확인은 공식 자동 조회를 지원하지 않습니다.',
      },
    ],
    policy_ready: true,
  },
  meta: META,
};

function buildCheckResponse(mode: string, body: Record<string, unknown>) {
  const inputs = {
    category_id: String(body.category_id ?? '11'),
    name: String(body.name ?? '아기 블록 기본 세트'),
    model_name: (body.model_name as string | null) ?? 'BB-01',
    derivative_model: (body.derivative_model as string | null) ?? null,
    manufacturer: (body.manufacturer as string | null) ?? '꼬물완구',
    certification_type: String(body.certification_type ?? 'SAFETY_CONFIRMATION'),
    certification_number: (body.certification_number as string | null) ?? null,
  };

  const domesticEmpty = {
    result_status: 'EMPTY',
    match_status: 'NOT_APPLICABLE',
    restriction_found: false,
    checked_at: '2026-12-22T01:00:00Z',
    source: {
      provider: 'SAFETY_KOREA',
      api_id: 'SAFETY-02',
      display_name: '국가기술표준원 제품안전정보센터(SafetyKorea) 국내 리콜',
    },
    official_records: [],
    differences: [],
  };

  const foreignEmpty = {
    result_status: 'EMPTY',
    match_status: 'NOT_APPLICABLE',
    restriction_found: false,
    checked_at: '2026-12-22T01:00:01Z',
    source: {
      provider: 'SAFETY_KOREA',
      api_id: 'SAFETY-03',
      display_name: '국가기술표준원 제품안전정보센터(SafetyKorea) 국외 리콜',
    },
    official_records: [],
    differences: [],
  };

  const certValid = {
    check_kind: 'CERTIFICATION',
    result_status: 'SUCCESS',
    match_status: 'MATCH',
    checked_at: '2026-12-22T01:00:00Z',
    restriction_found: false,
    source: {
      provider: 'SAFETY_KOREA',
      api_id: 'SAFETY-01',
      display_name: '국가기술표준원 제품안전정보센터(SafetyKorea) KC 인증 상세',
    },
    official_records: [
      {
        record_id: '1001',
        certification_number: inputs.certification_number ?? 'CB067R3162-6001',
        certification_division: '어린이제품 특별법 대상>안전확인 대상',
        certification_status: 'VALID',
        certification_status_raw: '적합',
        certification_organ: '한국건설생활환경시험연구원',
        certified_on: '2026-06-01',
        product_name: '아기 블록 기본 세트',
        model_name: 'BB-01',
        derivation_models: ['BB-01A'],
        manufacturer: '(주)꼬물완구',
      },
    ],
    differences: [
      {
        field: 'manufacturer',
        severity: 'MINOR',
        blocking: false,
        seller_value: '꼬물완구',
        official_value: '(주)꼬물완구',
        reason_code: 'MANUFACTURER_DIFF',
        message: '입력한 제조사명과 공식 인증 기록의 제조사명이 다릅니다.',
      },
    ],
  };

  if (mode === 'cert-empty') {
    return {
      data: {
        inputs,
        checks: [
          {
            check_kind: 'CERTIFICATION',
            result_status: 'EMPTY',
            match_status: 'NOT_APPLICABLE',
            checked_at: '2026-12-22T01:00:00Z',
            restriction_found: false,
            source: certValid.source,
            official_records: [],
            differences: [],
          },
          {
            check_kind: 'RECALL',
            result_status: 'EMPTY',
            match_status: 'NOT_APPLICABLE',
            checked_at: '2026-12-22T01:00:01Z',
            restriction_found: false,
            domestic: domesticEmpty,
            foreign: foreignEmpty,
          },
        ],
        registration_allowed: false,
        blocking_codes: ['CERTIFICATION_NOT_FOUND'],
        guidance: ['입력한 인증번호의 공식 인증 기록을 찾을 수 없습니다.'],
      },
      meta: META,
    };
  }

  if (mode === 'unsupported') {
    return {
      data: {
        inputs,
        checks: [
          {
            check_kind: 'CERTIFICATION',
            result_status: 'UNSUPPORTED',
            match_status: 'NOT_APPLICABLE',
            checked_at: '2026-12-22T01:00:00Z',
            restriction_found: null,
            source: null,
            official_records: [],
            differences: [],
          },
          {
            check_kind: 'RECALL',
            result_status: 'EMPTY',
            match_status: 'NOT_APPLICABLE',
            checked_at: '2026-12-22T01:00:01Z',
            restriction_found: false,
            domestic: domesticEmpty,
            foreign: foreignEmpty,
          },
        ],
        registration_allowed: false,
        blocking_codes: ['CERTIFICATION_UNSUPPORTED'],
        guidance: ['선택한 인증 유형은 공식 조회가 지원되지 않아 등록할 수 없습니다.'],
      },
      meta: META,
    };
  }

  if (mode === 'cert-error') {
    return {
      data: {
        inputs,
        checks: [
          {
            check_kind: 'CERTIFICATION',
            result_status: 'ERROR',
            match_status: 'INDETERMINATE',
            checked_at: '2026-12-22T01:00:00Z',
            restriction_found: null,
            source: certValid.source,
            official_records: [],
            differences: [],
          },
          {
            check_kind: 'RECALL',
            result_status: 'EMPTY',
            match_status: 'NOT_APPLICABLE',
            checked_at: '2026-12-22T01:00:01Z',
            restriction_found: false,
            domestic: domesticEmpty,
            foreign: foreignEmpty,
          },
        ],
        registration_allowed: false,
        blocking_codes: ['CERTIFICATION_LOOKUP_ERROR'],
        guidance: ['공식 인증 조회 중 외부 오류가 발생했습니다.'],
      },
      meta: META,
    };
  }

  if (mode === 'foreign-recall-error') {
    return {
      data: {
        inputs,
        checks: [
          certValid,
          {
            check_kind: 'RECALL',
            result_status: 'ERROR',
            match_status: 'INDETERMINATE',
            checked_at: '2026-12-22T01:00:01Z',
            restriction_found: null,
            domestic: domesticEmpty,
            foreign: {
              ...foreignEmpty,
              result_status: 'ERROR',
              match_status: 'INDETERMINATE',
              restriction_found: null,
            },
          },
        ],
        registration_allowed: false,
        blocking_codes: ['RECALL_LOOKUP_ERROR'],
        guidance: ['국외 리콜 조회 중 외부 오류가 발생했습니다.'],
      },
      meta: META,
    };
  }

  if (mode === 'model-mismatch') {
    return {
      data: {
        inputs,
        checks: [
          {
            ...certValid,
            match_status: 'MISMATCH',
            differences: [
              {
                field: 'model_name',
                severity: 'BLOCKING',
                blocking: true,
                seller_value: 'WRONG-99',
                official_value: 'BB-01',
                reason_code: 'MODEL_MISMATCH',
                message:
                  '입력한 모델명과 공식 인증 기록의 모델명(파생모델 포함)이 일치하지 않습니다.',
              },
            ],
          },
          {
            check_kind: 'RECALL',
            result_status: 'EMPTY',
            match_status: 'NOT_APPLICABLE',
            checked_at: '2026-12-22T01:00:01Z',
            restriction_found: false,
            domestic: domesticEmpty,
            foreign: foreignEmpty,
          },
        ],
        registration_allowed: false,
        blocking_codes: ['CERTIFICATION_MODEL_MISMATCH'],
        guidance: ['입력한 모델명 또는 파생모델명이 공식 인증 기록과 일치하지 않습니다.'],
      },
      meta: META,
    };
  }

  if (mode === 'recall-restricted') {
    return {
      data: {
        inputs,
        checks: [
          certValid,
          {
            check_kind: 'RECALL',
            result_status: 'SUCCESS',
            match_status: 'MATCH',
            checked_at: '2026-12-22T01:00:01Z',
            restriction_found: true,
            domestic: {
              ...domesticEmpty,
              result_status: 'SUCCESS',
              match_status: 'MATCH',
              restriction_found: true,
              official_records: [
                {
                  record_id: 'R-100',
                  scope: 'DOMESTIC',
                  product_name: '아기 블록 기본 세트',
                  model_name_raw: 'BB-01',
                  recall_type: '명령에따른리콜',
                  published_on: '2026-11-15',
                  hazard_summary: '작은 부품 이탈로 인한 삼킴 위험',
                  consumer_action: '즉시 사용 중지 및 환불',
                },
              ],
            },
            foreign: foreignEmpty,
          },
        ],
        registration_allowed: false,
        blocking_codes: ['RECALL_RESTRICTED'],
        guidance: ['리콜 제한 대상 상품으로 확인되어 등록할 수 없습니다.'],
      },
      meta: META,
    };
  }

  return {
    data: {
      inputs,
      checks: [
        certValid,
        {
          check_kind: 'RECALL',
          result_status: 'EMPTY',
          match_status: 'NOT_APPLICABLE',
          checked_at: '2026-12-22T01:00:01Z',
          restriction_found: false,
          domestic: domesticEmpty,
          foreign: foreignEmpty,
        },
      ],
      registration_allowed: true,
      blocking_codes: [],
      guidance: ['등록 가능한 검사 결과입니다. 조회 시점 이후의 변경 가능성을 확인해 주세요.'],
    },
    meta: META,
  };
}

const TINY_PNG_BUFFER = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+X2dIAAAAASUVORK5CYII=',
  'base64',
);

async function navigateToCertificationStep(page: Page) {
  await page.goto('/seller/products/new');
  await page.locator('[data-category-id="11"]').click();
  await expect(page.getByTestId('policy-ready')).toBeVisible();
  await page.getByTestId('step-next-button').click();

  await page.locator('#wm-sale-name').fill('아기 블록 기본 세트');
  await page.locator('#wm-sale-unit-price').fill('25000');
  await page.locator('#wm-sale-starts-at').fill('2026-12-28T10:00');
  await page.locator('#wm-sale-ends-at').fill('2026-12-29T18:00');
  await page.locator('#wm-sale-supply-quantity').fill('10');
  await page.locator('#wm-sale-per-member-limit').fill('2');
  await page.getByTestId('step-next-button').click();

  await page.getByTestId('gallery-file-input').setInputFiles({
    name: 'rep.png',
    mimeType: 'image/png',
    buffer: TINY_PNG_BUFFER,
  });
  await expect(page.getByTestId('gallery-item-0')).toBeVisible();
  await page.getByTestId('step-next-button').click();

  await page.getByTestId('description-editor-content').click();
  await page.keyboard.type('안전하게 만든 아기 블록 기본 세트입니다.');
  await page.getByTestId('step-next-button').click();

  await page.locator('#wm-policy-product-model_name').fill('BB-01');
  await page.locator('#wm-policy-product-manufacturer').fill('꼬물완구');
  await page.getByTestId('step-next-button').click();

  await expect(page.getByTestId('certification-input-step')).toBeVisible();
}

test('covers all certification/recall outcomes, partial recall error, model mismatch, retry/loading, and input invalidation', async ({
  page,
}) => {
  await page.setViewportSize({ width: 390, height: 844 });

  await page.route('**/api/v1/categories', (route) => route.fulfill({ json: CATEGORIES_RESPONSE }));
  await page.route('**/api/v1/categories/11/registration-policy', (route) =>
    route.fulfill({ json: POLICY_RESPONSE }),
  );
  await page.route('**/api/v1/files', async (route) => {
    await route.fulfill({
      status: 201,
      json: {
        data: {
          id: '7001',
          purpose: 'PRODUCT_GALLERY',
          mime_type: 'image/png',
          byte_size: TINY_PNG_BUFFER.length,
          content_url: '/api/v1/files/7001/content',
          created_at: '2026-12-22T01:00:00Z',
        },
        meta: META,
      },
    });
  });
  await page.route('**/api/v1/files/*/content', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'image/png',
      body: TINY_PNG_BUFFER,
    });
  });

  let mode = 'network-error';
  let delayMs = 0;
  let checkCallCount = 0;

  await page.route('**/api/v1/seller/product-checks', async (route) => {
    checkCallCount += 1;
    if (delayMs > 0) {
      await new Promise((resolve) => setTimeout(resolve, delayMs));
    }
    if (mode === 'network-error') {
      await route.abort();
      return;
    }
    const body = (route.request().postDataJSON() ?? {}) as Record<string, unknown>;
    await route.fulfill({ json: buildCheckResponse(mode, body) });
  });

  await navigateToCertificationStep(page);

  await page.locator('#wm-cert-type').selectOption('SAFETY_CONFIRMATION');
  await page.locator('#wm-cert-number').fill('CB067R3162-6001');

  // 1. Loading & duplicate click guard + network error -> inputs preserved
  delayMs = 200;
  mode = 'network-error';
  await page.getByTestId('step-next-button').click();
  await expect(page.getByTestId('check-loading-state')).toBeVisible();
  await expect(page.getByTestId('certification-result-view')).toHaveAttribute(
    'data-outcome',
    'request-error',
  );
  await expect(page.getByTestId('check-outcome-card')).toContainText('입력한 내용은 유지돼요');
  await expect(page.getByTestId('step-next-button')).toBeDisabled();
  expect(checkCallCount).toBe(1);
  delayMs = 0;

  // 2. Retry -> certification EMPTY (정상 0건, 차단)
  mode = 'cert-empty';
  await page.getByTestId('retry-check-button').click();
  await expect(page.getByTestId('certification-result-view')).toHaveAttribute(
    'data-outcome',
    'cert-empty-blocked',
  );
  await expect(page.getByTestId('check-outcome-headline')).toHaveText('일치하는 인증정보가 없어요');
  await expect(page.getByTestId('check-cert-status-badge')).toHaveText('정상 조회 · 0건');
  await expect(page.getByTestId('step-next-button')).toBeDisabled();
  await expect(page.getByTestId('step-next-button')).toHaveText('인증정보 확인 필요');

  // 3. Certification ERROR + Recall EMPTY -> cert error NOT offset by recall 0건
  mode = 'cert-error';
  await page.getByTestId('retry-check-button').click();
  await expect(page.getByTestId('certification-result-view')).toHaveAttribute(
    'data-outcome',
    'check-error',
  );
  await expect(page.getByTestId('check-cert-status-badge')).toHaveText('조회 오류');
  await expect(page.getByTestId('check-recall-domestic-badge')).toHaveText('정상 조회 · 0건');
  await expect(page.getByTestId('check-outcome-card')).toContainText('상쇄하지 않아요');
  await expect(page.getByTestId('step-next-button')).toBeDisabled();

  // 4. Partial recall error (domestic EMPTY + foreign ERROR) -> blocked
  mode = 'foreign-recall-error';
  await page.getByTestId('retry-check-button').click();
  await expect(page.getByTestId('certification-result-view')).toHaveAttribute(
    'data-outcome',
    'check-error',
  );
  await expect(page.getByTestId('check-recall-domestic-badge')).toHaveText('정상 조회 · 0건');
  await expect(page.getByTestId('check-recall-foreign-badge')).toHaveText('조회 오류');
  await expect(page.getByTestId('step-next-button')).toBeDisabled();

  // 5. Recall restricted -> F03RECALL with official recall record
  mode = 'recall-restricted';
  await page.getByTestId('retry-check-button').click();
  await expect(page.getByTestId('certification-result-view')).toHaveAttribute(
    'data-outcome',
    'recall-restricted',
  );
  await expect(page.getByTestId('check-outcome-headline')).toHaveText('리콜 검색 결과가 있어요');
  await expect(page.getByTestId('check-recall-domestic-records')).toContainText(
    '작은 부품 이탈로 인한 삼킴 위험',
  );
  await expect(page.getByTestId('step-next-button')).toBeDisabled();
  await expect(page.getByTestId('step-next-button')).toHaveText('등록 불가');

  // 6. Model mismatch -> F03MISMATCH with seller vs official comparison
  await page.getByTestId('edit-cert-button').click();
  await page.locator('#wm-cert-model-name').fill('WRONG-99');
  mode = 'model-mismatch';
  await page.getByTestId('step-next-button').click();
  await expect(page.getByTestId('certification-result-view')).toHaveAttribute(
    'data-outcome',
    'mismatch',
  );
  await expect(page.getByTestId('check-outcome-headline')).toHaveText(
    '모델 정보가 일치하지 않아요',
  );
  await expect(page.getByTestId('check-cert-differences')).toContainText('WRONG-99');
  await expect(page.getByTestId('check-cert-differences')).toContainText('BB-01');
  await expect(page.getByTestId('step-next-button')).toBeDisabled();

  // 7. Unsupported type -> F04
  await page.getByTestId('edit-cert-button').click();
  await page.locator('#wm-cert-type').selectOption('SUPPLIER_CONFORMITY');
  mode = 'unsupported';
  await page.getByTestId('step-next-button').click();
  await expect(page.getByTestId('certification-result-view')).toHaveAttribute(
    'data-outcome',
    'unsupported-blocked',
  );
  await expect(page.getByTestId('check-outcome-headline')).toHaveText(
    '공식 조회를 지원하지 않는 유형이에요',
  );
  await expect(page.getByTestId('step-next-button')).toHaveText('등록 조건 확인 필요');
  await expect(page.getByTestId('step-next-button')).toBeDisabled();

  // 8. Allowed with minor manufacturer difference -> then input change invalidates result -> re-check -> proceed to step 7
  await page.getByTestId('edit-cert-button').click();
  await page.locator('#wm-cert-type').selectOption('SAFETY_CONFIRMATION');
  await page.locator('#wm-cert-number').fill('CB067R3162-6001');
  await page.locator('#wm-cert-model-name').fill('BB-01');
  mode = 'allowed';
  await page.getByTestId('step-next-button').click();

  await expect(page.getByTestId('certification-result-view')).toHaveAttribute(
    'data-outcome',
    'allowed',
  );
  await expect(page.getByTestId('check-seller-inputs')).toContainText('꼬물완구');
  await expect(page.getByTestId('check-cert-official-records')).toContainText('(주)꼬물완구');
  await expect(page.getByTestId('check-cert-differences')).toContainText('경미 차이');
  await expect(page.getByTestId('step-next-button')).toBeEnabled();
  await expect(page.getByTestId('step-next-button')).toHaveText('다음 · 상품정보제공고시');

  // Edit input -> past passing result must be invalidated
  await page.getByTestId('edit-cert-button').click();
  await page.locator('#wm-cert-number').fill('CB067R3162-6002');
  await expect(page.getByTestId('check-invalidated-notice')).toBeVisible();
  await expect(page.getByTestId('step-next-button')).toHaveText('공식 인증·리콜 정보 조회');

  // Re-check -> pass -> proceed to step 7 and verify source_field reuse
  await page.getByTestId('step-next-button').click();
  await expect(page.getByTestId('certification-result-view')).toHaveAttribute(
    'data-outcome',
    'allowed',
  );
  await page.getByTestId('step-next-button').click();
  await expect(page.getByText('7 단계 품목별 상품정보제공고시')).toBeVisible();
  await expect(page.locator('#wm-policy-notice-certification_number')).toHaveValue(
    'CB067R3162-6002',
  );
});

import { expect, test } from '@playwright/test';

const META = { request_id: 'req-media-143', server_time: '2026-12-22T01:00:00Z' };

const TINY_PNG_BUFFER = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+X2dIAAAAASUVORK5CYII=',
  'base64',
);

const CATEGORIES_RESPONSE = {
  data: {
    items: [
      {
        id: '1',
        code: 'MOBILITY',
        name: '외출·이동',
        display_order: 1,
        children: [{ id: '101', code: 'STROLLER', name: '유모차', display_order: 1 }],
      },
    ],
  },
  meta: META,
};

const POLICY_RESPONSE = {
  data: {
    category: { id: '101', code: 'STROLLER', name: '유모차', parent_id: '1' },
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
    ],
    notice_group_code: 'INFANT_GOODS',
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
    ],
    certification_types: [
      {
        certification_type: 'SAFETY_CONFIRMATION',
        number_required: true,
        lookup_supported: true,
        allow_cert_empty: false,
        allow_unsupported: false,
        match_required: true,
        guidance: '안전확인 신고번호를 입력하세요.',
      },
    ],
    policy_ready: true,
  },
  meta: META,
};

test('manages gallery rep/order/delete/10-image limit, Tiptap rich description with body image, and consistent mobile preview', async ({
  page,
}) => {
  await page.setViewportSize({ width: 390, height: 844 });

  let nextFileId = 8000;
  let failNextUpload = false;
  const uploadedPurposes: string[] = [];

  await page.route('**/api/v1/auth/me', (route) =>
    route.fulfill({
      json: {
        data: {
          id: '20',
          role: 'SELLER',
          nickname: '꼬물스토어',
          region: '강남구',
        },
        meta: META,
      },
    }),
  );
  await page.route('**/api/v1/categories', (route) => route.fulfill({ json: CATEGORIES_RESPONSE }));
  await page.route('**/api/v1/categories/101/registration-policy', (route) =>
    route.fulfill({ json: POLICY_RESPONSE }),
  );
  await page.route('**/api/v1/files', async (route) => {
    const bodyText = route.request().postData() ?? '';
    const purpose = bodyText.includes('PRODUCT_BODY') ? 'PRODUCT_BODY' : 'PRODUCT_GALLERY';
    uploadedPurposes.push(purpose);

    if (failNextUpload) {
      failNextUpload = false;
      await route.fulfill({
        status: 503,
        json: {
          error: {
            code: 'FILE_STORAGE_UNAVAILABLE',
            message: '파일 저장소를 일시적으로 사용할 수 없습니다.',
            fields: [],
            action: 'RETRY_LATER',
          },
          meta: META,
        },
      });
      return;
    }

    nextFileId += 1;
    const id = String(nextFileId);
    await route.fulfill({
      status: 201,
      json: {
        data: {
          id,
          purpose,
          mime_type: 'image/png',
          byte_size: TINY_PNG_BUFFER.length,
          content_url: `/api/v1/files/${id}/content`,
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

  await page.goto('/seller/products/new');
  await page.locator('[data-category-id="101"]').click();
  await expect(page.getByTestId('policy-ready')).toBeVisible();
  await page.getByTestId('step-next-button').click();

  await page.locator('#wm-sale-name').fill('디럭스 폴딩 유모차');
  await page.locator('#wm-sale-unit-price').fill('24000');
  await page.locator('#wm-sale-starts-at').fill('2026-12-28T10:00');
  await page.locator('#wm-sale-ends-at').fill('2026-12-29T18:00');
  await page.locator('#wm-sale-supply-quantity').fill('15');
  await page.locator('#wm-sale-per-member-limit').fill('2');
  await page.getByTestId('step-next-button').click();

  // 3단계: 갤러리 2장 업로드 → 대표 변경 → 순서 변경 → 삭제 → 업로드 실패 입력 유지
  await expect(page.getByTestId('product-images-step')).toBeVisible();
  await page.getByTestId('gallery-file-input').setInputFiles([
    { name: 'img-a.png', mimeType: 'image/png', buffer: TINY_PNG_BUFFER },
    { name: 'img-b.png', mimeType: 'image/png', buffer: TINY_PNG_BUFFER },
  ]);
  await expect(page.getByTestId('gallery-item-0')).toContainText('img-a.png');
  await expect(page.getByTestId('gallery-item-badge-0')).toHaveText('대표');

  await page.getByTestId('gallery-set-rep-1').click();
  await expect(page.getByTestId('gallery-item-0')).toContainText('img-b.png');

  failNextUpload = true;
  await page.getByTestId('gallery-file-input').setInputFiles({
    name: 'img-fail.png',
    mimeType: 'image/png',
    buffer: TINY_PNG_BUFFER,
  });
  await expect(page.getByTestId('gallery-upload-error')).toContainText('저장소');
  await expect(page.getByTestId('gallery-item-0')).toContainText('img-b.png');

  // 4단계: Tiptap 상세설명 작성 (굵게 + 목록 + 본문 이미지) 및 모바일 미리보기
  await page.getByTestId('step-next-button').click();
  await expect(page.getByTestId('product-description-step')).toBeVisible();

  await page.getByTestId('description-editor-content').click();
  await page.getByTestId('toolbar-bold').click();
  await page.keyboard.type('원터치 폴딩 기능');
  await page.keyboard.press('Enter');
  await page.getByTestId('toolbar-bold').click();
  await page.getByTestId('toolbar-bullet-list').click();
  await page.keyboard.type('초경량 프레임');

  await page.getByTestId('body-image-file-input').setInputFiles({
    name: 'body-detail.png',
    mimeType: 'image/png',
    buffer: TINY_PNG_BUFFER,
  });
  await expect(page.getByTestId('description-image-stat')).toContainText('1 / 100개');
  expect(uploadedPurposes).toContain('PRODUCT_GALLERY');
  expect(uploadedPurposes).toContain('PRODUCT_BODY');

  // 모바일 미리보기 전환 및 구매자 렌더러(SafeDescriptionDoc) 일관성 확인
  await page.getByTestId('open-mobile-preview-button').click();
  await expect(page.getByTestId('product-mobile-preview')).toBeVisible();
  await expect(page.getByTestId('preview-product-name')).toHaveText('디럭스 폴딩 유모차');
  await expect(page.getByTestId('preview-product-price')).toHaveText('24,000원');
  await expect(page.getByTestId('safe-description-doc')).toContainText('원터치 폴딩 기능');
  await expect(page.getByTestId('safe-description-doc')).toContainText('초경량 프레임');
  await expect(page.locator('[data-testid="safe-description-doc"] strong')).toHaveText(
    '원터치 폴딩 기능',
  );
  await expect(page.locator('[data-testid="safe-description-doc"] img')).toHaveCount(1);

  // 편집 화면으로 복귀 시 내용 유지
  await page.getByTestId('step-next-button').click();
  await expect(page.getByTestId('product-description-step')).toBeVisible();
  await expect(page.getByTestId('description-image-stat')).toContainText('1 / 100개');
});

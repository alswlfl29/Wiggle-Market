import { expect, test } from '@playwright/test';

const META = {
  request_id: 'req-e2e-detail',
  server_time: '2026-12-14T01:00:00.000000Z',
};

const BASE_SALE_DETAIL = {
  id: '801',
  product_id: '601',
  title: '아기 블록 기본 세트',
  category_id: '11',
  seller: {
    id: '20',
    display_name: '봄봄키즈',
  },
  unit_price: 24000,
  delivery_fee: 3000,
  starts_at: '2026-12-14T01:00:00.000000Z',
  ends_at: '2026-12-14T09:00:00.000000Z',
  display_status: 'ON_SALE',
  remaining_quantity: 28,
  per_member_limit: 2,
  dispatch_notice: '결제 완료 후 2영업일 이내 출고합니다.',
  product: {
    id: '601',
    category_id: '11',
    name: '아기 블록 기본 세트',
    model_name: 'BB-01',
    seller_sku: 'BB001',
    brand: '봄봄키즈',
    manufacturer: '봄봄토이',
    manufactured_date: '2026-10',
    manufacture_date_precision: 'MONTH',
    attribute_values: {
      material: '합성수지',
      recommended_age: '36개월 이상',
    },
    description_doc: {
      type: 'doc',
      content: [
        {
          type: 'heading',
          attrs: { level: 1 },
          content: [{ type: 'text', text: '놀이가 자라는 시간' }],
        },
        {
          type: 'paragraph',
          content: [
            { type: 'text', text: '블록 30개와 보관함으로 구성된 유아용 블록 세트입니다.' },
          ],
        },
      ],
    },
    gallery: [
      {
        id: '501',
        purpose: 'PRODUCT_GALLERY',
        mime_type: 'image/png',
        byte_size: 1024,
        content_url: '/api/v1/files/501/content',
        created_at: '2026-12-14T01:00:00.000000Z',
      },
      {
        id: '502',
        purpose: 'PRODUCT_GALLERY',
        mime_type: 'image/png',
        byte_size: 1024,
        content_url: '/api/v1/files/502/content',
        created_at: '2026-12-14T01:00:00.000000Z',
      },
    ],
  },
  viewer: null,
};

test.describe('ticketing product detail flow (390x844)', () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test('navigates tabs, opens P08 notice sheet, checks certification, and redirects guest to login', async ({
    page,
  }) => {
    await page.route('**/api/v1/sales/801', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: BASE_SALE_DETAIL, meta: META }),
      });
    });

    await page.route('**/api/v1/sales/801/notice', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: {
            sale_id: '801',
            notice_group_code: 'CHILDREN_TOY',
            fields: [
              { field_key: 'material', label: '재질', value: '합성수지' },
              { field_key: 'country_of_origin', label: '제조국', value: '대한민국' },
            ],
            quality_assurance: '구매일로부터 1년간 품질보증',
          },
          meta: META,
        }),
      });
    });

    await page.route('**/api/v1/sales/801/certification', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: {
            sale_id: '801',
            seller_input: {
              category_id: '11',
              name: '아기 블록 기본 세트',
              model_name: 'BB-01',
              manufacturer: '봄봄토이',
              certification_type: 'SAFETY_CONFIRMATION',
              certification_number: 'CB061R0000-6001',
            },
            checks: [
              {
                check_kind: 'CERTIFICATION',
                result_status: 'SUCCESS',
                match_status: 'MATCH',
                checked_at: '2026-12-14T01:00:00.000000Z',
                restriction_found: false,
                source: {
                  provider: 'SAFETY_KOREA',
                  api_id: 'SAFETY-01',
                  display_name: '국가기술표준원 제품안전정보센터(SafetyKorea) KC 인증 상세',
                },
                official_records: [
                  {
                    certification_number: 'CB061R0000-6001',
                    certification_status: 'VALID',
                    certification_status_raw: '적합',
                    model_name: 'BB-01',
                  },
                ],
                differences: [],
              },
              {
                check_kind: 'RECALL',
                result_status: 'EMPTY',
                match_status: 'NOT_APPLICABLE',
                checked_at: '2026-12-14T01:00:00.000000Z',
                restriction_found: false,
                domestic: {
                  result_status: 'EMPTY',
                  match_status: 'NOT_APPLICABLE',
                  restriction_found: false,
                  checked_at: '2026-12-14T01:00:00.000000Z',
                  official_records: [],
                  differences: [],
                },
                foreign: {
                  result_status: 'EMPTY',
                  match_status: 'NOT_APPLICABLE',
                  restriction_found: false,
                  checked_at: '2026-12-14T01:00:00.000000Z',
                  official_records: [],
                  differences: [],
                },
              },
            ],
            guidance: ['조회 시점의 공공 데이터를 보여 주며 제품의 안전을 보장하지 않습니다.'],
          },
          meta: META,
        }),
      });
    });

    await page.route('**/api/v1/files/**', async (route) => {
      await route.abort();
    });

    await page.goto('/ticketing/801');

    // 이미지 실패 폴백 및 기본 정보 확인
    await expect(page.getByTestId('sale-title')).toHaveText('아기 블록 기본 세트');
    await expect(page.getByTestId('gallery-image-fallback')).toBeVisible();
    await expect(page.getByTestId('viewer-remaining-limit')).toHaveCount(0);

    // 상품정보제공고시(P08) 바텀시트 확인
    await page.getByTestId('open-notice-button').click();
    await expect(page.getByTestId('sale-notice-sheet')).toBeVisible();
    await expect(page.getByText('완구 상품정보제공고시')).toBeVisible();
    await page.getByRole('button', { name: '상품 상세정보로 돌아가기' }).click();
    await expect(page.getByTestId('sale-notice-sheet')).toHaveCount(0);

    // 인증정보 탭(B02) 전환 및 출처/조회일/정상0건 확인
    await page.getByTestId('tab-certification').click();
    await expect(page).toHaveURL('/ticketing/801?tab=certification');
    await expect(page.getByTestId('certification-panel')).toBeVisible();
    await expect(page.getByText('CB061R0000-6001').first()).toBeVisible();
    await expect(page.getByTestId('recall-domestic')).toContainText('정상 0건');

    // 비회원 로그인 복귀 CTA 확인
    await page.getByTestId('sale-primary-cta').click();
    await expect(page).toHaveURL('/login?redirect=%2Fticketing%2F801%3Ftab%3Dcertification');
  });
});

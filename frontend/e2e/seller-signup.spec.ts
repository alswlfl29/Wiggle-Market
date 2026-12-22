import { expect, test } from '@playwright/test';

const META = {
  request_id: 'req-e2e-seller-signup-001',
  server_time: '2026-12-22T01:00:00.000000Z',
};

test.describe('A03 seller login, stepped signup, and completion flow (390x844)', () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test('seller completes stepped form with back navigation, consents, and final single submission', async ({
    page,
  }) => {
    await page.route('**/api/v1/auth/exchange', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: {
            mode: 'SIGNUP_REQUIRED',
            expires_at: '2026-12-22T01:10:00.000000Z',
            flow: 'SELLER',
            basic: {
              name: '이예시',
              email: 'seller@example.com',
              phone: '01023456789',
              profile_image_url: null,
            },
            missing_fields: [],
            return_to: '/seller',
          },
          meta: META,
        }),
      });
    });

    let submitCount = 0;
    let capturedBody: Record<string, unknown> | null = null;
    await page.route('**/api/v1/auth/signups/seller', async (route) => {
      submitCount += 1;
      capturedBody = route.request().postDataJSON() as Record<string, unknown>;
      await route.fulfill({
        status: 201,
        contentType: 'application/json',
        body: JSON.stringify({
          data: {
            expires_at: '2026-12-22T13:00:00.000000Z',
            member: {
              id: '20',
              role: 'SELLER',
              name: '이예시',
              email: 'seller@example.com',
              phone: '010-****-6789',
              nickname: '봄봄키즈',
              profile_image_url: null,
              region: '역삼동',
            },
            seller: {
              id: '20',
              display_name: '봄봄키즈',
              introduction: '아이의 첫 물건을 함께해요.',
              customer_phone: '0212345678',
              store_url: 'https://example.com/store',
              legal_name: '이예시',
              birth_date_masked: '1990-**-**',
              postal_code: '06220',
              road_address: '서울특별시 강남구 테헤란로 212',
              detail_address: '2층',
              created_at: '2026-12-22T01:00:00.000000Z',
              updated_at: '2026-12-22T01:00:00.000000Z',
            },
            return_to: '/seller',
          },
          meta: META,
        }),
      });
    });

    await page.route('https://t1.kakaocdn.net/**', (route) =>
      route.fulfill({
        status: 200,
        contentType: 'application/javascript',
        body: `window.kakao = { Postcode: class { constructor(options) { this.options = options; } embed(el) { const b = document.createElement('button'); b.type = 'button'; b.dataset.testid = 'mock-kakao-yeoksam'; b.textContent = '서울특별시 강남구 테헤란로 212'; b.onclick = () => this.options.oncomplete({ roadAddress: '서울특별시 강남구 테헤란로 212', jibunAddress: '서울특별시 강남구 역삼동 718-5', zonecode: '06220', sido: '서울특별시', sigungu: '강남구', bname: '역삼동', bcode: '1168010100', sigunguCode: '11680' }); el.append(b); } } };`,
      }),
    );

    await page.goto('/auth/callback#exchange_code=new-seller-code');
    await expect(page).toHaveURL('/signup/seller');

    // Step 1: 판매자 정보 입력
    await expect(page.getByTestId('seller-signup-step-1')).toBeVisible();
    await expect(page.locator('input[name="nickname"]')).toHaveCount(0);
    await page.locator('input[name="birth_date"]').fill('1990-05-12');
    await page.getByTestId('seller-address-search-button').click();
    await page.getByTestId('mock-kakao-yeoksam').click();
    await page.locator('input[name="detail_address"]').fill('2층');
    await page.getByTestId('seller-step1-next-button').click();

    // Step 2: 스토어 정보 입력 + 이전 이동 시 입력 유지 확인
    await expect(page.getByTestId('seller-signup-step-2')).toBeVisible();
    await page.locator('input[name="display_name"]').fill('봄봄키즈');
    await page.locator('input[name="store_url"]').fill('https://example.com/store');
    await page.locator('input[name="introduction"]').fill('아이의 첫 물건을 함께해요.');
    await page.locator('input[name="customer_phone"]').fill('02-1234-5678');

    await page.getByTestId('seller-step2-prev-button').click();
    await expect(page.locator('input[name="detail_address"]')).toHaveValue('2층');
    await page.getByTestId('seller-step1-next-button').click();
    await expect(page.locator('input[name="display_name"]')).toHaveValue('봄봄키즈');

    // Step 3: 가입정보 확인 (아직 서버 제출 없음)
    await page.getByTestId('seller-step2-next-button').click();
    await expect(page.getByTestId('seller-signup-step-3')).toBeVisible();
    expect(submitCount).toBe(0);

    // 필수 동의 후 최종 1회 제출 -> Step 4 완료
    await page.getByTestId('seller-agree-all').click();
    await page.getByTestId('seller-submit-button').click();

    await expect(page.getByTestId('seller-signup-complete')).toBeVisible();
    await expect(page.getByTestId('seller-complete-display-name')).toHaveText('봄봄키즈');
    expect(submitCount).toBe(1);
    expect(capturedBody).toEqual({
      basic: {
        name: '이예시',
        email: 'seller@example.com',
        phone: '01023456789',
      },
      seller: {
        legal_name: '이예시',
        birth_date: '1990-05-12',
        display_name: '봄봄키즈',
        store_url: 'https://example.com/store',
        introduction: '아이의 첫 물건을 함께해요.',
        customer_phone: '0212345678',
        postal_code: '06220',
        road_address: '서울특별시 강남구 테헤란로 212',
        detail_address: '2층',
        region_code: '1168010100',
        region_level: 'DONG',
      },
      terms_agreed: true,
      privacy_agreed: true,
    });

    await page.getByTestId('seller-complete-home-button').click();
    await expect(page).toHaveURL('/seller');
  });

  test('preserves input on region mapping failure and expired ticket without showing completion', async ({
    page,
  }) => {
    await page.route('**/api/v1/auth/exchange', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: {
            mode: 'SIGNUP_REQUIRED',
            expires_at: '2026-12-22T01:10:00.000000Z',
            flow: 'SELLER',
            basic: {
              name: '이예시',
              email: 'seller@example.com',
              phone: '01023456789',
              profile_image_url: null,
            },
            missing_fields: [],
            return_to: '/seller',
          },
          meta: META,
        }),
      });
    });

    let attempt = 0;
    await page.route('**/api/v1/auth/signups/seller', async (route) => {
      attempt += 1;
      if (attempt === 1) {
        await route.fulfill({
          status: 422,
          contentType: 'application/json',
          body: JSON.stringify({
            error: {
              code: 'REGION_MAPPING_FAILED',
              message: '등록되지 않은 지역 코드이거나 지역 단계가 일치하지 않습니다.',
              fields: [
                {
                  field: 'seller.region_code',
                  code: 'REGION_MAPPING_FAILED',
                  message: '주소를 다시 선택해 주세요.',
                },
              ],
              action: 'EDIT_INPUT',
              context: {},
            },
            meta: META,
          }),
        });
        return;
      }

      await route.fulfill({
        status: 401,
        contentType: 'application/json',
        body: JSON.stringify({
          error: {
            code: 'SIGNUP_TICKET_EXPIRED',
            message: '가입 인증이 만료되었습니다.',
            fields: [],
            action: 'LOGIN',
            context: {},
          },
          meta: META,
        }),
      });
    });

    await page.route('https://t1.kakaocdn.net/**', (route) =>
      route.fulfill({
        status: 200,
        contentType: 'application/javascript',
        body: `window.kakao = { Postcode: class { constructor(options) { this.options = options; } embed(el) { const b = document.createElement('button'); b.type = 'button'; b.dataset.testid = 'mock-kakao-yeoksam'; b.textContent = '서울특별시 강남구 테헤란로 212'; b.onclick = () => this.options.oncomplete({ roadAddress: '서울특별시 강남구 테헤란로 212', jibunAddress: '서울특별시 강남구 역삼동 718-5', zonecode: '06220', sido: '서울특별시', sigungu: '강남구', bname: '역삼동', bcode: '1168010100', sigunguCode: '11680' }); el.append(b); } } };`,
      }),
    );

    await page.goto('/auth/callback#exchange_code=seller-error-code');
    await expect(page).toHaveURL('/signup/seller');

    await page.getByTestId('seller-address-search-button').click();
    await page.getByTestId('mock-kakao-yeoksam').click();
    await page.getByTestId('seller-step1-next-button').click();

    await page.locator('input[name="display_name"]').fill('봄봄키즈');
    await page.locator('input[name="introduction"]').fill('유아용품 전문');
    await page.locator('input[name="customer_phone"]').fill('0212345678');
    await page.getByTestId('seller-step2-next-button').click();

    await page.getByTestId('seller-agree-all').click();
    await page.getByTestId('seller-submit-button').click();

    // 1) 422 지역 매핑 실패 -> Step 1 복귀 + 주소 오류 표시 + 완료 화면 미표시
    await expect(page.getByTestId('seller-signup-complete')).toHaveCount(0);
    await expect(page.getByTestId('seller-signup-step-1')).toBeVisible();
    await expect(page.getByTestId('seller-address-field')).toContainText(
      '주소를 다시 선택해 주세요.',
    );

    // 다시 Step 3 제출 -> 2) 401 티켓 만료 -> 재인증 CTA 표시 + 완료 화면 미표시
    await page.getByTestId('seller-step1-next-button').click();
    await expect(page.locator('input[name="display_name"]')).toHaveValue('봄봄키즈');
    await page.getByTestId('seller-step2-next-button').click();
    await page.getByTestId('seller-submit-button').click();

    await expect(page.getByTestId('seller-signup-complete')).toHaveCount(0);
    await expect(page.getByTestId('seller-signup-reauth-button')).toBeVisible();
  });
});

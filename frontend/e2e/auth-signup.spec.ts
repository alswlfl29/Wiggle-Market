import { expect, test } from '@playwright/test';

const META = {
  request_id: 'req-e2e-auth-001',
  server_time: '2026-12-21T12:00:00.000000Z',
};

const HOME_EMPTY_DATA = {
  today_sales: [],
  upcoming_sales: [],
  nearby_trades: [],
};

test.describe('A01/A02 login, auth callback, and member signup flow (390x844)', () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test('existing member exchanges code and returns to authorized target path, blocking disallowed role path', async ({
    page,
  }) => {
    await page.route('**/api/v1/auth/exchange', async (route) => {
      const body = route.request().postDataJSON() as { exchange_code: string };
      if (body.exchange_code === 'existing-member-code') {
        await route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify({
            data: {
              mode: 'AUTHENTICATED',
              expires_at: '2026-12-22T00:00:00.000000Z',
              member: {
                id: '7',
                role: 'MEMBER',
                name: '김예시',
                email: 'member@example.com',
                phone: '010-****-5678',
                nickname: '육아친구',
                profile_image_url: null,
                region: '역삼동',
              },
              return_to: '/trades/new',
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
          data: {
            mode: 'AUTHENTICATED',
            expires_at: '2026-12-22T00:00:00.000000Z',
            member: {
              id: '7',
              role: 'MEMBER',
              name: '김예시',
              email: 'member@example.com',
              phone: '010-****-5678',
              nickname: '육아친구',
              profile_image_url: null,
              region: '역삼동',
            },
            return_to: '/seller/products',
          },
          meta: META,
        }),
      });
    });

    await page.route('**/api/v1/me', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: { id: '7', role: 'MEMBER', nickname: '육아친구', region: '역삼동' },
          meta: META,
        }),
      });
    });
    await page.route('**/api/v1/categories', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: { items: [] }, meta: META }),
      });
    });
    await page.route('**/api/v1/home**', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: HOME_EMPTY_DATA, meta: META }),
      });
    });

    // 1) 권한 있는 요청 화면(/trades/new)으로 복귀
    await page.goto('/auth/callback#exchange_code=existing-member-code');
    await expect(page).toHaveURL('/trades/new');

    // 2) MEMBER에게 허용되지 않는 /seller 경로는 홈(/)으로 안전 복귀
    await page.goto('/auth/callback#exchange_code=member-disallowed-return');
    await expect(page).toHaveURL('/');
  });

  test('new user completes missing basic info, searches region without calling /regions, and returns to requested path', async ({
    page,
  }) => {
    let regionsApiCalled = false;
    await page.route('**/api/v1/regions**', async (route) => {
      regionsApiCalled = true;
      await route.abort();
    });

    await page.route('**/api/v1/auth/exchange', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: {
            mode: 'SIGNUP_REQUIRED',
            expires_at: '2026-12-21T12:10:00.000000Z',
            flow: 'MEMBER',
            basic: {
              name: '김예시',
              email: null,
              phone: '01012345678',
              profile_image_url: null,
            },
            missing_fields: ['email', 'nickname', 'region_code', 'region_level'],
            return_to: '/trades/new',
          },
          meta: META,
        }),
      });
    });

    let capturedSignupBody: Record<string, unknown> | null = null;
    await page.route('**/api/v1/auth/signups/member', async (route) => {
      capturedSignupBody = route.request().postDataJSON() as Record<string, unknown>;
      await route.fulfill({
        status: 201,
        contentType: 'application/json',
        body: JSON.stringify({
          data: {
            expires_at: '2026-12-22T00:00:00.000000Z',
            member: {
              id: '22',
              role: 'MEMBER',
              name: '김예시',
              email: 'newbie@example.com',
              phone: '010-****-5678',
              nickname: '꼬물맘',
              profile_image_url: null,
              region: '역삼동',
            },
            return_to: '/trades/new',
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

    await page.goto('/auth/callback#exchange_code=new-member-code');
    await expect(page).toHaveURL('/signup/member');

    // 기본정보: 제공된 이름/휴대전화 비활성, 미제공 이메일 입력 가능
    await expect(page.getByTestId('signup-missing-basic-notice')).toBeVisible();
    await expect(page.locator('input[name="name"]')).toBeDisabled();
    await expect(page.locator('input[name="phone"]')).toBeDisabled();
    await expect(page.locator('input[name="email"]')).toBeEnabled();

    await page.locator('input[name="email"]').fill('newbie@example.com');
    await page.locator('input[name="nickname"]').fill('꼬물맘');

    // 활동지역 검색 및 선택 (카카오 우편번호 임베드)
    await page.getByTestId('signup-region-search-button').click();
    await expect(page.getByTestId('region-search-sheet')).toBeVisible();
    await page.getByTestId('mock-kakao-yeoksam').click();

    await expect(page.locator('input[name="region"]')).toHaveValue('서울특별시 강남구 역삼동');

    // 재검색 취소 시 기존 선택 유지
    await page.getByTestId('signup-region-search-button').click();
    await page.getByRole('button', { name: '활동지역 검색 닫기' }).click();
    await expect(page.locator('input[name="region"]')).toHaveValue('서울특별시 강남구 역삼동');

    // 주소 선택 직후 /api/v1/regions 미호출 확인
    expect(regionsApiCalled).toBe(false);

    // 필수 동의 후 제출
    await page.getByTestId('signup-agree-all').click();
    await page.getByTestId('signup-submit-button').click();

    await expect(page).toHaveURL('/trades/new');
    expect(capturedSignupBody).toEqual({
      basic: {
        name: '김예시',
        email: 'newbie@example.com',
        phone: '01012345678',
      },
      nickname: '꼬물맘',
      region_code: '1168010100',
      region_level: 'DONG',
      terms_agreed: true,
      privacy_agreed: true,
    });
  });

  test('preserves form inputs on duplicate, region invalid, and expired signup ticket errors', async ({
    page,
  }) => {
    await page.route('**/api/v1/auth/exchange', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          data: {
            mode: 'SIGNUP_REQUIRED',
            expires_at: '2026-12-21T12:10:00.000000Z',
            flow: 'MEMBER',
            basic: {
              name: '홍길동',
              email: 'member@example.com',
              phone: '01012345678',
              profile_image_url: null,
            },
            missing_fields: ['nickname', 'region_code', 'region_level'],
            return_to: '/',
          },
          meta: META,
        }),
      });
    });

    let attempt = 0;
    await page.route('**/api/v1/auth/signups/member', async (route) => {
      attempt += 1;
      if (attempt === 1) {
        await route.fulfill({
          status: 409,
          contentType: 'application/json',
          body: JSON.stringify({
            error: {
              code: 'DUPLICATE_ACCOUNT',
              message: '이미 사용 중인 닉네임입니다.',
              fields: [
                { field: 'nickname', code: 'DUPLICATE', message: '이미 사용 중인 닉네임입니다.' },
              ],
              action: 'EDIT_INPUT',
              context: {},
            },
            meta: META,
          }),
        });
        return;
      }

      if (attempt === 2) {
        await route.fulfill({
          status: 400,
          contentType: 'application/json',
          body: JSON.stringify({
            error: {
              code: 'INVALID_INPUT',
              message: '지원하지 않는 활동지역 코드입니다.',
              fields: [
                {
                  field: 'region_code',
                  code: 'INVALID_REGION',
                  message: '활동지역을 다시 선택해 주세요.',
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
            message: '가입 티켓이 만료되었습니다.',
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

    await page.goto('/auth/callback#exchange_code=signup-error-flow');
    await expect(page).toHaveURL('/signup/member');

    await page.locator('input[name="nickname"]').fill('중복닉네임');
    await page.getByTestId('signup-region-search-button').click();
    await page.getByTestId('mock-kakao-yeoksam').click();
    await page.getByTestId('signup-agree-all').click();

    // 1) 중복 오류 -> 입력 유지 + 닉네임 인라인 오류
    await page.getByTestId('signup-submit-button').click();
    await expect(page.getByTestId('signup-nickname-field')).toContainText(
      '이미 사용 중인 닉네임입니다.',
    );
    await expect(page.locator('input[name="nickname"]')).toHaveValue('중복닉네임');
    await expect(page.locator('input[name="region"]')).toHaveValue('서울특별시 강남구 역삼동');

    // 2) 지역 오류 -> 입력 유지 + 지역 인라인 오류
    await page.getByTestId('signup-submit-button').click();
    await expect(page.getByTestId('signup-region-field')).toContainText(
      '활동지역을 다시 선택해 주세요.',
    );
    await expect(page.locator('input[name="nickname"]')).toHaveValue('중복닉네임');

    // 3) 티켓 만료 -> 입력 유지 + 재인증 CTA 표시 (역할 전환 없음)
    await page.getByTestId('signup-submit-button').click();
    await expect(page.getByTestId('signup-error-banner')).toContainText(
      '가입 유효시간이 만료되었어요',
    );
    await expect(page.getByTestId('signup-reauth-button')).toBeVisible();
    await expect(page.locator('input[name="nickname"]')).toHaveValue('중복닉네임');
    await expect(page).toHaveURL('/signup/member');
  });

  test('handles OAuth cancel and allows guest browsing without login', async ({ page }) => {
    await page.route('**/api/v1/me', async (route) => {
      await route.fulfill({
        status: 401,
        contentType: 'application/json',
        body: JSON.stringify({
          error: {
            code: 'UNAUTHORIZED',
            message: '로그인이 필요합니다.',
            fields: [],
            action: 'LOGIN',
            context: {},
          },
          meta: META,
        }),
      });
    });
    await page.route('**/api/v1/categories', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: { items: [] }, meta: META }),
      });
    });
    await page.route('**/api/v1/home**', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ data: HOME_EMPTY_DATA, meta: META }),
      });
    });

    await page.goto('/auth/callback#error=OAUTH_CANCELLED');
    await expect(page).toHaveURL('/login?auth_error=OAUTH_CANCELLED');
    await expect(page.getByTestId('login-error-banner')).toContainText(
      '네이버 로그인이 취소되었어요',
    );

    await page.getByTestId('login-guest-browse-button').click();
    await expect(page).toHaveURL('/');
    await expect(page.getByTestId('home-header-login')).toBeVisible();
  });
});

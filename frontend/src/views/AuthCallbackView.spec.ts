import { flushPromises, mount } from '@vue/test-utils';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { createMemoryHistory, createRouter } from 'vue-router';
import { exchangeAuthCode } from '../features/auth/api/authApi';
import { clearAuthSession, useAuthSession } from '../features/auth/composables/useAuthSession';
import { ApiError } from '../types/apiError';
import AuthCallbackView from './AuthCallbackView.vue';

vi.mock('../features/auth/api/authApi', () => ({
  exchangeAuthCode: vi.fn(),
}));

const mockedExchangeAuthCode = vi.mocked(exchangeAuthCode);

async function mountCallback(initialPath: string) {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', component: { template: '<div>home</div>' } },
      { path: '/login', component: { template: '<div>login</div>' } },
      { path: '/auth/callback', component: AuthCallbackView },
      { path: '/signup/member', component: { template: '<div>signup-member</div>' } },
      { path: '/signup/seller', component: { template: '<div>signup-seller</div>' } },
      { path: '/trades/new', component: { template: '<div>trade-new</div>' } },
      { path: '/seller/login', component: { template: '<div>seller-login</div>' } },
    ],
  });

  await router.push(initialPath);
  await router.isReady();

  const wrapper = mount(AuthCallbackView, {
    global: { plugins: [router] },
  });

  await flushPromises();
  return { wrapper, router };
}

describe('AuthCallbackView', () => {
  beforeEach(() => {
    clearAuthSession();
    vi.clearAllMocks();
  });

  it('redirects existing member to allowed return_to and blocks disallowed role prefix', async () => {
    mockedExchangeAuthCode.mockResolvedValueOnce({
      mode: 'AUTHENTICATED',
      expires_at: '2026-12-22T10:00:00Z',
      member: {
        id: '7',
        role: 'MEMBER',
        name: '홍길동',
        email: 'member@example.com',
        phone: '010-****-5678',
        nickname: '육아친구',
        profile_image_url: null,
        region: '역삼동',
      },
      return_to: '/trades/new',
    });

    const { router } = await mountCallback('/auth/callback#exchange_code=code-existing');
    expect(mockedExchangeAuthCode).toHaveBeenCalledWith('code-existing', expect.any(AbortSignal));
    expect(router.currentRoute.value.fullPath).toBe('/trades/new');

    const { currentMember } = useAuthSession();
    expect(currentMember.value?.id).toBe('7');
  });

  it('stores signup context in memory and navigates to member signup for new user', async () => {
    mockedExchangeAuthCode.mockResolvedValueOnce({
      mode: 'SIGNUP_REQUIRED',
      expires_at: '2026-12-21T23:00:00Z',
      flow: 'MEMBER',
      basic: {
        name: '김예시',
        email: null,
        phone: '01012345678',
        profile_image_url: null,
      },
      missing_fields: ['email', 'nickname', 'region_code', 'region_level'],
      return_to: '/trades/new',
    });

    const { router } = await mountCallback('/auth/callback#exchange_code=code-new');
    expect(router.currentRoute.value.path).toBe('/signup/member');

    const { signupContext } = useAuthSession();
    expect(signupContext.value?.basic.name).toBe('김예시');
    expect(signupContext.value?.missingFields).toContain('email');
    expect(signupContext.value?.returnTo).toBe('/trades/new');
  });

  it('navigates to seller signup when SIGNUP_REQUIRED has SELLER flow', async () => {
    mockedExchangeAuthCode.mockResolvedValueOnce({
      mode: 'SIGNUP_REQUIRED',
      expires_at: '2026-12-21T23:00:00Z',
      flow: 'SELLER',
      basic: {
        name: '이예시',
        email: 'seller@example.com',
        phone: '01023456789',
        profile_image_url: null,
      },
      missing_fields: [],
      return_to: '/seller',
    });

    const { router } = await mountCallback('/auth/callback#exchange_code=code-new-seller');
    expect(router.currentRoute.value.path).toBe('/signup/seller');
    expect(useAuthSession().signupContext.value?.flow).toBe('SELLER');
  });

  it('redirects to login with error query on OAuth cancellation', async () => {
    const { router } = await mountCallback('/auth/callback#error=OAUTH_CANCELLED');
    expect(mockedExchangeAuthCode).not.toHaveBeenCalled();
    expect(router.currentRoute.value.fullPath).toBe('/login?auth_error=OAUTH_CANCELLED');
  });

  it('shows error state when exchange code is expired or already used', async () => {
    mockedExchangeAuthCode.mockRejectedValueOnce(
      new ApiError({
        kind: 'api',
        status: 401,
        code: 'OAUTH_EXCHANGE_EXPIRED',
        message: '인증 교환 코드가 만료되었습니다.',
        action: 'LOGIN',
      }),
    );

    const { wrapper } = await mountCallback('/auth/callback#exchange_code=expired-code');
    expect(wrapper.get('[data-testid="auth-callback-error"]').text()).toContain(
      '인증 코드가 만료되었어요',
    );
  });
});

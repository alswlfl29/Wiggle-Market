import { flushPromises, mount } from '@vue/test-utils';
import { describe, expect, it, vi } from 'vitest';
import { createMemoryHistory, createRouter } from 'vue-router';
import LoginView from './LoginView.vue';

async function mountLoginView(initialPath = '/login', navigateToExternal = vi.fn()) {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'home', component: { template: '<div>home</div>' } },
      { path: '/login', name: 'login', component: LoginView },
      { path: '/seller/login', name: 'seller-login', component: { template: '<div>seller</div>' } },
    ],
  });

  await router.push(initialPath);
  await router.isReady();

  const wrapper = mount(LoginView, {
    props: { navigateToExternal },
    global: { plugins: [router] },
  });

  return { wrapper, router, navigateToExternal };
}

describe('LoginView (A01)', () => {
  it('starts Naver authorize flow with safe internal return_to and ignores unsafe external URLs', async () => {
    const safeSpy = vi.fn();
    const { wrapper } = await mountLoginView('/login?redirect=%2Ftrades%2Fnew', safeSpy);

    await wrapper.get('[data-testid="login-naver-button"]').trigger('click');
    expect(safeSpy).toHaveBeenCalledWith(
      '/api/v1/auth/naver/authorize?flow=MEMBER&return_to=%2Ftrades%2Fnew',
    );

    const unsafeSpy = vi.fn();
    const { wrapper: unsafeWrapper } = await mountLoginView(
      '/login?redirect=https%3A%2F%2Fevil.example',
      unsafeSpy,
    );
    await unsafeWrapper.get('[data-testid="login-naver-button"]').trigger('click');
    expect(unsafeSpy).toHaveBeenCalledWith('/api/v1/auth/naver/authorize?flow=MEMBER');
  });

  it('shows friendly auth error banner and allows browsing as guest', async () => {
    const { wrapper, router } = await mountLoginView('/login?auth_error=OAUTH_CANCELLED');

    const banner = wrapper.get('[data-testid="login-error-banner"]');
    expect(banner.text()).toContain('네이버 로그인이 취소되었어요');

    await wrapper.get('[data-testid="login-guest-browse-button"]').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.path).toBe('/');
  });
});

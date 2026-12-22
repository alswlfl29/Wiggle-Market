import { flushPromises, mount } from '@vue/test-utils';
import { describe, expect, it, vi } from 'vitest';
import { createMemoryHistory, createRouter } from 'vue-router';
import SellerLoginView from './SellerLoginView.vue';

async function mountSellerLogin(initialPath = '/seller/login', navigateToExternal = vi.fn()) {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/login', component: { template: '<div>login</div>' } },
      { path: '/seller/login', component: SellerLoginView },
    ],
  });

  await router.push(initialPath);
  await router.isReady();

  const wrapper = mount(SellerLoginView, {
    props: { navigateToExternal },
    global: { plugins: [router] },
  });

  return { wrapper, router, navigateToExternal };
}

describe('SellerLoginView', () => {
  it('starts Naver OAuth with SELLER flow on login or signup button click', async () => {
    const { wrapper, navigateToExternal } = await mountSellerLogin(
      '/seller/login?redirect=/seller/products',
    );

    await wrapper.get('[data-testid="seller-login-naver-button"]').trigger('click');

    expect(navigateToExternal).toHaveBeenCalledTimes(1);
    expect(navigateToExternal.mock.calls[0]?.[0]).toContain('/auth/naver/authorize?');
    expect(navigateToExternal.mock.calls[0]?.[0]).toContain('flow=SELLER');
    expect(navigateToExternal.mock.calls[0]?.[0]).toContain('return_to=%2Fseller%2Fproducts');
  });

  it('displays auth error banner and navigates to member login', async () => {
    const { wrapper, router } = await mountSellerLogin('/seller/login?auth_error=OAUTH_CANCELLED');

    expect(wrapper.get('[data-testid="seller-login-error-banner"]').text()).toContain(
      '네이버 로그인이 취소되었어요',
    );

    await wrapper.get('[data-testid="seller-login-member-button"]').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.path).toBe('/login');
  });
});

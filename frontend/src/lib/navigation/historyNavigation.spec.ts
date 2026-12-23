import { createMemoryHistory, createRouter } from 'vue-router';
import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  goBack,
  hasInternalBackHistory,
  installHistoryNavigation,
  isAppRouterNavigating,
  isIsolatedBackTargetPath,
  resetOneWayFlowState,
} from './index';
import '../../layouts/navigation';

const Stub = { template: '<div />' };

function createTestRouter() {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'home', component: Stub },
      { path: '/ticketing', name: 'ticketing', component: Stub },
      {
        path: '/ticketing/:id',
        name: 'ticketing-detail',
        component: Stub,
        meta: { backTo: '/ticketing' },
      },
      {
        path: '/ticketing/:id/order',
        name: 'ticketing-order',
        component: Stub,
      },
      { path: '/orders', name: 'orders', component: Stub },
      {
        path: '/orders/:orderId/payment',
        name: 'order-payment',
        component: Stub,
        meta: { backTo: '/orders', oneWayFlow: true },
      },
      {
        path: '/orders/:orderId/payment/success',
        name: 'order-payment-success',
        component: Stub,
        meta: { backTo: '/orders', oneWayFlow: true },
      },
      {
        path: '/auth/callback',
        name: 'auth-callback',
        component: Stub,
        meta: { oneWayFlow: true },
      },
      { path: '/messages', name: 'messages', component: Stub },
      { path: '/trades', name: 'trades', component: Stub },
    ],
  });
  installHistoryNavigation(router);
  return router;
}

describe('historyNavigation (goBack)', () => {
  afterEach(() => {
    resetOneWayFlowState();
    vi.restoreAllMocks();
  });

  it('uses router.back() when browser history state has a previous internal path', async () => {
    const router = createTestRouter();
    await router.push('/ticketing');
    await router.isReady();
    await router.push('/ticketing/10');

    expect(hasInternalBackHistory(router)).toBe(true);
    window.history.replaceState(
      { back: '/ticketing', current: '/ticketing/10' },
      '',
      '/ticketing/10',
    );
    const backSpy = vi.spyOn(router, 'back').mockImplementation(() => {});

    await goBack(router, '/');

    expect(backSpy).toHaveBeenCalledTimes(1);
    window.history.replaceState({}, '', '/');
  });

  it('replaces with fallbackPath (default "/") on direct entry without internal history', async () => {
    const router = createTestRouter();
    await router.push('/ticketing/10');
    await router.isReady();

    expect(hasInternalBackHistory(router)).toBe(false);
    const replaceSpy = vi.spyOn(router, 'replace');

    await goBack(router, '/custom-fallback');
    expect(replaceSpy).toHaveBeenCalledWith('/custom-fallback');
  });

  it('uses route meta.backTo or "/" as default fallbackPath on direct entry', async () => {
    const router = createTestRouter();
    await router.push('/ticketing/10');
    await router.isReady();

    const replaceSpy = vi.spyOn(router, 'replace');
    await goBack(router);
    expect(replaceSpy).toHaveBeenCalledWith('/ticketing');
    expect(router.currentRoute.value.path).toBe('/ticketing');
  });

  it('replaces with fallbackPath instead of returning to an isolated one-way flow route', async () => {
    const router = createTestRouter();
    await router.push('/orders/55/payment/success');
    await router.isReady();
    await router.push('/ticketing/10');

    const backSpy = vi.spyOn(router, 'back');
    const replaceSpy = vi.spyOn(router, 'replace');

    await goBack(router, '/orders');

    expect(backSpy).not.toHaveBeenCalled();
    expect(replaceSpy).toHaveBeenCalledWith('/orders');
    expect(router.currentRoute.value.path).toBe('/orders');
  });

  it('always replaces with fallbackPath when current route is marked oneWayFlow', async () => {
    const router = createTestRouter();
    await router.push('/ticketing/10/order');
    await router.isReady();
    await router.push('/orders/55/payment');

    const backSpy = vi.spyOn(router, 'back');
    const replaceSpy = vi.spyOn(router, 'replace');

    await goBack(router);

    expect(backSpy).not.toHaveBeenCalled();
    expect(replaceSpy).toHaveBeenCalledWith('/orders');
    expect(router.currentRoute.value.path).toBe('/orders');
  });

  it('skips same-path query updates and replaces with previous distinct path', async () => {
    const router = createTestRouter();
    await router.push('/trades');
    await router.isReady();
    await router.push('/messages');
    await router.push('/messages?perspective=AUTHOR');
    await router.push('/messages?perspective=REQUESTER');

    await goBack(router, '/');

    expect(router.currentRoute.value.path).toBe('/trades');
  });

  it('returns to author post list instead of previous page when going back from post conversations (/messages?post_id=...)', async () => {
    const router = createTestRouter();
    await router.push('/trades');
    await router.isReady();
    await router.push('/messages');
    await router.replace('/messages?perspective=AUTHOR');
    await router.push('/messages?perspective=AUTHOR&post_id=101');

    await goBack(router, '/');

    expect(router.currentRoute.value.fullPath).toBe('/messages?perspective=AUTHOR');

    // 판매 목록에서 한 번 더 뒤로가면 이전 페이지(/trades)로 복귀
    await goBack(router, '/');
    expect(router.currentRoute.value.path).toBe('/trades');
  });

  it('falls back to author post list when entering post conversations directly without history', async () => {
    const router = createTestRouter();
    await router.push('/messages?perspective=AUTHOR&post_id=101');
    await router.isReady();

    await goBack(router, '/');

    expect(router.currentRoute.value.fullPath).toBe('/messages?perspective=AUTHOR');
  });

  it('keeps router navigation tracking active until all installHistoryNavigation holders release', async () => {
    const router = createTestRouter();
    const releaseSecondary = installHistoryNavigation(router);
    releaseSecondary();

    let navigatingDuringGuard = false;
    router.beforeEach(() => {
      navigatingDuringGuard = isAppRouterNavigating();
      return true;
    });

    await router.push('/ticketing');
    expect(navigatingDuringGuard).toBe(true);
    expect(isAppRouterNavigating()).toBe(false);
  });

  it('classifies isolated callback and checkout paths accurately', () => {
    expect(isIsolatedBackTargetPath('/auth/callback')).toBe(true);
    expect(isIsolatedBackTargetPath('/oauth/callback?code=123')).toBe(true);
    expect(isIsolatedBackTargetPath('/orders/123/payment/success')).toBe(true);
    expect(isIsolatedBackTargetPath('/orders/123/payment/fail')).toBe(true);
    expect(isIsolatedBackTargetPath('/ticketing/12/order')).toBe(true);
    expect(isIsolatedBackTargetPath('/ticketing/12/order/confirm')).toBe(true);
    expect(isIsolatedBackTargetPath('/orders/123')).toBe(false);
    expect(isIsolatedBackTargetPath('/ticketing/12')).toBe(false);
  });
});

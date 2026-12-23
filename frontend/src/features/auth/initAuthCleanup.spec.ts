import { effectScope, nextTick } from 'vue';
import { createMemoryHistory, createRouter } from 'vue-router';
import { afterEach, beforeEach, expect, it } from 'vitest';
import { clearPrivateCaches, initAuthCleanup } from './initAuthCleanup';
import { clearAuthSession, initAuthChannel, useAuthSession } from './composables/useAuthSession';
import { saveOrderListSnapshot, peekOrderListSnapshot } from '../orders/state/orderListCache';
import { useOrderCheckout } from '../orders/composables/useOrderCheckout';

beforeEach(() => sessionStorage.clear());
afterEach(() => clearAuthSession({ broadcast: false }));

it('clears order memory, shipping drafts, and only app private storage', () => {
  saveOrderListSnapshot({
    filter: 'ALL',
    items: [],
    counts: { all: 0, payment_pending: 0, paid: 0, failed: 0, expired: 0, cancelled: 0 },
    page: 1,
    hasNext: false,
    serverTime: null,
    scrollY: 0,
  });
  const checkout = useOrderCheckout('1', async () => {});
  // Verify a later session cannot retrieve an earlier session shipping address.
  checkout.state.address.recipient_name = '테스트 수령인';
  for (const key of [
    'wm:payment:expected:1',
    'wm:qna-draft:create:1',
    'wm:seller-sale-edit-cache:v1:1',
    'wm:messages:scroll:/messages',
    'wm:order-request:1',
  ])
    sessionStorage.setItem(key, 'private');
  sessionStorage.setItem('unrelated', 'keep');
  clearPrivateCaches();
  expect(peekOrderListSnapshot()).toBeNull();
  expect(checkout.state.address.recipient_name).toBe('');
  expect(checkout.state.uncertain).toBe(false);
  expect(useOrderCheckout('1', async () => {}).state.address.recipient_name).toBe('');
  expect(Object.keys(sessionStorage)).toEqual(['unrelated']);
});

it('storage logout fallback invalidates state without credentials', () => {
  initAuthChannel();
  const auth = useAuthSession();
  const previous = auth.logoutVersion.value;
  window.dispatchEvent(
    new StorageEvent('storage', { key: 'wm:auth-logout', newValue: 'notification' }),
  );
  expect(auth.logoutVersion.value).toBe(previous + 1);
  expect(auth.currentMember.value).toBeNull();
});

it('clears drafts saved by leave hooks, and preserves drafts during ordinary navigation', async () => {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', component: { template: '<div />' } },
      { path: '/login', component: { template: '<div />' } },
    ],
  });
  await router.push('/');
  const scope = effectScope();
  scope.run(() => initAuthCleanup(router));
  router.beforeEach(() => sessionStorage.setItem('wm:qna-draft:create:1', 'private'));
  await router.push('/login');
  expect(sessionStorage.getItem('wm:qna-draft:create:1')).toBe('private');
  clearAuthSession({ broadcast: false });
  await router.push('/');
  expect(sessionStorage.getItem('wm:qna-draft:create:1')).toBeNull();
  scope.stop();
  await nextTick();
});

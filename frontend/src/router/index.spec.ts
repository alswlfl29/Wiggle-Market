import type { RouteLocationNormalized } from 'vue-router';
import { afterEach, describe, expect, it } from 'vitest';
import {
  clearActiveOrderReservation,
  setActiveOrderReservation,
} from '../features/ticketing/store/orderReservationStore';
import {
  markOrderCancelCompleted,
  markOrderFlowTerminated,
  markSaleOrderConsumed,
  resetOneWayFlowState,
} from '../lib/navigation';
import router, { resolveOneWayFlowRedirect, resolveRoleRouteRedirect } from './index';

function route(path: string, hash = ''): RouteLocationNormalized {
  return { path, hash } as RouteLocationNormalized;
}

describe('router scrollBehavior', () => {
  it('scrolls to top when navigating to a different page', () => {
    const scrollBehavior = router.options.scrollBehavior;
    expect(scrollBehavior).toBeTypeOf('function');

    expect(scrollBehavior!(route('/ticketing/881'), route('/'), null)).toEqual({
      top: 0,
      left: 0,
    });
  });

  it('restores savedPosition on browser history navigation', () => {
    const scrollBehavior = router.options.scrollBehavior!;
    const saved = { left: 0, top: 420 };

    expect(scrollBehavior(route('/ticketing'), route('/ticketing/881'), saved)).toEqual(saved);
  });

  it('scrolls to hash target when present', () => {
    const scrollBehavior = router.options.scrollBehavior!;

    expect(scrollBehavior(route('/ticketing/881', '#main-content'), route('/'), null)).toEqual({
      el: '#main-content',
    });
  });

  it('preserves scroll when only query changes on the same path', () => {
    const scrollBehavior = router.options.scrollBehavior!;

    expect(scrollBehavior(route('/ticketing'), route('/ticketing'), null)).toBe(false);
  });
});

describe('resolveRoleRouteRedirect', () => {
  it.each(['/', '/ticketing', '/trades', '/messages', '/my', '/orders'])(
    'redirects SELLER away from member page %s to /seller',
    (path) => {
      expect(resolveRoleRouteRedirect(path, path, 'SELLER')).toBe('/seller');
    },
  );

  it.each([
    '/seller',
    '/seller/orders',
    '/seller/questions',
    '/seller/profile',
    '/seller/products/new',
    '/seller/sales/801/edit',
  ])('allows SELLER on seller page %s', (path) => {
    expect(resolveRoleRouteRedirect(path, path, 'SELLER')).toBeNull();
  });

  it.each([
    '/seller',
    '/seller/orders',
    '/seller/questions',
    '/seller/profile',
    '/seller/products/new',
  ])('redirects MEMBER away from seller page %s to /', (path) => {
    expect(resolveRoleRouteRedirect(path, path, 'MEMBER')).toBe('/');
  });

  it.each(['/', '/ticketing', '/trades', '/messages', '/my', '/orders'])(
    'allows MEMBER on member page %s',
    (path) => {
      expect(resolveRoleRouteRedirect(path, path, 'MEMBER')).toBeNull();
    },
  );

  it('leaves unauthenticated seller route handling to page-level auth guards', () => {
    expect(resolveRoleRouteRedirect('/seller', '/seller?q=test', null)).toBeNull();
  });

  it.each(['/login', '/seller/login', '/auth/callback', '/signup/member', '/signup/seller'])(
    'allows auth route %s regardless of role',
    (path) => {
      expect(resolveRoleRouteRedirect(path, path, 'SELLER')).toBeNull();
      expect(resolveRoleRouteRedirect(path, path, 'MEMBER')).toBeNull();
      expect(resolveRoleRouteRedirect(path, path, null)).toBeNull();
    },
  );
});

describe('resolveOneWayFlowRedirect', () => {
  afterEach(() => {
    resetOneWayFlowState();
    clearActiveOrderReservation();
  });

  it('redirects authenticated MEMBER away from login and auth callback routes with replace', () => {
    expect(
      resolveOneWayFlowRedirect(
        { path: '/login', name: 'login', params: {}, query: { redirect: '/orders' }, hash: '' },
        null,
        { role: 'MEMBER' },
      ),
    ).toEqual({ path: '/orders', replace: true });

    expect(
      resolveOneWayFlowRedirect(
        { path: '/auth/callback', name: 'auth-callback', params: {}, query: {}, hash: '' },
        null,
        { role: 'MEMBER' },
      ),
    ).toEqual({ path: '/', replace: true });

    expect(
      resolveOneWayFlowRedirect(
        { path: '/oauth/callback', name: 'oauth-callback', params: {}, query: {}, hash: '' },
        null,
        { role: 'SELLER' },
      ),
    ).toEqual({ path: '/seller', replace: true });
  });

  it('allows auth callback when a fresh exchange code is present', () => {
    expect(
      resolveOneWayFlowRedirect(
        {
          path: '/auth/callback',
          name: 'auth-callback',
          params: {},
          query: {},
          hash: '#exchange_code=fresh-exchange-code',
        },
        null,
        { role: 'MEMBER' },
      ),
    ).toBeNull();
  });

  it('redirects away from consumed checkout order entry when no active HELD reservation exists', () => {
    markSaleOrderConsumed('801');

    expect(
      resolveOneWayFlowRedirect(
        {
          path: '/ticketing/801/order',
          name: 'ticketing-order',
          params: { id: '801' },
          query: {},
          hash: '',
        },
        null,
        { role: 'MEMBER' },
      ),
    ).toEqual({ path: '/ticketing/801', replace: true });

    // 새 선확보가 생성되면 다시 진입 허용
    setActiveOrderReservation(
      {
        id: '901',
        sale_id: '801',
        quantity: 1,
        state: 'HELD',
        created_at: '2099-01-01T00:00:00Z',
        expires_at: '2099-01-01T00:30:00Z',
      },
      {
        id: '801',
        title: '테스트 상품',
        unit_price: 10000,
        delivery_fee: 0,
        per_member_limit: 2,
        remaining_quantity: 5,
        starts_at: '2099-01-01T00:00:00Z',
        ends_at: '2099-01-01T02:00:00Z',
        dispatch_notice: null,
      },
    );

    expect(
      resolveOneWayFlowRedirect(
        {
          path: '/ticketing/801/order',
          name: 'ticketing-order',
          params: { id: '801' },
          query: {},
          hash: '',
        },
        null,
        { role: 'MEMBER' },
      ),
    ).toBeNull();
  });

  it('redirects away from terminated payment and completed cancel pages during SPA navigation', () => {
    markOrderFlowTerminated('501', 'completed');
    const spaFromDetail = {
      path: '/orders/501',
      name: 'order-detail',
      matched: [{} as RouteLocationNormalized['matched'][number]],
    };
    const spaFromFailCallback = {
      path: '/orders/501/payment/fail',
      name: 'order-payment-fail',
      matched: [{} as RouteLocationNormalized['matched'][number]],
    };

    expect(
      resolveOneWayFlowRedirect(
        {
          path: '/orders/501/payment',
          name: 'order-payment',
          params: { orderId: '501' },
          query: {},
          hash: '',
        },
        spaFromDetail,
        { role: 'MEMBER' },
      ),
    ).toEqual({ path: '/orders/501', replace: true });

    expect(
      resolveOneWayFlowRedirect(
        {
          path: '/orders/501/payment/success',
          name: 'order-payment-success',
          params: { orderId: '501' },
          query: {},
          hash: '',
        },
        spaFromDetail,
        { role: 'MEMBER' },
      ),
    ).toEqual({ path: '/orders/501', replace: true });

    // 초기 직접 진입(matched 없음)은 서버 최신 상태 조회로 판단하므로 리다이렉트하지 않는다
    expect(
      resolveOneWayFlowRedirect(
        {
          path: '/orders/501/payment',
          name: 'order-payment',
          params: { orderId: '501' },
          query: {},
          hash: '',
        },
        null,
        { role: 'MEMBER' },
      ),
    ).toBeNull();

    // 콜백에서 실패 안내로 직행하는 1회성 전환은 허용
    expect(
      resolveOneWayFlowRedirect(
        {
          path: '/orders/501/payment',
          name: 'order-payment',
          params: { orderId: '501' },
          query: { phase: 'failed', reason: 'USER_CANCEL' },
          hash: '',
        },
        spaFromFailCallback,
        { role: 'MEMBER' },
      ),
    ).toBeNull();

    markOrderCancelCompleted('502');
    expect(
      resolveOneWayFlowRedirect(
        {
          path: '/orders/502/cancel',
          name: 'order-cancel',
          params: { orderId: '502' },
          query: {},
          hash: '',
        },
        spaFromDetail,
        { role: 'MEMBER' },
      ),
    ).toEqual({ path: '/orders/502', replace: true });
  });
});

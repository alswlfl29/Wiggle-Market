import type { RouteLocationNormalized } from 'vue-router';
import { describe, expect, it } from 'vitest';
import router, { resolveRoleRouteRedirect } from './index';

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

  it('redirects unauthenticated visitors on seller pages to /seller/login with redirect query', () => {
    expect(resolveRoleRouteRedirect('/seller', '/seller?q=test', null)).toEqual({
      path: '/seller/login',
      query: { redirect: '/seller?q=test' },
    });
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

import type { RouteLocationNormalized } from 'vue-router';
import { describe, expect, it } from 'vitest';
import router from './index';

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

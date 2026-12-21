import { flushPromises, mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { describe, expect, it } from 'vitest';
import UiBottomNavigation, {
  isBottomNavItemActive,
  type UiBottomNavItem,
} from './UiBottomNavigation.vue';
import { APP_BOTTOM_NAV_ITEMS } from '../../layouts/navigation';

const DummyView = { template: '<div>view</div>' };

function createTestRouter() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', component: DummyView },
      { path: '/ticketing', component: DummyView },
      { path: '/ticketing/:id', component: DummyView },
      { path: '/trades', component: DummyView },
      { path: '/messages', component: DummyView },
      { path: '/my', component: DummyView },
      { path: '/orders', component: DummyView },
    ],
  });
}

describe('UiBottomNavigation', () => {
  it('matches active tab across root, nested, and alias paths', () => {
    const home = APP_BOTTOM_NAV_ITEMS[0]!;
    const ticketing = APP_BOTTOM_NAV_ITEMS[1]!;
    const my = APP_BOTTOM_NAV_ITEMS[4]!;

    expect(isBottomNavItemActive(home, '/')).toBe(true);
    expect(isBottomNavItemActive(home, '/ticketing')).toBe(false);
    expect(isBottomNavItemActive(ticketing, '/ticketing')).toBe(true);
    expect(isBottomNavItemActive(ticketing, '/ticketing/42')).toBe(true);
    expect(isBottomNavItemActive(my, '/orders')).toBe(true);
  });

  it('renders 5 primary tabs and updates aria-current on route changes', async () => {
    const router = createTestRouter();
    await router.push('/ticketing/10');
    await router.isReady();

    const wrapper = mount(UiBottomNavigation, {
      props: {
        items: APP_BOTTOM_NAV_ITEMS,
      },
      global: {
        plugins: [router],
      },
    });

    const links = wrapper.findAll('a.wm-bottom-nav__link');
    expect(links).toHaveLength(5);

    const activeLinks = links.filter((link) => link.attributes('aria-current') === 'page');
    expect(activeLinks).toHaveLength(1);
    expect(activeLinks[0]!.attributes('data-nav-key')).toBe('ticketing');

    await router.push('/trades');
    await flushPromises();

    const tradesActive = wrapper.get('a[data-nav-key="trade"]');
    expect(tradesActive.attributes('aria-current')).toBe('page');
    expect(wrapper.get('a[data-nav-key="home"]').attributes('aria-current')).toBeUndefined();
    wrapper.unmount();
  });

  it('displays capped badge count and blocks clicks on disabled items', async () => {
    const router = createTestRouter();
    await router.push('/');
    await router.isReady();

    const items: UiBottomNavItem[] = [
      { key: 'home', label: '홈', to: '/', icon: 'home', exact: true },
      { key: 'messages', label: '쪽지', to: '/messages', icon: 'messages', badgeCount: 120 },
      { key: 'my', label: '마이', to: '/my', icon: 'my', disabled: true },
    ];

    const wrapper = mount(UiBottomNavigation, {
      props: { items },
      global: { plugins: [router] },
    });

    expect(wrapper.get('.wm-bottom-nav__badge').text()).toBe('99+');

    await wrapper.get('a[data-nav-key="my"]').trigger('click');
    expect(wrapper.emitted('select')).toBeUndefined();

    await wrapper.get('a[data-nav-key="messages"]').trigger('click');
    expect(wrapper.emitted('select')).toHaveLength(1);
    wrapper.unmount();
  });
});

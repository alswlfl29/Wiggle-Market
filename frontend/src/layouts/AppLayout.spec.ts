import { flushPromises, mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { describe, expect, it } from 'vitest';
import AppLayout from './AppLayout.vue';
import './navigation';

const PageStub = { template: '<div>페이지 본문</div>' };

function createLayoutRouter() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      {
        path: '/',
        component: PageStub,
        meta: { title: '꼬물장터', topNavAlign: 'left', showBack: false, showBottomNav: true },
      },
      {
        path: '/ticketing',
        component: PageStub,
        meta: { title: '티켓팅', showBack: true, backTo: '/', showBottomNav: true },
      },
      {
        path: '/ticketing/:id',
        component: PageStub,
        meta: {
          title: '상품 상세',
          showBack: true,
          backTo: '/ticketing',
          showBottomNav: false,
          hasStickyAction: true,
        },
      },
      {
        path: '/trades',
        component: PageStub,
        meta: { title: '나눔·중고', showBack: true, showBottomNav: true },
      },
      {
        path: '/messages',
        component: PageStub,
        meta: { title: '쪽지', showBack: true, backTo: '/', showBottomNav: true },
      },
      {
        path: '/my',
        component: PageStub,
        meta: { title: '마이페이지', showBack: true, backTo: '/', showBottomNav: true },
      },
      {
        path: '/seller',
        component: PageStub,
        meta: {
          title: '꼬물장터',
          showTopNav: false,
          showBack: false,
          showBottomNav: true,
          navMode: 'seller',
          navKey: 'seller-products',
        },
      },
      {
        path: '/seller/profile',
        component: PageStub,
        meta: {
          title: '업체 정보',
          showTopNav: true,
          showBack: false,
          showBottomNav: true,
          navMode: 'seller',
          navKey: 'seller-profile',
        },
      },
    ],
  });
}

describe('AppLayout', () => {
  it('syncs header, bottom nav, and main bottom spacing with route meta', async () => {
    const router = createLayoutRouter();
    await router.push('/');
    await router.isReady();

    const wrapper = mount(AppLayout, {
      global: { plugins: [router] },
      slots: {
        default: '<p>홈 본문</p>',
      },
    });

    expect(wrapper.get('a.wm-skip-link').attributes('href')).toBe('#main-content');
    expect(wrapper.get('header').text()).toContain('꼬물장터');
    expect(wrapper.find('[data-testid="bottom-navigation"]').exists()).toBe(true);
    expect(wrapper.get('main').classes()).toContain('wm-app-main--with-bottom-nav');

    await router.push('/ticketing/1');
    await flushPromises();

    expect(wrapper.get('header').text()).toContain('상품 상세');
    expect(wrapper.find('[data-testid="bottom-navigation"]').exists()).toBe(false);
    expect(wrapper.get('main').classes()).toContain('wm-app-main--with-sticky-action');

    await wrapper.get('button[aria-label="뒤로 가기"]').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.path).toBe('/ticketing');
    wrapper.unmount();
  });

  it('applies combined bottom spacing when both bottom nav and sticky action slot are present', async () => {
    const router = createLayoutRouter();
    await router.push('/');
    await router.isReady();

    const wrapper = mount(AppLayout, {
      global: { plugins: [router] },
      slots: {
        default: '<p>본문</p>',
        'sticky-action': '<button type="button">저장</button>',
      },
    });

    expect(wrapper.find('[data-testid="sticky-action-bar"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="bottom-navigation"]').exists()).toBe(true);
    expect(wrapper.get('main').classes()).toContain('wm-app-main--with-both-bars');
    expect(wrapper.get('[data-testid="sticky-action-bar"]').classes()).toContain(
      'wm-sticky-action-bar--above-nav',
    );
    wrapper.unmount();
  });

  it('renders seller bottom navigation items on seller routes', async () => {
    const router = createLayoutRouter();
    await router.push('/seller');
    await router.isReady();

    const wrapper = mount(AppLayout, {
      global: { plugins: [router] },
      slots: {
        default: '<p>판매업체 메인</p>',
      },
    });

    const navLabels = wrapper.findAll('[data-testid="bottom-navigation"] a').map((el) => el.text());
    expect(navLabels).toEqual(['상품', '주문', 'Q&A', '업체 정보']);
    expect(
      wrapper
        .get('[data-testid="bottom-navigation"] a[data-nav-key="seller-products"]')
        .attributes('data-active'),
    ).toBe('true');

    await router.push('/seller/profile');
    await flushPromises();

    expect(
      wrapper
        .get('[data-testid="bottom-navigation"] a[data-nav-key="seller-profile"]')
        .attributes('data-active'),
    ).toBe('true');
    wrapper.unmount();
  });
});

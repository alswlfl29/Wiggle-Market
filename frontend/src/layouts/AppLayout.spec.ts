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
        path: '/trades/:id',
        component: PageStub,
        meta: {
          title: '나눔·중고 상세',
          showBack: true,
          backTo: '/trades',
          preferHistoryBack: true,
          showBottomNav: false,
        },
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
        path: '/my/posts',
        component: PageStub,
        meta: { title: '내 게시글', showBack: true, backTo: '/my', showBottomNav: true },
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
    expect(router.currentRoute.value.path).toBe('/');
    wrapper.unmount();
  });

  it('returns to the actual previous page instead of fixed backTo when history exists', async () => {
    const router = createLayoutRouter();
    await router.push('/my/posts');
    await router.isReady();

    const wrapper = mount(AppLayout, {
      global: { plugins: [router] },
      slots: {
        default: '<p>내 게시글</p>',
      },
    });

    await router.push('/trades/42');
    await flushPromises();
    expect(router.currentRoute.value.path).toBe('/trades/42');

    await wrapper.get('button[aria-label="뒤로 가기"]').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.path).toBe('/my/posts');
    wrapper.unmount();
  });

  it('falls back to route meta backTo when entering a detail page directly without previous history', async () => {
    const router = createLayoutRouter();
    await router.push('/ticketing/1');
    await router.isReady();

    const wrapper = mount(AppLayout, {
      global: { plugins: [router] },
      slots: {
        default: '<p>상품 상세</p>',
      },
    });

    await wrapper.get('button[aria-label="뒤로 가기"]').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.path).toBe('/ticketing');
    wrapper.unmount();
  });

  it('skips same-path query parameter changes and returns to the previous distinct path', async () => {
    const router = createLayoutRouter();
    await router.push('/trades');
    await router.isReady();

    const wrapper = mount(AppLayout, {
      global: { plugins: [router] },
      slots: {
        default: '<p>쪽지 목록</p>',
      },
    });

    await router.push('/messages');
    await router.push('/messages?perspective=AUTHOR');
    await router.push('/messages?perspective=REQUESTER');
    await flushPromises();
    expect(router.currentRoute.value.fullPath).toBe('/messages?perspective=REQUESTER');

    await wrapper.get('button[aria-label="뒤로 가기"]').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.path).toBe('/trades');
    wrapper.unmount();
  });

  it('returns to author message list instead of /my when backing out of a post conversation list', async () => {
    const router = createLayoutRouter();
    await router.push('/my');
    await router.isReady();

    const wrapper = mount(AppLayout, {
      global: { plugins: [router] },
      slots: {
        default: '<p>쪽지</p>',
      },
    });

    await router.push('/messages');
    await router.replace('/messages?perspective=AUTHOR');
    await router.push('/messages?perspective=AUTHOR&post_id=101');
    await flushPromises();

    await wrapper.get('button[aria-label="뒤로 가기"]').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.fullPath).toBe('/messages?perspective=AUTHOR');

    await wrapper.get('button[aria-label="뒤로 가기"]').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.path).toBe('/my');
    wrapper.unmount();
  });

  it('hides top navigation on tab root routes when showTopNav is false and shows it on message post detail query', async () => {
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [
        {
          path: '/messages',
          component: PageStub,
          meta: { title: '쪽지', showTopNav: false, showBack: true, showBottomNav: true },
        },
      ],
    });
    await router.push('/messages');
    await router.isReady();

    const wrapper = mount(AppLayout, {
      global: { plugins: [router] },
      slots: { default: '<p>쪽지</p>' },
    });

    expect(wrapper.find('header').exists()).toBe(false);

    await router.push('/messages?perspective=AUTHOR&post_id=101');
    await flushPromises();
    expect(wrapper.find('header').exists()).toBe(true);
    expect(wrapper.find('button[aria-label="뒤로 가기"]').exists()).toBe(true);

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

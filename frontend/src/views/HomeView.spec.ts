import { flushPromises, mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { HomeCategoryItem, HomeData, HomeViewerProfile } from '../features/home/types';
import { ApiError } from '../types/apiError';
import HomeView from './HomeView.vue';

const fetchHomeMock = vi.fn();
const fetchViewerProfileMock = vi.fn();
const fetchHomeCategoriesMock = vi.fn();

vi.mock('../features/home/api/homeApi', () => ({
  fetchHome: (...args: unknown[]) => fetchHomeMock(...args),
  fetchViewerProfile: (...args: unknown[]) => fetchViewerProfileMock(...args),
  fetchHomeCategories: (...args: unknown[]) => fetchHomeCategoriesMock(...args),
}));

const SERVER_TIME = '2026-12-14T01:00:00.000000Z';

const SAMPLE_CATEGORIES: HomeCategoryItem[] = [
  {
    id: '1',
    code: 'OUTDOOR',
    name: '외출·이동',
    display_order: 1,
    children: [{ id: '101', code: 'STROLLER', name: '유모차', display_order: 1 }],
  },
  { id: '2', code: 'FURNITURE', name: '가구·생활', display_order: 2, children: [] },
  {
    id: '3',
    code: 'TOY',
    name: '장난감·놀이',
    display_order: 3,
    children: [{ id: '301', code: 'BLOCKS', name: '블록·역할놀이', display_order: 1 }],
  },
];

const SAMPLE_HOME: HomeData = {
  today_sales: [
    {
      id: '801',
      product_id: '601',
      title: '아기 블록 기본 세트',
      category_id: '3',
      seller: { id: '20', display_name: '꼬물 장난감 상점' },
      representative_image: {
        id: '501',
        purpose: 'PRODUCT_GALLERY',
        mime_type: 'image/jpeg',
        byte_size: 184320,
        content_url: '/api/v1/files/501/content',
      },
      unit_price: 24000,
      delivery_fee: 3000,
      starts_at: '2026-12-14T00:00:00.000000Z',
      ends_at: '2026-12-14T09:00:00.000000Z',
      display_status: 'ON_SALE',
      remaining_quantity: 28,
    },
  ],
  upcoming_sales: [
    {
      id: '802',
      product_id: '602',
      title: '포근한 겨울, 순면 아기 내의',
      category_id: '2',
      seller: { id: '20', display_name: '꼬물 장난감 상점' },
      representative_image: null,
      unit_price: 19000,
      delivery_fee: 3000,
      starts_at: '2026-12-15T01:00:00.000000Z',
      ends_at: '2026-12-15T09:00:00.000000Z',
      display_status: 'SCHEDULED',
      remaining_quantity: 15,
    },
  ],
  nearby_trades: [
    {
      id: '101',
      title: '깨끗하게 세탁한 아기 내의',
      trade_type: 'SHARE',
      price: 0,
      status: 'AVAILABLE',
      region: { id: '11', code: '1168010100', name: '역삼동', level: 'DONG' },
      category_id: '2',
      representative_image: null,
      created_at: '2026-12-14T00:48:00.000000Z',
    },
    {
      id: '102',
      title: '보관해 둔 유모차 커버',
      trade_type: 'USED',
      price: 8000,
      status: 'AVAILABLE',
      region: { id: '11', code: '1168010100', name: '역삼동', level: 'DONG' },
      category_id: '1',
      representative_image: null,
      created_at: '2026-12-14T00:25:00.000000Z',
    },
  ],
};

function createTestRouter() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'home', component: HomeView },
      { path: '/login', name: 'login', component: { template: '<div>login</div>' } },
      { path: '/ticketing', name: 'ticketing', component: { template: '<div>ticketing</div>' } },
      {
        path: '/ticketing/:id',
        name: 'ticketing-detail',
        component: { template: '<div>sale detail</div>' },
      },
      { path: '/trades', name: 'trades', component: { template: '<div>trades</div>' } },
      {
        path: '/trades/new',
        name: 'trade-create',
        component: { template: '<div>new trade</div>' },
      },
      {
        path: '/trades/:id',
        name: 'trade-detail',
        component: { template: '<div>trade detail</div>' },
      },
      { path: '/messages', name: 'messages', component: { template: '<div>messages</div>' } },
    ],
  });
}

describe('HomeView', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    fetchHomeCategoriesMock.mockResolvedValue(SAMPLE_CATEGORIES);
    fetchViewerProfileMock.mockResolvedValue(null);
    fetchHomeMock.mockResolvedValue({ data: SAMPLE_HOME, serverTime: SERVER_TIME });
  });

  it('renders guest home with API content and redirects protected action to login', async () => {
    const router = createTestRouter();
    await router.push('/');
    await router.isReady();

    const wrapper = mount(HomeView, { global: { plugins: [router] } });
    await flushPromises();

    expect(wrapper.get('[data-testid="home-header-login"]').text()).toBe('로그인');
    expect(wrapper.get('[data-testid="home-trade-region"]').text()).toBe('전체 지역');
    expect(wrapper.text()).toContain('현재 판매 중인 티켓팅');
    expect(wrapper.get('[data-testid="home-today-sales-more"]').attributes('href')).toBe(
      '/ticketing?display_status=ON_SALE',
    );
    const sectionHeadingIds = wrapper.findAll('h2[id]').map((heading) => heading.attributes('id'));
    expect(sectionHeadingIds).toEqual([
      'home-today-sales-heading',
      'home-upcoming-sales-heading',
      'home-nearby-trades-heading',
    ]);
    expect(wrapper.text()).toContain('아기 블록 기본 세트');
    expect(wrapper.text()).toContain('24,000원');
    expect(wrapper.text()).toContain('오늘 18:00까지 판매 중');
    expect(wrapper.text()).toContain('깨끗하게 세탁한 아기 내의');
    expect(wrapper.text()).toContain('무료 나눔');
    expect(wrapper.text()).toContain('포근한 겨울, 순면 아기 내의');

    // 비회원이 물품 등록 클릭 시 로그인 복귀 경로로 이동
    await wrapper.get('[data-testid="home-register-cta"]').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.fullPath).toBe('/login?redirect=%2Ftrades%2Fnew');

    wrapper.unmount();
  });

  it('renders member region and allows direct protected navigation for signed-in member', async () => {
    const member: HomeViewerProfile = {
      id: '7',
      role: 'MEMBER',
      nickname: '육아친구',
      region: '역삼동',
    };
    fetchViewerProfileMock.mockResolvedValue(member);

    const router = createTestRouter();
    await router.push('/');
    await router.isReady();

    const wrapper = mount(HomeView, { global: { plugins: [router] } });
    await flushPromises();

    expect(wrapper.get('[data-testid="home-member-region"]').text()).toBe('역삼동');
    expect(wrapper.get('[data-testid="home-trade-region"]').text()).toBe('역삼동');
    expect(wrapper.find('[data-testid="home-header-login"]').exists()).toBe(false);

    await wrapper.get('[data-testid="home-register-cta"]').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.fullPath).toBe('/trades/new');

    wrapper.unmount();
  });

  it('filters nearby trades by SHARE/USED and reloads home on category chip selection', async () => {
    const router = createTestRouter();
    await router.push('/');
    await router.isReady();

    const wrapper = mount(HomeView, { global: { plugins: [router] } });
    await flushPromises();

    expect(wrapper.findAll('[data-testid="home-trade-card"]')).toHaveLength(2);

    await wrapper.get('[data-testid="home-trade-filter-share"]').trigger('click');
    expect(wrapper.findAll('[data-testid="home-trade-card"]')).toHaveLength(1);
    expect(wrapper.text()).toContain('깨끗하게 세탁한 아기 내의');
    expect(wrapper.text()).not.toContain('보관해 둔 유모차 커버');

    expect(wrapper.find('[data-testid="home-sub-categories"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="home-category-301"]').exists()).toBe(false);

    await wrapper.get('[data-testid="home-category-3"]').trigger('click');
    await flushPromises();
    expect(fetchHomeMock).toHaveBeenLastCalledWith({ categoryId: '3' }, expect.any(AbortSignal));
    expect(wrapper.find('[data-testid="home-sub-categories"]').exists()).toBe(true);

    await wrapper.get('[data-testid="home-category-301"]').trigger('click');
    await flushPromises();
    expect(fetchHomeMock).toHaveBeenLastCalledWith({ categoryId: '301' }, expect.any(AbortSignal));

    await wrapper.get('[data-testid="home-category-all"]').trigger('click');
    await flushPromises();
    expect(wrapper.find('[data-testid="home-sub-categories"]').exists()).toBe(false);

    wrapper.unmount();
  });

  it('renders error state instead of empty home on API failure and recovers on retry', async () => {
    fetchHomeMock
      .mockRejectedValueOnce(
        new ApiError({
          kind: 'api',
          status: 500,
          code: 'INTERNAL_SERVER_ERROR',
          message: '일시적인 서버 오류가 발생했습니다.',
          action: 'RETRY_LATER',
        }),
      )
      .mockResolvedValueOnce({ data: SAMPLE_HOME, serverTime: SERVER_TIME });

    const router = createTestRouter();
    await router.push('/');
    await router.isReady();

    const wrapper = mount(HomeView, { global: { plugins: [router] } });
    await flushPromises();

    expect(wrapper.find('[data-testid="home-error"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="home-empty"]').exists()).toBe(false);
    expect(wrapper.text()).toContain('일시적인 서버 오류가 발생했습니다.');

    await wrapper.get('[data-testid="home-error"] button').trigger('click');
    await flushPromises();

    expect(wrapper.find('[data-testid="home-error"]').exists()).toBe(false);
    expect(wrapper.text()).toContain('아기 블록 기본 세트');

    wrapper.unmount();
  });

  it('renders empty state when all three home sections are empty', async () => {
    fetchHomeMock.mockResolvedValue({
      data: { today_sales: [], upcoming_sales: [], nearby_trades: [] },
      serverTime: SERVER_TIME,
    });

    const router = createTestRouter();
    await router.push('/');
    await router.isReady();

    const wrapper = mount(HomeView, { global: { plugins: [router] } });
    await flushPromises();

    expect(wrapper.find('[data-testid="home-empty"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="home-error"]').exists()).toBe(false);

    wrapper.unmount();
  });
});

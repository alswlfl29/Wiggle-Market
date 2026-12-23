import { flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createMemoryHistory, createRouter } from 'vue-router';
import type { ExplorePageResult } from '../features/explore/api/exploreApi';
import * as exploreApi from '../features/explore/api/exploreApi';
import { saleListCache } from '../features/explore/state/exploreListCache';
import type { ExploreSaleSummary } from '../features/explore/types';
import TicketingListView from './TicketingListView.vue';

function createSale(overrides: Partial<ExploreSaleSummary> = {}): ExploreSaleSummary {
  return {
    id: '801',
    product_id: '601',
    title: '아기 블록 기본 세트',
    category_id: '11',
    seller: { id: '20', display_name: '봄봄키즈' },
    representative_image: null,
    unit_price: 24000,
    delivery_fee: 3000,
    starts_at: '2026-12-14T01:00:00.000000Z',
    ends_at: '2026-12-14T09:00:00.000000Z',
    display_status: 'ON_SALE',
    remaining_quantity: 28,
    ...overrides,
  };
}

function createPage(
  items: ExploreSaleSummary[],
  page = 1,
  hasNext = false,
): ExplorePageResult<ExploreSaleSummary> {
  return {
    data: { items, page, size: 20, has_next: hasNext },
    serverTime: '2026-12-14T02:00:00.000000Z',
  };
}

async function mountTicketingList(initialPath = '/ticketing') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/ticketing', name: 'ticketing', component: TicketingListView },
      {
        path: '/ticketing/:id',
        name: 'ticketing-detail',
        component: { template: '<div>sale-detail</div>' },
      },
    ],
  });
  await router.push(initialPath);
  await router.isReady();

  const wrapper = mount(TicketingListView, {
    global: {
      plugins: [router],
      stubs: { Teleport: true },
    },
  });
  await flushPromises();
  return { wrapper, router };
}

describe('TicketingListView', () => {
  beforeEach(() => {
    saleListCache.clear();
    vi.spyOn(window, 'scrollTo').mockImplementation(() => {});
    vi.spyOn(exploreApi, 'fetchExploreCategories').mockResolvedValue([
      { id: '11', code: 'TOY', name: '장난감', display_order: 1, children: [] },
    ]);
  });

  afterEach(() => {
    vi.restoreAllMocks();
    saleListCache.clear();
  });

  it('never exposes region filter and ignores region_id query params', async () => {
    const fetchSpy = vi
      .spyOn(exploreApi, 'fetchSales')
      .mockResolvedValue(createPage([createSale()]));

    const { wrapper } = await mountTicketingList('/ticketing?region_id=101&display_status=ON_SALE');

    expect(fetchSpy).toHaveBeenCalledTimes(1);
    const passedFilters = fetchSpy.mock.calls[0]![0];
    expect(passedFilters).toEqual({
      q: '',
      categoryId: null,
      displayStatus: 'ON_SALE',
      minPrice: null,
      maxPrice: null,
      sort: 'STARTS_ASC',
    });
    expect('regionId' in passedFilters).toBe(false);

    // 상세 필터 시트에도 지역 선택 영역이 없어야 함
    await wrapper.get('[data-testid="sale-open-filter-sheet"]').trigger('click');
    await flushPromises();
    expect(wrapper.text()).not.toContain('전체 지역');
  });

  it('resets page to 1 when status or sort filter changes', async () => {
    const fetchSpy = vi
      .spyOn(exploreApi, 'fetchSales')
      .mockResolvedValueOnce(createPage([createSale({ id: '801' })], 1, true))
      .mockResolvedValueOnce(createPage([createSale({ id: '802' })], 2, false))
      .mockResolvedValueOnce(
        createPage([createSale({ id: '803', display_status: 'SCHEDULED' })], 1, false),
      );

    const { wrapper, router } = await mountTicketingList();

    await wrapper.get('[data-testid="sale-list-load-more"]').trigger('click');
    await flushPromises();
    expect(fetchSpy.mock.calls[1]![1]).toBe(2);

    await wrapper.get('[data-sale-status-filter="SCHEDULED"]').trigger('click');
    await flushPromises();

    expect(fetchSpy.mock.calls[2]![1]).toBe(1);
    expect(fetchSpy.mock.calls[2]![0].displayStatus).toBe('SCHEDULED');
    expect(fetchSpy.mock.calls[2]![0].sort).toBe('STARTS_ASC');
    expect(router.currentRoute.value.query.display_status).toBe('SCHEDULED');
  });

  it('hides RESTRICTED filter and shows DEFAULT sort only when ALL status filter is selected', async () => {
    const fetchSpy = vi
      .spyOn(exploreApi, 'fetchSales')
      .mockResolvedValue(createPage([createSale()]));

    const { wrapper } = await mountTicketingList('/ticketing');

    // 판매 제한 필터 제거 확인
    expect(wrapper.find('[data-sale-status-filter="RESTRICTED"]').exists()).toBe(false);
    expect(wrapper.text()).not.toContain('판매 제한');

    // 전체 필터에서는 기본순이 노출되고 기본 선택됨
    const defaultSortBtn = wrapper.find('[data-sale-sort="DEFAULT"]');
    expect(defaultSortBtn.exists()).toBe(true);
    expect(defaultSortBtn.attributes('aria-pressed')).toBe('true');
    expect(fetchSpy.mock.calls[0]![0].sort).toBe('DEFAULT');

    // 개별 상태 필터(판매 중)로 전환 시 기본순 숨김 및 시작 빠른순으로 전환
    await wrapper.get('[data-sale-status-filter="ON_SALE"]').trigger('click');
    await flushPromises();

    expect(wrapper.find('[data-sale-sort="DEFAULT"]').exists()).toBe(false);
    expect(wrapper.get('[data-sale-sort="STARTS_ASC"]').attributes('aria-pressed')).toBe('true');
    expect(fetchSpy.mock.calls[1]![0].sort).toBe('STARTS_ASC');

    // 다시 전체 필터로 돌아오면 기본순 재노출 및 기본 선택
    await wrapper.get('[data-sale-status-filter="ALL"]').trigger('click');
    await flushPromises();

    expect(wrapper.find('[data-sale-sort="DEFAULT"]').exists()).toBe(true);
    expect(wrapper.get('[data-sale-sort="DEFAULT"]').attributes('aria-pressed')).toBe('true');
    expect(fetchSpy.mock.calls[2]![0].sort).toBe('DEFAULT');
  });
});

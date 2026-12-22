import { flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createMemoryHistory, createRouter } from 'vue-router';
import type { ExplorePageResult } from '../features/explore/api/exploreApi';
import * as exploreApi from '../features/explore/api/exploreApi';
import { tradeListCache } from '../features/explore/state/exploreListCache';
import type { ExploreTradeSummary } from '../features/explore/types';
import { ApiError } from '../types/apiError';
import TradeListView from './TradeListView.vue';

function createTrade(overrides: Partial<ExploreTradeSummary> = {}): ExploreTradeSummary {
  return {
    id: '101',
    title: '깨끗하게 세탁한 아기 내의',
    trade_type: 'GIVEAWAY',
    price: 0,
    status: 'AVAILABLE',
    region: { id: '301', code: '1168010100', name: '역삼동', level: 'DONG' },
    category_id: '11',
    representative_image: null,
    created_at: '2026-12-14T01:00:00.000000Z',
    ...overrides,
  };
}

function createPage(
  items: ExploreTradeSummary[],
  page = 1,
  hasNext = false,
): ExplorePageResult<ExploreTradeSummary> {
  return {
    data: { items, page, size: 20, has_next: hasNext },
    serverTime: '2026-12-14T02:00:00.000000Z',
  };
}

async function mountTradeList(initialPath = '/trades') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/trades', name: 'trades', component: TradeListView },
      { path: '/trades/:id', name: 'trade-detail', component: { template: '<div>detail</div>' } },
    ],
  });
  await router.push(initialPath);
  await router.isReady();

  const wrapper = mount(TradeListView, {
    global: {
      plugins: [router],
      stubs: { Teleport: true },
    },
  });
  await flushPromises();
  return { wrapper, router };
}

describe('TradeListView', () => {
  beforeEach(() => {
    tradeListCache.clear();
    vi.spyOn(window, 'scrollTo').mockImplementation(() => {});
    vi.spyOn(exploreApi, 'fetchExploreCategories').mockResolvedValue([
      { id: '11', code: 'TOY', name: '장난감', display_order: 1, children: [] },
    ]);
    vi.spyOn(exploreApi, 'fetchExploreRegions').mockResolvedValue([
      { id: '10', code: '1100000000', name: '서울특별시', level: 'SIDO' },
    ]);
  });

  afterEach(() => {
    vi.restoreAllMocks();
    tradeListCache.clear();
  });

  it('distinguishes GIVEAWAY 0 KRW and USED 0 KRW cards clearly', async () => {
    vi.spyOn(exploreApi, 'fetchTradePosts').mockResolvedValue(
      createPage([
        createTrade({ id: '101', title: '아기 내의 나눔', trade_type: 'GIVEAWAY', price: 0 }),
        createTrade({ id: '102', title: '중고 0원 물품', trade_type: 'USED', price: 0 }),
      ]),
    );

    const { wrapper } = await mountTradeList();
    const cards = wrapper.findAll('[data-testid="trade-list-card"]');
    expect(cards).toHaveLength(2);

    expect(cards[0]!.find('[data-testid="trade-type-badge"]').text()).toBe('나눔');
    expect(cards[0]!.find('[data-testid="trade-price"]').text()).toBe('무료 나눔');

    expect(cards[1]!.find('[data-testid="trade-type-badge"]').text()).toBe('중고');
    expect(cards[1]!.find('[data-testid="trade-price"]').text()).toBe('0원');
  });

  it('deduplicates items across pages and preserves existing items on load-more error', async () => {
    const fetchSpy = vi
      .spyOn(exploreApi, 'fetchTradePosts')
      .mockResolvedValueOnce(
        createPage(
          [
            createTrade({ id: '101', title: '첫 번째 물품' }),
            createTrade({ id: '102', title: '두 번째 물품' }),
          ],
          1,
          true,
        ),
      )
      .mockRejectedValueOnce(
        new ApiError({ kind: 'api', status: 500, code: 'SERVER_ERROR', message: '서버 오류' }),
      )
      .mockResolvedValueOnce(
        createPage(
          [
            createTrade({ id: '102', title: '중복 물품' }),
            createTrade({ id: '103', title: '세 번째 물품' }),
          ],
          2,
          false,
        ),
      );

    const { wrapper } = await mountTradeList();
    expect(wrapper.findAll('[data-testid="trade-list-card"]')).toHaveLength(2);

    await wrapper.get('[data-testid="trade-list-load-more"]').trigger('click');
    await flushPromises();

    // 다음 페이지 실패 시 기존 목록이 유지되고 빈 목록으로 오인되지 않음
    expect(wrapper.findAll('[data-testid="trade-list-card"]')).toHaveLength(2);
    expect(wrapper.find('[data-testid="trade-list-empty"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="trade-load-more-error"]').exists()).toBe(true);

    await wrapper.get('[data-testid="trade-load-more-retry"]').trigger('click');
    await flushPromises();

    const cards = wrapper.findAll('[data-testid="trade-list-card"]');
    expect(cards.map((c) => c.attributes('data-trade-id'))).toEqual(['101', '102', '103']);
    expect(fetchSpy).toHaveBeenCalledTimes(3);
  });

  it('ignores stale out-of-order responses when filters change', async () => {
    let resolveSlow!: (value: ExplorePageResult<ExploreTradeSummary>) => void;
    const slowPromise = new Promise<ExplorePageResult<ExploreTradeSummary>>((resolve) => {
      resolveSlow = resolve;
    });

    vi.spyOn(exploreApi, 'fetchTradePosts')
      .mockReturnValueOnce(slowPromise)
      .mockResolvedValueOnce(
        createPage([
          createTrade({ id: '201', title: '중고 필터 결과', trade_type: 'USED', price: 5000 }),
        ]),
      );

    const { wrapper } = await mountTradeList();

    // 첫 응답이 오기 전에 중고 필터로 변경
    await wrapper.get('[data-trade-type-filter="USED"]').trigger('click');
    await flushPromises();

    expect(
      wrapper.findAll('[data-testid="trade-list-card"]').map((c) => c.attributes('data-trade-id')),
    ).toEqual(['201']);

    // 늦게 도착한 이전 요청의 응답이 도착해도 최신 결과를 덮어쓰지 않음
    resolveSlow(createPage([createTrade({ id: '999', title: '늦은 전체 응답' })]));
    await flushPromises();

    expect(
      wrapper.findAll('[data-testid="trade-list-card"]').map((c) => c.attributes('data-trade-id')),
    ).toEqual(['201']);
  });

  it('shows error state instead of empty state on initial fetch failure', async () => {
    vi.spyOn(exploreApi, 'fetchTradePosts').mockRejectedValueOnce(
      new ApiError({
        kind: 'api',
        status: 503,
        code: 'SERVICE_UNAVAILABLE',
        message: '일시적 오류',
      }),
    );

    const { wrapper } = await mountTradeList();

    expect(wrapper.find('[data-testid="trade-list-error"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="trade-list-empty"]').exists()).toBe(false);
  });

  it('restores cached snapshot and scroll position when returning with same filters', async () => {
    const fetchSpy = vi
      .spyOn(exploreApi, 'fetchTradePosts')
      .mockResolvedValueOnce(
        createPage(
          [createTrade({ id: '101', title: '유모차 커버', trade_type: 'USED', price: 8000 })],
          2,
          true,
        ),
      );

    const scrollToSpy = vi.spyOn(window, 'scrollTo').mockImplementation(() => {});
    Object.defineProperty(window, 'scrollY', { value: 420, configurable: true });

    const { wrapper, router } = await mountTradeList('/trades?trade_type=USED');
    expect(fetchSpy).toHaveBeenCalledTimes(1);

    // 상세 진입 (스냅샷 저장)
    await wrapper.get('[data-testid="trade-list-card"] a').trigger('click');
    await router.push('/trades/101');
    wrapper.unmount();

    // 동일 조건으로 복귀 → API 재호출 없이 복원 + 스크롤 복원
    const restored = await mountTradeList('/trades?trade_type=USED');
    expect(fetchSpy).toHaveBeenCalledTimes(1);
    expect(restored.wrapper.findAll('[data-testid="trade-list-card"]')).toHaveLength(1);
    expect(scrollToSpy).toHaveBeenCalledWith({ top: 420, behavior: 'auto' });
  });
});

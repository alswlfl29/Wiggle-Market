import { flushPromises, mount } from '@vue/test-utils';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { createMemoryHistory, createRouter, RouterView } from 'vue-router';
import SellerSalesView from './SellerSalesView.vue';
import SellerSaleEntryView from './SellerSaleEntryView.vue';
import { clearSellerListPosition } from '../features/seller/state/sellerListPosition';
import type { SellerSale, SellerSalePage } from '../features/seller/types';
import { ApiError } from '../types/apiError';
const list = vi.fn();
const context = vi.fn();
vi.mock('../features/seller/api/sellerSaleApi', () => ({
  fetchSellerSales: (...args: unknown[]) => list(...args),
  fetchSellerSaleContext: (...args: unknown[]) => context(...args),
}));
const sale = (id: string): SellerSale => ({
  id,
  product_id: '601',
  category_id: '11',
  title: '같은 상품명',
  seller: { id: '20', display_name: '시연 업체' },
  unit_price: 24000,
  delivery_fee: 3000,
  starts_at: '2026-12-23T00:00:00Z',
  ends_at: '2026-12-24T00:00:00Z',
  display_status: 'ON_SALE',
  remaining_quantity: 2,
  order_counts: { all: 4, paid: 2, payment_pending: 2, failed: 0, expired: 0, cancelled: 0 },
  question_counts: { all: 5, waiting: 2, answered: 3 },
});
const data = (items = [sale('801'), sale('802')]): SellerSalePage => ({
  items,
  page: 1,
  size: 20,
  has_next: false,
  counts: { all: 12, scheduled: 3, on_sale: 4, sold_out: 2, ended: 2, restricted: 1 },
});
const forbidden = (status: number) =>
  new ApiError({
    kind: 'api',
    status,
    code: status === 404 ? 'RESOURCE_NOT_FOUND' : 'FORBIDDEN',
    message: 'no access',
  });
async function screen(path = '/seller') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/seller', component: SellerSalesView },
      { path: '/seller/orders', component: SellerSalesView },
      { path: '/seller/questions', component: SellerSalesView },
      {
        path: '/seller/sales/:saleId/orders',
        name: 'seller-sale-orders',
        component: SellerSaleEntryView,
      },
      {
        path: '/seller/sales/:saleId/questions',
        name: 'seller-sale-questions',
        component: SellerSaleEntryView,
      },
      { path: '/seller/sales/:saleId/edit', component: { template: '<div>상품 수정</div>' } },
      { path: '/seller/login', component: { template: '<div>업체 로그인</div>' } },
      { path: '/', component: { template: '<div>홈</div>' } },
    ],
  });
  await router.push(path);
  await router.isReady();
  const wrapper = mount(RouterView, { global: { plugins: [router] } });
  await flushPromises();
  return { wrapper, router };
}
beforeEach(() => {
  vi.clearAllMocks();
  clearSellerListPosition();
  list.mockResolvedValue(data());
  context.mockResolvedValue({ sale: sale('802'), count: 0 });
  vi.spyOn(window, 'scrollTo').mockImplementation(() => {});
});
describe('seller sale selection', () => {
  it('uses server counts and distinct sale IDs for identical names', async () => {
    const { wrapper, router } = await screen('/seller/orders');
    expect(wrapper.findAll('[data-sale-id]')).toHaveLength(2);
    expect(wrapper.get('[data-status=""]').text()).toContain('12');
    expect(wrapper.text()).toContain('주문 4건');
    await wrapper.get('[data-sale-id="802"] button').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.path).toBe('/seller/sales/802/orders');
    expect(context).toHaveBeenCalledWith('802', 'orders', expect.any(AbortSignal));
    expect(wrapper.text()).toContain('판매글 번호 802');
    expect(wrapper.text()).toContain('주문이 아직 없어요');
    wrapper.unmount();
  });
  it('passes combined filters without adding question buckets or filtering response items locally', async () => {
    const { wrapper } = await screen('/seller/questions?q=801&display_status=ON_SALE');
    await wrapper.get('[data-question-filter="HAS_WAITING"]').trigger('click');
    await flushPromises();
    expect(list).toHaveBeenLastCalledWith(
      expect.objectContaining({
        q: '801',
        display_status: 'ON_SALE',
        question_filter: 'HAS_WAITING',
      }),
      1,
      expect.any(AbortSignal),
    );
    expect(wrapper.findAll('[data-sale-id]')).toHaveLength(2);
    await wrapper.get('[data-question-filter="HAS_ANSWERED"]').trigger('click');
    await flushPromises();
    expect(wrapper.findAll('[data-sale-id]')).toHaveLength(2);
    expect(wrapper.text()).toContain('Q&A 5건 · 답변 대기 2건 · 답변 완료 3건');
    wrapper.unmount();
  });
  it('retains search, period and status when switching tabs and drops question_filter outside Q&A', async () => {
    const { wrapper, router } = await screen(
      '/seller/questions?q=801&from=2026-12-01&to=2026-12-22&display_status=ENDED&question_filter=HAS_WAITING',
    );
    await wrapper.get('nav').findAll('button')[1]!.trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.path).toBe('/seller/orders');
    expect(router.currentRoute.value.query).toEqual({
      q: '801',
      from: '2026-12-01',
      to: '2026-12-22',
      display_status: 'ENDED',
    });
    expect(list).toHaveBeenLastCalledWith(
      expect.objectContaining({ question_filter: 'ALL' }),
      1,
      expect.any(AbortSignal),
    );
    wrapper.unmount();
  });
  it('revalidates data while restoring URL filters and draft after returning from a sale', async () => {
    const { wrapper, router } = await screen('/seller/questions?q=801&question_filter=HAS_WAITING');
    await wrapper.get('input[type="search"]').setValue('미제출 검색어');
    await wrapper.get('[data-sale-id="802"] button').trigger('click');
    await flushPromises();
    router.back();
    await flushPromises();
    expect(router.currentRoute.value.query).toEqual({ q: '801', question_filter: 'HAS_WAITING' });
    expect((wrapper.get('input[type="search"]').element as HTMLInputElement).value).toBe(
      '미제출 검색어',
    );
    expect(list).toHaveBeenCalledTimes(2);
    wrapper.unmount();
  });
  it('shows the edit restriction instead of entering editing for a started sale', async () => {
    const { wrapper, router } = await screen();
    await wrapper.get('[data-sale-id="801"] button').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.path).toBe('/seller');
    expect(document.body.textContent).toContain('판매 시작 전이며 주문이 없는 경우');
    wrapper.unmount();
  });
  it('opens editing only for a scheduled sale without orders', async () => {
    const item = sale('801');
    item.display_status = 'SCHEDULED';
    item.order_counts.all = 0;
    list.mockResolvedValue(data([item]));
    const { wrapper, router } = await screen();
    await wrapper.get('[data-sale-id="801"] button').trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.path).toBe('/seller/sales/801/edit');
    wrapper.unmount();
  });
  it.each([401, 403])(
    'separates HTTP %s from an empty result and removes prior cards',
    async (status) => {
      const { wrapper } = await screen('/seller/orders');
      list.mockRejectedValue(forbidden(status));
      await wrapper.get('[data-status="ENDED"]').trigger('click');
      await flushPromises();
      expect(wrapper.find('[data-sale-id]').exists()).toBe(false);
      expect(wrapper.text()).toContain(
        status === 401 ? '업체 로그인이 필요해요' : '업체 관리 권한이 없어요',
      );
      expect(wrapper.text()).not.toContain('조건에 맞는 판매글이 없어요');
      wrapper.unmount();
    },
  );
  it('renders network errors separately and retries with the same query', async () => {
    list.mockRejectedValueOnce(new Error('offline'));
    const { wrapper } = await screen('/seller/orders?q=802');
    expect(wrapper.text()).toContain('목록을 불러오지 못했어요');
    await wrapper.get('.wm-state-view button').trigger('click');
    await flushPromises();
    expect(list).toHaveBeenLastCalledWith(
      expect.objectContaining({ q: '802' }),
      1,
      expect.any(AbortSignal),
    );
    expect(wrapper.findAll('[data-sale-id]')).toHaveLength(2);
    wrapper.unmount();
  });
  it('displays genuine empty results without fake cards', async () => {
    list.mockResolvedValue(data([]));
    const { wrapper } = await screen();
    expect(wrapper.text()).toContain('조건에 맞는 판매글이 없어요');
    expect(wrapper.find('[data-sale-id]').exists()).toBe(false);
    wrapper.unmount();
  });
  it('does not show the previous sale when another seller ID is rejected', async () => {
    const { wrapper, router } = await screen('/seller/sales/802/questions');
    expect(wrapper.text()).toContain('판매글 번호 802');
    context.mockRejectedValue(forbidden(404));
    await router.push('/seller/sales/999/questions');
    await flushPromises();
    expect(wrapper.text()).toContain('판매글을 확인할 수 없어요');
    expect(wrapper.text()).not.toContain('같은 상품명');
    expect(wrapper.text()).not.toContain('판매글 번호 802');
    wrapper.unmount();
  });
  it('keeps loaded sales on a later-page failure and deduplicates IDs on retry', async () => {
    list.mockResolvedValueOnce({ ...data(), has_next: true });
    const { wrapper } = await screen('/seller/orders');
    list.mockRejectedValueOnce(new Error('offline'));
    await wrapper
      .findAll('button')
      .find((button) => button.text() === '더 보기')!
      .trigger('click');
    await flushPromises();
    expect(wrapper.findAll('[data-sale-id]')).toHaveLength(2);
    expect(wrapper.text()).toContain('추가 판매글을 불러오지 못했어요');
    list.mockResolvedValueOnce({ ...data([sale('802'), sale('803')]), page: 2 });
    await wrapper.get('.seller-sales__more-error button').trigger('click');
    await flushPromises();
    expect(list).toHaveBeenLastCalledWith(expect.anything(), 2, expect.any(AbortSignal));
    expect(wrapper.findAll('[data-sale-id]')).toHaveLength(3);
    wrapper.unmount();
  });
  it('clears old data on an expired session during pagination', async () => {
    list.mockResolvedValueOnce({ ...data(), has_next: true });
    const { wrapper } = await screen('/seller/orders');
    list.mockRejectedValueOnce(forbidden(401));
    await wrapper
      .findAll('button')
      .find((button) => button.text() === '더 보기')!
      .trigger('click');
    await flushPromises();
    expect(wrapper.find('[data-sale-id]').exists()).toBe(false);
    expect(wrapper.text()).toContain('업체 로그인이 필요해요');
    wrapper.unmount();
  });
  it('validates a reversed period without replacing the previous query or results', async () => {
    const { wrapper, router } = await screen('/seller/orders?q=801');
    await wrapper.get('input[aria-label="판매 시작일 이후"]').setValue('2026-12-23');
    await wrapper.get('input[aria-label="판매 시작일 이전"]').setValue('2026-12-22');
    await wrapper.get('form').trigger('submit');
    await flushPromises();
    expect(wrapper.text()).toContain('종료 날짜는 시작 날짜보다 빠를 수 없어요');
    expect(router.currentRoute.value.query).toEqual({ q: '801' });
    expect(list).toHaveBeenCalledTimes(1);
    expect(wrapper.findAll('[data-sale-id]')).toHaveLength(2);
    wrapper.unmount();
  });
  it('discards slow responses from old filters and keeps the newest loading state', async () => {
    let resolveOld!: (result: SellerSalePage) => void;
    list.mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          resolveOld = resolve;
        }),
    );
    const { wrapper } = await screen('/seller/orders');
    await wrapper.get('[data-status="ENDED"]').trigger('click');
    await flushPromises();
    resolveOld(data([sale('999')]));
    await flushPromises();
    expect(wrapper.find('[data-sale-id="999"]').exists()).toBe(false);
    expect(wrapper.findAll('[data-sale-id]')).toHaveLength(2);
    wrapper.unmount();
  });
});

import { flushPromises, mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { clearOrderListSnapshot } from '../features/orders/state/orderListCache';
import type { OrderListPage } from '../features/orders/types';
import { ApiError } from '../types/apiError';
import OrderListView from './OrderListView.vue';

const fetchMyOrdersMock = vi.fn();

vi.mock('../features/orders/api/orderApi', () => ({
  fetchMyOrders: (...args: unknown[]) => fetchMyOrdersMock(...args),
}));

const SERVER_TIME = '2026-12-14T01:10:00.000000Z';

const SAMPLE_PAGE: OrderListPage = {
  items: [
    {
      id: '901',
      order_number: 'TEST-20261214-000901',
      sale_id: '801',
      product_name: '아기 블록 기본 세트',
      quantity: 1,
      unit_price: 24000,
      delivery_fee: 3000,
      total_amount: 27000,
      status: 'PAYMENT_PENDING',
      payment_status: 'APPROVAL_UNKNOWN',
      allocation_state: 'HELD',
      created_at: '2026-12-14T01:00:00.000000Z',
      expires_at: '2026-12-14T01:30:00.000000Z',
      paid_at: null,
      cancelled_at: null,
    },
    {
      id: '902',
      order_number: 'TEST-20261214-000902',
      sale_id: '801',
      product_name: '아기 블록 기본 세트',
      quantity: 1,
      unit_price: 24000,
      delivery_fee: 3000,
      total_amount: 27000,
      status: 'PAID',
      payment_status: 'SUCCEEDED',
      allocation_state: 'SOLD',
      created_at: '2026-12-14T00:50:00.000000Z',
      expires_at: '2026-12-14T01:20:00.000000Z',
      paid_at: '2026-12-14T00:52:00.000000Z',
      cancelled_at: null,
    },
  ],
  page: 1,
  size: 20,
  has_next: false,
  counts: {
    all: 2,
    payment_pending: 1,
    paid: 1,
    failed: 0,
    expired: 0,
    cancelled: 0,
  },
};

async function mountOrderList(initialUrl = '/orders') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/orders', name: 'orders', component: OrderListView },
      { path: '/orders/:orderId', name: 'order-detail', component: { template: '<div />' } },
      { path: '/login', name: 'login', component: { template: '<div />' } },
      { path: '/ticketing', name: 'ticketing', component: { template: '<div />' } },
    ],
  });
  await router.push(initialUrl);
  await router.isReady();

  const wrapper = mount(OrderListView, {
    global: {
      plugins: [router],
    },
  });
  await flushPromises();
  return { wrapper, router };
}

describe('OrderListView', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    clearOrderListSnapshot();
  });

  it('renders order cards with status/process labels and unresolved warning without re-pay CTA', async () => {
    fetchMyOrdersMock.mockResolvedValue({ data: SAMPLE_PAGE, serverTime: SERVER_TIME });

    const { wrapper } = await mountOrderList();

    expect(wrapper.findAll('.wm-order-card')).toHaveLength(2);
    expect(wrapper.text()).toContain('결제 확인 중');
    expect(wrapper.text()).toContain('승인 결과 확인 중');
    expect(wrapper.text()).toContain('결제 결과를 확인하고 있어요. 다시 결제하지 마세요.');
    expect(wrapper.text()).toContain('결제 완료');
    expect(wrapper.text()).toContain('결제 승인 완료');
    expect(wrapper.text()).not.toContain('다시 결제하기');
  });

  it('updates URL query and fetches filtered orders when clicking a filter chip', async () => {
    fetchMyOrdersMock.mockResolvedValue({ data: SAMPLE_PAGE, serverTime: SERVER_TIME });

    const { wrapper, router } = await mountOrderList();

    await wrapper.find('[data-filter-key="PAID"]').trigger('click');
    await flushPromises();

    expect(router.currentRoute.value.query.status).toBe('PAID');
    expect(fetchMyOrdersMock).toHaveBeenLastCalledWith(
      { status: 'PAID', page: 1, size: 20 },
      expect.any(AbortSignal),
    );
  });

  it('distinguishes empty state, 403 forbidden state, and 500 error state', async () => {
    fetchMyOrdersMock.mockResolvedValueOnce({
      data: {
        items: [],
        page: 1,
        size: 20,
        has_next: false,
        counts: { all: 0, payment_pending: 0, paid: 0, failed: 0, expired: 0, cancelled: 0 },
      },
      serverTime: SERVER_TIME,
    });

    const emptyMount = await mountOrderList();
    expect(emptyMount.wrapper.find('[data-testid="order-list-empty"]').exists()).toBe(true);

    fetchMyOrdersMock.mockRejectedValueOnce(
      new ApiError({
        kind: 'api',
        status: 403,
        code: 'FORBIDDEN',
        message: '접근 권한이 없습니다.',
      }),
    );

    const forbiddenMount = await mountOrderList();
    expect(forbiddenMount.wrapper.find('[data-testid="order-list-forbidden"]').exists()).toBe(true);

    fetchMyOrdersMock.mockRejectedValueOnce(
      new ApiError({
        kind: 'api',
        status: 500,
        code: 'INTERNAL_SERVER_ERROR',
        message: '일시적인 오류가 발생했어요.',
      }),
    );

    const errorMount = await mountOrderList();
    expect(errorMount.wrapper.find('[data-testid="order-list-error"]').exists()).toBe(true);
  });
});

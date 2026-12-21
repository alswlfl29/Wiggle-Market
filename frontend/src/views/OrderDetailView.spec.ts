import { flushPromises, mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { OrderDetail } from '../features/orders/types';
import { ApiError } from '../types/apiError';
import OrderDetailView from './OrderDetailView.vue';

const fetchOrderDetailMock = vi.fn();
const recheckOrderPaymentResultMock = vi.fn();

vi.mock('../features/orders/api/orderApi', () => ({
  fetchOrderDetail: (...args: unknown[]) => fetchOrderDetailMock(...args),
  recheckOrderPaymentResult: (...args: unknown[]) => recheckOrderPaymentResultMock(...args),
}));

const SERVER_TIME = '2026-12-14T01:10:00.000000Z';

const PAID_ORDER: OrderDetail = {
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
  created_at: '2026-12-14T01:00:00.000000Z',
  expires_at: '2026-12-14T01:30:00.000000Z',
  paid_at: '2026-12-14T01:02:00.000000Z',
  cancelled_at: null,
  product_snapshot: {
    name: '아기 블록 기본 세트 (스냅샷)',
    model_name: 'BB-01',
    brand: '꼬물토이',
    gallery: [
      {
        id: '501',
        content_url: '/api/v1/files/501/content',
      },
    ],
    notice_fields: [
      { field_key: 'material', label: '재질', value: '합성수지' },
      { field_key: 'country_of_origin', label: '제조국', value: '대한민국' },
    ],
    seller: {
      id: '20',
      display_name: '꼬물 장난감 상점',
      customer_phone: '0212345678',
    },
  },
  dispatch_notice: '결제 완료 후 2영업일 이내 출고합니다.',
  address: {
    recipient_name: '김예시',
    phone: '01012345678',
    postal_code: '06236',
    road_address: '서울특별시 강남구 테헤란로 100',
    detail_address: '101동 1001호',
    delivery_request: '문 앞에 놓아 주세요.',
  },
  latest_operation: {
    id: '1601',
    kind: 'APPROVE',
    origin: 'BUYER',
    status: 'SUCCEEDED',
    created_at: '2026-12-14T01:02:00.000000Z',
    updated_at: '2026-12-14T01:02:00.000000Z',
  },
};

const UNKNOWN_ORDER: OrderDetail = {
  ...PAID_ORDER,
  id: '901',
  order_number: 'TEST-20261214-000901',
  status: 'PAYMENT_PENDING',
  payment_status: 'APPROVAL_UNKNOWN',
  allocation_state: 'HELD',
  paid_at: null,
  latest_operation: {
    id: '1600',
    kind: 'APPROVE',
    origin: 'BUYER',
    status: 'UNKNOWN',
    created_at: '2026-12-14T01:05:00.000000Z',
    updated_at: '2026-12-14T01:05:00.000000Z',
  },
};

async function mountOrderDetail(orderId = '902') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/orders', name: 'orders', component: { template: '<div />' } },
      { path: '/orders/:orderId', name: 'order-detail', component: OrderDetailView },
      { path: '/orders/:orderId/cancel', name: 'order-cancel', component: { template: '<div />' } },
      { path: '/login', name: 'login', component: { template: '<div />' } },
    ],
  });
  await router.push(`/orders/${orderId}`);
  await router.isReady();

  const wrapper = mount(OrderDetailView, {
    global: {
      plugins: [router],
    },
  });
  await flushPromises();
  return { wrapper, router };
}

describe('OrderDetailView', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('renders product snapshot, raw buyer address, and cancel action for PAID/SUCCEEDED', async () => {
    fetchOrderDetailMock.mockResolvedValue({ order: PAID_ORDER, serverTime: SERVER_TIME });

    const { wrapper } = await mountOrderDetail('902');

    expect(wrapper.find('[data-testid="order-status-title"]').text()).toBe('결제 완료');
    expect(wrapper.find('[data-testid="order-snapshot-name"]').text()).toBe(
      '아기 블록 기본 세트 (스냅샷)',
    );
    expect(wrapper.find('[data-testid="order-address-recipient"]').text()).toBe('김예시');
    expect(wrapper.find('[data-testid="order-address-phone"]').text()).toBe('01012345678');
    expect(wrapper.find('[data-testid="order-address-full"]').text()).toContain(
      '[06236] 서울특별시 강남구 테헤란로 100',
    );
    expect(wrapper.find('[data-testid="order-cancel-button"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="order-pay-button"]').exists()).toBe(false);
  });

  it('auto-rechecks unresolved order on revisit, hides pay button, and updates when confirmed', async () => {
    fetchOrderDetailMock.mockResolvedValue({ order: UNKNOWN_ORDER, serverTime: SERVER_TIME });
    recheckOrderPaymentResultMock
      .mockResolvedValueOnce({
        data: {
          order: UNKNOWN_ORDER,
          result: 'CHECK_REQUIRED',
          next_check_after_seconds: 10,
        },
        httpStatus: 202,
        serverTime: SERVER_TIME,
      })
      .mockResolvedValueOnce({
        data: {
          order: { ...PAID_ORDER, id: '901', order_number: 'TEST-20261214-000901' },
          result: 'CONFIRMED',
          next_check_after_seconds: null,
        },
        httpStatus: 200,
        serverTime: SERVER_TIME,
      });

    const { wrapper } = await mountOrderDetail('901');

    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(1);
    expect(wrapper.find('[data-testid="order-unresolved-banner"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="order-next-check-hint"]').text()).toContain('약 10초 후');
    expect(wrapper.find('[data-testid="order-pay-button"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="order-recheck-button"]').exists()).toBe(true);

    await wrapper.find('[data-testid="order-recheck-button"]').trigger('click');
    await flushPromises();

    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(2);
    expect(wrapper.find('[data-testid="order-status-title"]').text()).toBe('결제 완료');
    expect(wrapper.find('[data-testid="order-cancel-button"]').exists()).toBe(true);
  });

  it('keeps unresolved state without marking failed when ORDER-08 returns 503', async () => {
    fetchOrderDetailMock.mockResolvedValue({ order: UNKNOWN_ORDER, serverTime: SERVER_TIME });
    recheckOrderPaymentResultMock.mockRejectedValueOnce(
      new ApiError({
        kind: 'api',
        status: 503,
        code: 'SERVICE_UNAVAILABLE',
        message: '일시적으로 결과를 확인할 수 없습니다.',
      }),
    );

    const { wrapper } = await mountOrderDetail('901');

    expect(wrapper.find('[data-testid="order-status-title"]').text()).toBe('결제 확인 중');
    expect(wrapper.find('[data-testid="order-recheck-error"]').text()).toContain(
      '실패 처리된 것은 아니니',
    );
    expect(wrapper.find('[data-testid="order-pay-button"]').exists()).toBe(false);
  });

  it('distinguishes 404 other-member order (forbidden) from 500 server error', async () => {
    fetchOrderDetailMock.mockRejectedValueOnce(
      new ApiError({
        kind: 'api',
        status: 404,
        code: 'RESOURCE_NOT_FOUND',
        message: '주문을 찾을 수 없습니다.',
      }),
    );

    const notFoundMount = await mountOrderDetail('999');
    expect(notFoundMount.wrapper.find('[data-testid="order-detail-forbidden"]').exists()).toBe(
      true,
    );
    expect(notFoundMount.wrapper.text()).toContain('다른 회원의 주문');

    fetchOrderDetailMock.mockRejectedValueOnce(
      new ApiError({
        kind: 'api',
        status: 500,
        code: 'INTERNAL_SERVER_ERROR',
        message: '서버 오류',
      }),
    );

    const errorMount = await mountOrderDetail('998');
    expect(errorMount.wrapper.find('[data-testid="order-detail-error"]').exists()).toBe(true);
  });
});

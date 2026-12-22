import { flushPromises, mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  clearCancelConfirmedFromDetail,
  markCancelConfirmedFromDetail,
} from '../features/orders/state/cancelFlowStore';
import {
  clearOrderListSnapshot,
  patchCachedOrderSummary,
  peekOrderListSnapshot,
  saveOrderListSnapshot,
} from '../features/orders/state/orderListCache';
import type { OrderDetail } from '../features/orders/types';
import { ApiError } from '../types/apiError';
import OrderCancelView from './OrderCancelView.vue';

const fetchOrderDetailMock = vi.fn();
const cancelOrderMock = vi.fn();
const recheckOrderPaymentResultMock = vi.fn();

vi.mock('../features/orders/api/orderApi', () => ({
  fetchOrderDetail: (...args: unknown[]) => fetchOrderDetailMock(...args),
  cancelOrder: (...args: unknown[]) => cancelOrderMock(...args),
  recheckOrderPaymentResult: (...args: unknown[]) => recheckOrderPaymentResultMock(...args),
}));

const SERVER_TIME = '2026-12-14T01:10:00.000000Z';

function makeOrder(overrides: Partial<OrderDetail> = {}): OrderDetail {
  return {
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
    payment_provider: 'TOSS_TEST',
    allocation_state: 'SOLD',
    created_at: '2026-12-14T01:00:00.000000Z',
    expires_at: '2026-12-14T01:30:00.000000Z',
    paid_at: '2026-12-14T01:02:00.000000Z',
    cancelled_at: null,
    product_snapshot: {
      name: '아기 블록 기본 세트',
      model_name: 'BB-01',
      brand: '꼬물토이',
      gallery: [],
      notice_fields: [],
      seller: {
        id: '20',
        display_name: '꼬물 장난감 상점',
      },
    },
    dispatch_notice: null,
    address: null,
    latest_operation: {
      id: '1601',
      kind: 'APPROVE',
      origin: 'BUYER',
      status: 'SUCCEEDED',
      created_at: '2026-12-14T01:02:00.000000Z',
      updated_at: '2026-12-14T01:02:00.000000Z',
    },
    ...overrides,
  };
}

function makeCancelledOrder(overrides: Partial<OrderDetail> = {}): OrderDetail {
  return makeOrder({
    status: 'CANCELLED',
    payment_status: 'CANCELLED',
    allocation_state: 'RELEASED',
    cancelled_at: '2026-12-14T01:12:00.000000Z',
    cancel_origin: 'BUYER',
    latest_operation: {
      id: '1701',
      kind: 'CANCEL',
      origin: 'BUYER',
      status: 'SUCCEEDED',
      created_at: '2026-12-14T01:12:00.000000Z',
      updated_at: '2026-12-14T01:12:00.000000Z',
    },
    ...overrides,
  });
}

async function mountOrderCancel(orderId = '902') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'home', component: { template: '<div />' } },
      { path: '/orders', name: 'orders', component: { template: '<div />' } },
      { path: '/orders/:orderId', name: 'order-detail', component: { template: '<div />' } },
      { path: '/orders/:orderId/cancel', name: 'order-cancel', component: OrderCancelView },
      { path: '/login', name: 'login', component: { template: '<div />' } },
    ],
  });
  await router.push(`/orders/${orderId}/cancel`);
  await router.isReady();

  const wrapper = mount(OrderCancelView, {
    global: {
      plugins: [router],
      stubs: {
        Teleport: true,
      },
    },
  });
  await flushPromises();
  return { wrapper, router };
}

describe('OrderCancelView', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    clearCancelConfirmedFromDetail();
    clearOrderListSnapshot();
  });

  afterEach(() => {
    vi.useRealTimers();
    clearCancelConfirmedFromDetail();
    clearOrderListSnapshot();
  });

  it('shows C04CONFIRM breakdown on direct entry and transitions to C05 on submit', async () => {
    const paidOrder = makeOrder();
    const cancelledOrder = makeCancelledOrder();

    fetchOrderDetailMock.mockResolvedValue({ order: paidOrder, serverTime: SERVER_TIME });
    cancelOrderMock.mockResolvedValueOnce({
      data: { order: cancelledOrder, result: 'CANCELLED', next_check_after_seconds: null },
      httpStatus: 200,
      serverTime: SERVER_TIME,
    });

    const { wrapper } = await mountOrderCancel('902');

    expect(wrapper.find('[data-testid="order-cancel-confirm"]').exists()).toBe(true);
    expect(wrapper.text()).toContain('24,000원');
    expect(wrapper.text()).toContain('3,000원');
    expect(wrapper.find('[data-testid="cancel-confirm-total-amount"]').text()).toBe('27,000원');
    expect(cancelOrderMock).not.toHaveBeenCalled();

    await wrapper.find('[data-testid="cancel-confirm-submit-button"]').trigger('click');
    await flushPromises();

    expect(cancelOrderMock).toHaveBeenCalledTimes(1);
    expect(cancelOrderMock).toHaveBeenCalledWith('902', expect.any(AbortSignal));
    expect(wrapper.find('[data-testid="order-cancel-completed"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="cancel-completed-badge"]').text()).toBe('취소 완료');
  });

  it('auto-submits cancelOrder once when confirmed from detail and does not re-trigger on revisit', async () => {
    const paidOrder = makeOrder();
    const cancelledOrder = makeCancelledOrder();

    fetchOrderDetailMock.mockResolvedValue({ order: paidOrder, serverTime: SERVER_TIME });
    cancelOrderMock.mockResolvedValueOnce({
      data: { order: cancelledOrder, result: 'CANCELLED', next_check_after_seconds: null },
      httpStatus: 200,
      serverTime: SERVER_TIME,
    });

    markCancelConfirmedFromDetail('902');
    const firstMount = await mountOrderCancel('902');

    expect(cancelOrderMock).toHaveBeenCalledTimes(1);
    expect(firstMount.wrapper.find('[data-testid="order-cancel-completed"]').exists()).toBe(true);
    firstMount.wrapper.unmount();

    const secondMount = await mountOrderCancel('902');
    expect(cancelOrderMock).toHaveBeenCalledTimes(1);
    expect(secondMount.wrapper.find('[data-testid="order-cancel-confirm"]').exists()).toBe(true);
  });

  it('renders zero-amount NO_CHARGE copy in confirm and C05 completed state', async () => {
    const zeroPaid = makeOrder({
      unit_price: 0,
      delivery_fee: 0,
      total_amount: 0,
      payment_provider: 'NO_CHARGE',
    });
    const zeroCancelled = makeCancelledOrder({
      unit_price: 0,
      delivery_fee: 0,
      total_amount: 0,
      payment_provider: 'NO_CHARGE',
    });

    fetchOrderDetailMock.mockResolvedValue({ order: zeroPaid, serverTime: SERVER_TIME });
    cancelOrderMock.mockResolvedValueOnce({
      data: { order: zeroCancelled, result: 'CANCELLED', next_check_after_seconds: null },
      httpStatus: 200,
      serverTime: SERVER_TIME,
    });

    const { wrapper } = await mountOrderCancel('902');

    expect(wrapper.find('[data-testid="cancel-confirm-total-amount"]').text()).toBe(
      '0원 (결제 금액 없음)',
    );

    await wrapper.find('[data-testid="cancel-confirm-submit-button"]').trigger('click');
    await flushPromises();

    expect(wrapper.find('[data-testid="order-cancel-completed"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="cancel-completed-amount"]').text()).toBe('0원 (결제 없음)');
    expect(wrapper.find('[data-testid="cancel-completed-subtitle"]').text()).toContain(
      '0원 주문이 내부 처리로 정상 취소됐습니다',
    );
  });

  it('renders SYSTEM_LATE_APPROVAL badge and description in C05', async () => {
    const lateCancelled = makeCancelledOrder({
      cancel_origin: 'SYSTEM_LATE_APPROVAL',
      latest_operation: {
        id: '1702',
        kind: 'CANCEL',
        origin: 'SYSTEM_LATE_APPROVAL',
        status: 'SUCCEEDED',
        created_at: '2026-12-14T01:35:00.000000Z',
        updated_at: '2026-12-14T01:36:00.000000Z',
      },
    });

    fetchOrderDetailMock.mockResolvedValue({ order: lateCancelled, serverTime: SERVER_TIME });

    const { wrapper } = await mountOrderCancel('902');

    expect(wrapper.find('[data-testid="order-cancel-completed"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="cancel-completed-badge"]').text()).toBe(
      '지연 승인 자동 취소',
    );
    expect(wrapper.find('[data-testid="cancel-completed-subtitle"]').text()).toContain(
      '결제 기한 이후 승인이 확인되어 시스템이 자동으로 전액 취소했어요',
    );
    expect(wrapper.find('[data-testid="cancel-completed-restore"]').text()).toContain(
      '할당된 수량과 회원별 한도가 서버 상태에 맞게 정리됐어요',
    );
  });

  it('shows C06 checking on 202 CHECK_REQUIRED / CANCEL_UNKNOWN and transitions to C05 after ORDER-08 recheck', async () => {
    vi.useFakeTimers();

    const paidOrder = makeOrder();
    const cancelUnknownOrder = makeOrder({
      payment_status: 'CANCEL_UNKNOWN',
      requires_result_check: true,
      latest_operation: {
        id: '1703',
        kind: 'CANCEL',
        origin: 'BUYER',
        status: 'UNKNOWN',
        created_at: '2026-12-14T01:11:00.000000Z',
        updated_at: '2026-12-14T01:11:00.000000Z',
      },
    });
    const cancelledOrder = makeCancelledOrder();

    fetchOrderDetailMock.mockResolvedValue({ order: paidOrder, serverTime: SERVER_TIME });
    cancelOrderMock.mockResolvedValueOnce({
      data: {
        order: cancelUnknownOrder,
        result: 'CHECK_REQUIRED',
        next_check_after_seconds: 5,
      },
      httpStatus: 202,
      serverTime: SERVER_TIME,
    });
    recheckOrderPaymentResultMock.mockResolvedValueOnce({
      data: {
        order: cancelledOrder,
        result: 'CANCELLED',
        next_check_after_seconds: null,
      },
      httpStatus: 200,
      serverTime: SERVER_TIME,
    });

    const { wrapper } = await mountOrderCancel('902');
    await wrapper.find('[data-testid="cancel-confirm-submit-button"]').trigger('click');
    await flushPromises();

    expect(wrapper.find('[data-testid="order-cancel-checking"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="order-cancel-completed"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="cancel-confirm-submit-button"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="cancel-next-check-hint"]').text()).toContain('약 5초 후');

    await vi.advanceTimersByTimeAsync(5000);
    await flushPromises();

    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(1);
    expect(recheckOrderPaymentResultMock).toHaveBeenCalledWith('902', expect.any(AbortSignal));
    expect(wrapper.find('[data-testid="order-cancel-completed"]').exists()).toBe(true);
  });

  it('switches to C06 checking and calls ORDER-08 without duplicate cancelOrder on 5xx/network error', async () => {
    const paidOrder = makeOrder();
    const cancelUnknownOrder = makeOrder({
      payment_status: 'CANCEL_UNKNOWN',
      requires_result_check: true,
    });

    fetchOrderDetailMock.mockResolvedValue({ order: paidOrder, serverTime: SERVER_TIME });
    cancelOrderMock.mockRejectedValueOnce(
      new ApiError({
        kind: 'api',
        status: 503,
        code: 'SERVICE_UNAVAILABLE',
        message: '일시적 오류',
      }),
    );
    recheckOrderPaymentResultMock.mockResolvedValueOnce({
      data: {
        order: cancelUnknownOrder,
        result: 'CHECK_REQUIRED',
        next_check_after_seconds: 10,
      },
      httpStatus: 202,
      serverTime: SERVER_TIME,
    });

    const { wrapper } = await mountOrderCancel('902');
    await wrapper.find('[data-testid="cancel-confirm-submit-button"]').trigger('click');
    await flushPromises();

    expect(cancelOrderMock).toHaveBeenCalledTimes(1);
    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(1);
    expect(wrapper.find('[data-testid="order-cancel-completed"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="order-cancel-checking"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="cancel-checking-box"]').text()).toContain(
      '중복 취소를 막기 위해 최신 주문 상태를 먼저 확인하고 있어요',
    );
  });

  it('shows C06 rejected state with no auto retry and re-calls cancelOrder only after retry dialog confirm', async () => {
    const paidOrder = makeOrder();
    const rejectedOrder = makeOrder({
      status: 'PAID',
      payment_status: 'SUCCEEDED',
      latest_operation: {
        id: '1704',
        kind: 'CANCEL',
        origin: 'BUYER',
        status: 'FAILED',
        error_code: 'PROVIDER_REJECTED',
        created_at: '2026-12-14T01:11:00.000000Z',
        updated_at: '2026-12-14T01:11:00.000000Z',
      },
    });
    const cancelledOrder = makeCancelledOrder();

    fetchOrderDetailMock.mockResolvedValue({ order: paidOrder, serverTime: SERVER_TIME });
    cancelOrderMock
      .mockResolvedValueOnce({
        data: {
          order: rejectedOrder,
          result: 'CONFIRMED',
          next_check_after_seconds: null,
        },
        httpStatus: 200,
        serverTime: SERVER_TIME,
      })
      .mockResolvedValueOnce({
        data: {
          order: cancelledOrder,
          result: 'CANCELLED',
          next_check_after_seconds: null,
        },
        httpStatus: 200,
        serverTime: SERVER_TIME,
      });

    const { wrapper } = await mountOrderCancel('902');
    await wrapper.find('[data-testid="cancel-confirm-submit-button"]').trigger('click');
    await flushPromises();

    expect(cancelOrderMock).toHaveBeenCalledTimes(1);
    expect(wrapper.find('[data-testid="order-cancel-rejected"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="cancel-rejected-message"]').text()).toContain(
      '기존 결제 상태가 유지됩니다',
    );
    expect(wrapper.find('[data-testid="cancel-rejected-box"]').text()).toContain(
      'PROVIDER_REJECTED',
    );

    await wrapper.find('[data-testid="cancel-retry-button"]').trigger('click');
    await flushPromises();

    expect(cancelOrderMock).toHaveBeenCalledTimes(1);
    expect(wrapper.text()).toContain('이 주문을 다시 취소할까요?');

    const dialogConfirmButton = wrapper
      .findAll('.wm-dialog__actions button')
      .find((btn) => btn.text().trim() === '전체 취소');
    expect(dialogConfirmButton).toBeTruthy();
    await dialogConfirmButton!.trigger('click');
    await flushPromises();

    expect(cancelOrderMock).toHaveBeenCalledTimes(2);
    expect(wrapper.find('[data-testid="order-cancel-completed"]').exists()).toBe(true);
  });

  it('blocks duplicate cancelOrder calls while request is pending', async () => {
    const paidOrder = makeOrder();
    const cancelledOrder = makeCancelledOrder();
    let resolveCancel!: (value: unknown) => void;

    fetchOrderDetailMock.mockResolvedValue({ order: paidOrder, serverTime: SERVER_TIME });
    cancelOrderMock.mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          resolveCancel = resolve;
        }),
    );

    const { wrapper } = await mountOrderCancel('902');
    const submitButton = wrapper.find('[data-testid="cancel-confirm-submit-button"]');

    await submitButton.trigger('click');
    await submitButton.trigger('click');
    await submitButton.trigger('click');

    expect(cancelOrderMock).toHaveBeenCalledTimes(1);
    expect(wrapper.find('[data-testid="order-cancel-submitting"]').exists()).toBe(true);

    resolveCancel({
      data: { order: cancelledOrder, result: 'CANCELLED', next_check_after_seconds: null },
      httpStatus: 200,
      serverTime: SERVER_TIME,
    });
    await flushPromises();

    expect(wrapper.find('[data-testid="order-cancel-completed"]').exists()).toBe(true);
  });

  it('preserves C05 CANCELLED state and list cache even if a stale PAID/SUCCEEDED response arrives', async () => {
    const paidOrder = makeOrder();
    const cancelledOrder = makeCancelledOrder();

    saveOrderListSnapshot({
      filter: 'ALL',
      items: [paidOrder],
      counts: { all: 1, payment_pending: 0, paid: 1, failed: 0, expired: 0, cancelled: 0 },
      page: 1,
      hasNext: false,
      serverTime: SERVER_TIME,
      scrollY: 0,
    });

    fetchOrderDetailMock.mockResolvedValue({ order: paidOrder, serverTime: SERVER_TIME });
    cancelOrderMock.mockResolvedValueOnce({
      data: { order: cancelledOrder, result: 'CANCELLED', next_check_after_seconds: null },
      httpStatus: 200,
      serverTime: SERVER_TIME,
    });

    const { wrapper } = await mountOrderCancel('902');
    await wrapper.find('[data-testid="cancel-confirm-submit-button"]').trigger('click');
    await flushPromises();

    expect(wrapper.find('[data-testid="order-cancel-completed"]').exists()).toBe(true);
    patchCachedOrderSummary(paidOrder);

    const snapshot = peekOrderListSnapshot();
    expect(snapshot?.items[0]?.status).toBe('CANCELLED');
    expect(snapshot?.counts.cancelled).toBe(1);
    expect(snapshot?.counts.paid).toBe(0);
    expect(wrapper.find('[data-testid="order-cancel-completed"]').exists()).toBe(true);
  });

  it('handles 401/403/404 errors and stops polling on unmount', async () => {
    fetchOrderDetailMock.mockRejectedValueOnce(
      new ApiError({
        kind: 'api',
        status: 401,
        code: 'UNAUTHENTICATED',
        message: '인증이 필요합니다.',
      }),
    );
    const mount401 = await mountOrderCancel('902');
    expect(mount401.wrapper.find('[data-testid="order-cancel-forbidden"]').exists()).toBe(true);
    expect(mount401.wrapper.text()).toContain('로그인이 필요해요');
    mount401.wrapper.unmount();

    fetchOrderDetailMock.mockRejectedValueOnce(
      new ApiError({
        kind: 'api',
        status: 403,
        code: 'FORBIDDEN',
        message: '접근 권한이 없습니다.',
      }),
    );
    const mount403 = await mountOrderCancel('902');
    expect(mount403.wrapper.find('[data-testid="order-cancel-forbidden"]').exists()).toBe(true);
    expect(mount403.wrapper.text()).toContain('이 주문을 취소할 수 없어요');
    mount403.wrapper.unmount();

    fetchOrderDetailMock.mockRejectedValueOnce(
      new ApiError({
        kind: 'api',
        status: 404,
        code: 'RESOURCE_NOT_FOUND',
        message: '주문을 찾을 수 없습니다.',
      }),
    );
    const mount404 = await mountOrderCancel('999');
    expect(mount404.wrapper.find('[data-testid="order-cancel-forbidden"]').exists()).toBe(true);
    expect(mount404.wrapper.text()).toContain('주문을 찾지 못했어요');
    mount404.wrapper.unmount();

    vi.useFakeTimers();
    const cancelUnknownOrder = makeOrder({
      payment_status: 'CANCEL_UNKNOWN',
      requires_result_check: true,
    });
    fetchOrderDetailMock.mockResolvedValueOnce({
      order: cancelUnknownOrder,
      serverTime: SERVER_TIME,
    });
    recheckOrderPaymentResultMock.mockResolvedValueOnce({
      data: {
        order: cancelUnknownOrder,
        result: 'CHECK_REQUIRED',
        next_check_after_seconds: 5,
      },
      httpStatus: 202,
      serverTime: SERVER_TIME,
    });

    const mountPolling = await mountOrderCancel('902');
    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(1);

    mountPolling.wrapper.unmount();
    await vi.advanceTimersByTimeAsync(10000);
    await flushPromises();

    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(1);
  });
});

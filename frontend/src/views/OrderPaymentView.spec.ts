import { flushPromises, mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { OrderDetail, PaymentSession } from '../features/orders/types';
import { ApiError } from '../types/apiError';
import OrderPaymentView from './OrderPaymentView.vue';

const fetchOrderByRequestIdMock = vi.fn();
const fetchOrderDetailMock = vi.fn();
const fetchPaymentSessionMock = vi.fn();
const recheckOrderPaymentResultMock = vi.fn();
const reportOrderPaymentInterruptionMock = vi.fn();
const requestTossTestCardPaymentMock = vi.fn();

vi.mock('../features/orders/api/orderApi', () => ({
  fetchOrderByRequestId: (...args: unknown[]) => fetchOrderByRequestIdMock(...args),
  fetchOrderDetail: (...args: unknown[]) => fetchOrderDetailMock(...args),
  fetchPaymentSession: (...args: unknown[]) => fetchPaymentSessionMock(...args),
  recheckOrderPaymentResult: (...args: unknown[]) => recheckOrderPaymentResultMock(...args),
  reportOrderPaymentInterruption: (...args: unknown[]) =>
    reportOrderPaymentInterruptionMock(...args),
}));

vi.mock('../features/orders/utils/tossPaymentsSdk', async () => {
  const actual = await vi.importActual<typeof import('../features/orders/utils/tossPaymentsSdk')>(
    '../features/orders/utils/tossPaymentsSdk',
  );
  return {
    ...actual,
    requestTossTestCardPayment: (...args: unknown[]) => requestTossTestCardPaymentMock(...args),
  };
});

const SERVER_TIME = '2026-12-14T01:10:00.000000Z';
const EXPIRES_AT = '2026-12-14T01:30:00.000000Z';

const READY_ORDER: OrderDetail = {
  id: '902',
  order_number: 'TEST-20261214-000902',
  sale_id: '801',
  product_name: '아기 블록 기본 세트',
  quantity: 1,
  unit_price: 24000,
  delivery_fee: 3000,
  total_amount: 27000,
  status: 'PAYMENT_PENDING',
  payment_status: 'READY',
  payment_provider: 'TOSS_TEST',
  allocation_state: 'HELD',
  created_at: '2026-12-14T01:00:00.000000Z',
  expires_at: EXPIRES_AT,
  paid_at: null,
  cancelled_at: null,
  product_snapshot: null,
  dispatch_notice: null,
  address: null,
  latest_operation: null,
};

const PAYMENT_SESSION: PaymentSession = {
  order_id: '902',
  order_number: 'TEST-20261214-000902',
  order_name: '아기 블록 기본 세트',
  amount: 27000,
  currency: 'KRW',
  provider: 'TOSS_TEST',
  success_path: '/orders/902/payment/success',
  fail_path: '/orders/902/payment/fail',
  expires_at: EXPIRES_AT,
};

async function mountOrderPayment(path = '/orders/902/payment') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'home', component: { template: '<div />' } },
      { path: '/orders', name: 'orders', component: { template: '<div />' } },
      { path: '/orders/:orderId/payment', name: 'order-payment', component: OrderPaymentView },
      { path: '/orders/:orderId', name: 'order-detail', component: { template: '<div />' } },
      { path: '/ticketing/:id', name: 'ticketing-detail', component: { template: '<div />' } },
      { path: '/login', name: 'login', component: { template: '<div />' } },
    ],
  });
  await router.push(path);
  await router.isReady();

  const wrapper = mount(OrderPaymentView, {
    global: {
      plugins: [router],
    },
  });
  await flushPromises();
  return { wrapper, router };
}

describe('OrderPaymentView', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    sessionStorage.clear();
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('loads payment-session for positive PAYMENT_PENDING/READY order and passes session to Toss SDK', async () => {
    fetchOrderDetailMock.mockResolvedValue({ order: READY_ORDER, serverTime: SERVER_TIME });
    fetchPaymentSessionMock.mockResolvedValue({
      session: PAYMENT_SESSION,
      serverTime: SERVER_TIME,
    });
    requestTossTestCardPaymentMock.mockResolvedValue(undefined);

    const { wrapper } = await mountOrderPayment('/orders/902/payment');

    expect(fetchPaymentSessionMock).toHaveBeenCalledWith('902', expect.any(AbortSignal));
    expect(wrapper.find('[data-testid="payment-ready-card"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="payment-total-amount"]').text()).toBe('27,000원');
    expect(wrapper.find('[data-testid="payment-countdown"]').text()).toContain('20:00');

    await wrapper.find('[data-testid="toss-pay-button"]').trigger('click');
    await flushPromises();

    expect(requestTossTestCardPaymentMock).toHaveBeenCalledTimes(1);
    expect(requestTossTestCardPaymentMock).toHaveBeenCalledWith(PAYMENT_SESSION);
  });

  it('calls ORDER-07 on USER_CANCEL SDK error and renders C02 failed card when server returns FAILED', async () => {
    fetchOrderDetailMock.mockResolvedValue({ order: READY_ORDER, serverTime: SERVER_TIME });
    fetchPaymentSessionMock.mockResolvedValue({
      session: PAYMENT_SESSION,
      serverTime: SERVER_TIME,
    });
    requestTossTestCardPaymentMock.mockRejectedValueOnce({ code: 'USER_CANCEL' });
    reportOrderPaymentInterruptionMock.mockResolvedValueOnce({
      data: {
        order: {
          ...READY_ORDER,
          status: 'FAILED',
          payment_status: 'FAILED',
          allocation_state: 'RELEASED',
        },
        result: 'FAILED',
        next_check_after_seconds: null,
      },
      httpStatus: 200,
      serverTime: SERVER_TIME,
    });

    const { wrapper } = await mountOrderPayment('/orders/902/payment');

    await wrapper.find('[data-testid="toss-pay-button"]').trigger('click');
    await flushPromises();

    expect(reportOrderPaymentInterruptionMock).toHaveBeenCalledWith('902', {
      provider_code: 'USER_CANCEL',
    });
    expect(wrapper.find('[data-testid="payment-failed-card"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="payment-failure-subtitle"]').text()).toContain(
      '결제창을 닫아 결제가 중단됐어요',
    );
  });

  it('renders C01 checking card when ORDER-07 returns CHECK_REQUIRED (202) after USER_CANCEL', async () => {
    fetchOrderDetailMock.mockResolvedValue({ order: READY_ORDER, serverTime: SERVER_TIME });
    fetchPaymentSessionMock.mockResolvedValue({
      session: PAYMENT_SESSION,
      serverTime: SERVER_TIME,
    });
    requestTossTestCardPaymentMock.mockRejectedValueOnce({ code: 'USER_CANCEL' });
    reportOrderPaymentInterruptionMock.mockResolvedValueOnce({
      data: {
        order: {
          ...READY_ORDER,
          payment_status: 'APPROVAL_UNKNOWN',
          requires_result_check: true,
        },
        result: 'CHECK_REQUIRED',
        next_check_after_seconds: 5,
      },
      httpStatus: 202,
      serverTime: SERVER_TIME,
    });

    const { wrapper } = await mountOrderPayment('/orders/902/payment');

    await wrapper.find('[data-testid="toss-pay-button"]').trigger('click');
    await flushPromises();

    expect(reportOrderPaymentInterruptionMock).toHaveBeenCalledWith('902', {
      provider_code: 'USER_CANCEL',
    });
    expect(wrapper.find('[data-testid="payment-checking-card"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="toss-pay-button"]').exists()).toBe(false);
  });

  it('renders internal completion without calling payment-session or SDK for zero-amount NO_CHARGE order', async () => {
    const zeroOrder: OrderDetail = {
      ...READY_ORDER,
      unit_price: 0,
      delivery_fee: 0,
      total_amount: 0,
      status: 'PAID',
      payment_status: 'SUCCEEDED',
      payment_provider: 'NO_CHARGE',
      allocation_state: 'SOLD',
      paid_at: SERVER_TIME,
    };
    fetchOrderDetailMock.mockResolvedValue({ order: zeroOrder, serverTime: SERVER_TIME });

    const { wrapper } = await mountOrderPayment('/orders/902/payment');

    expect(fetchPaymentSessionMock).not.toHaveBeenCalled();
    expect(requestTossTestCardPaymentMock).not.toHaveBeenCalled();
    expect(wrapper.find('[data-testid="payment-completed-card"]').exists()).toBe(true);
    expect(wrapper.text()).toContain('0원 주문이 완료됐어요');
  });

  it('hides pay button, shows C01 checking card, and calls ORDER-08 on APPROVAL_UNKNOWN or 409 PAYMENT_IN_PROGRESS', async () => {
    const unknownOrder: OrderDetail = {
      ...READY_ORDER,
      payment_status: 'APPROVAL_UNKNOWN',
      requires_result_check: true,
    };
    fetchOrderDetailMock.mockResolvedValueOnce({ order: unknownOrder, serverTime: SERVER_TIME });

    const unknownMount = await mountOrderPayment('/orders/902/payment');
    expect(fetchPaymentSessionMock).not.toHaveBeenCalled();
    expect(unknownMount.wrapper.find('[data-testid="toss-pay-button"]').exists()).toBe(false);
    expect(unknownMount.wrapper.find('[data-testid="payment-checking-card"]').exists()).toBe(true);

    fetchOrderDetailMock.mockResolvedValueOnce({ order: READY_ORDER, serverTime: SERVER_TIME });
    fetchPaymentSessionMock.mockRejectedValueOnce(
      new ApiError({
        kind: 'api',
        status: 409,
        code: 'PAYMENT_IN_PROGRESS',
        message: '결제 확인 중입니다.',
      }),
    );
    recheckOrderPaymentResultMock.mockResolvedValueOnce({
      data: {
        order: {
          ...READY_ORDER,
          status: 'PAID',
          payment_status: 'SUCCEEDED',
          allocation_state: 'SOLD',
          paid_at: SERVER_TIME,
        },
        result: 'CONFIRMED',
        next_check_after_seconds: null,
      },
      httpStatus: 200,
      serverTime: SERVER_TIME,
    });

    const conflictMount = await mountOrderPayment('/orders/902/payment');
    expect(conflictMount.wrapper.find('[data-testid="toss-pay-button"]').exists()).toBe(false);
    expect(conflictMount.wrapper.find('[data-testid="payment-checking-card"]').exists()).toBe(true);

    await conflictMount.wrapper.find('[data-testid="recheck-payment-button"]').trigger('click');
    await flushPromises();

    expect(recheckOrderPaymentResultMock).toHaveBeenCalledWith('902', expect.any(AbortSignal));
    expect(conflictMount.wrapper.find('[data-testid="payment-completed-card"]').exists()).toBe(
      true,
    );
  });

  it('recovers valid order path via ORDER-02 using wm:payment:last-request-id when orderId is invalid', async () => {
    const requestUuid = '11111111-1111-4111-8111-111111111111';
    sessionStorage.setItem('wm:payment:last-request-id', requestUuid);

    fetchOrderByRequestIdMock.mockResolvedValueOnce({
      order: READY_ORDER,
      result: 'READY',
      next_check_after_seconds: null,
    });
    fetchOrderDetailMock.mockResolvedValue({ order: READY_ORDER, serverTime: SERVER_TIME });
    fetchPaymentSessionMock.mockResolvedValue({
      session: PAYMENT_SESSION,
      serverTime: SERVER_TIME,
    });

    const { wrapper, router } = await mountOrderPayment('/orders/invalid-id/payment');

    expect(fetchOrderByRequestIdMock).toHaveBeenCalledWith(requestUuid);
    expect(router.currentRoute.value.fullPath).toBe('/orders/902/payment');
    expect(wrapper.find('[data-testid="payment-ready-card"]').exists()).toBe(true);
  });
});

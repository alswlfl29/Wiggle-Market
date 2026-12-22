import { flushPromises, mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { OrderDetail } from '../features/orders/types';
import { ApiError } from '../types/apiError';
import OrderPaymentCallbackView from './OrderPaymentCallbackView.vue';

const confirmOrderPaymentMock = vi.fn();
const fetchOrderByRequestIdMock = vi.fn();
const reportOrderPaymentInterruptionMock = vi.fn();

vi.mock('../features/orders/api/orderApi', () => ({
  confirmOrderPayment: (...args: unknown[]) => confirmOrderPaymentMock(...args),
  fetchOrderByRequestId: (...args: unknown[]) => fetchOrderByRequestIdMock(...args),
  reportOrderPaymentInterruption: (...args: unknown[]) =>
    reportOrderPaymentInterruptionMock(...args),
}));

const SERVER_TIME = '2026-12-14T01:10:00.000000Z';

const BASE_ORDER: OrderDetail = {
  id: '902',
  order_number: 'TEST-902',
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
  expires_at: '2026-12-14T01:30:00.000000Z',
  paid_at: null,
  cancelled_at: null,
  product_snapshot: null,
  dispatch_notice: null,
  address: null,
  latest_operation: null,
};

const PAID_ORDER: OrderDetail = {
  ...BASE_ORDER,
  status: 'PAID',
  payment_status: 'SUCCEEDED',
  allocation_state: 'SOLD',
  paid_at: SERVER_TIME,
};

async function mountCallback(path: string) {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'home', component: { template: '<div />' } },
      { path: '/orders', name: 'orders', component: { template: '<div />' } },
      {
        path: '/orders/payment/success',
        name: 'order-payment-success-recover',
        component: OrderPaymentCallbackView,
      },
      {
        path: '/orders/payment/fail',
        name: 'order-payment-fail-recover',
        component: OrderPaymentCallbackView,
      },
      {
        path: '/orders/:orderId/payment',
        name: 'order-payment',
        component: { template: '<div />' },
      },
      {
        path: '/orders/:orderId/payment/success',
        name: 'order-payment-success',
        component: OrderPaymentCallbackView,
      },
      {
        path: '/orders/:orderId/payment/fail',
        name: 'order-payment-fail',
        component: OrderPaymentCallbackView,
      },
      { path: '/orders/:orderId', name: 'order-detail', component: { template: '<div />' } },
      { path: '/login', name: 'login', component: { template: '<div />' } },
    ],
  });
  await router.push(path);
  await router.isReady();

  const wrapper = mount(OrderPaymentCallbackView, {
    global: {
      plugins: [router],
    },
  });
  await flushPromises();
  return { wrapper, router };
}

describe('OrderPaymentCallbackView', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    sessionStorage.clear();
  });

  it('calls ORDER-06 on success callback and renders completion only when server returns CONFIRMED', async () => {
    confirmOrderPaymentMock.mockResolvedValueOnce({
      data: {
        order: PAID_ORDER,
        result: 'CONFIRMED',
        next_check_after_seconds: null,
      },
      httpStatus: 200,
      serverTime: SERVER_TIME,
    });

    const { wrapper } = await mountCallback(
      '/orders/902/payment/success?paymentKey=pk_1&orderId=TEST-902&amount=27000',
    );

    expect(confirmOrderPaymentMock).toHaveBeenCalledWith(
      '902',
      {
        order_number: 'TEST-902',
        payment_key: 'pk_1',
        amount: 27000,
      },
      expect.any(AbortSignal),
    );
    expect(wrapper.find('[data-testid="payment-callback-completed"]').exists()).toBe(true);
  });

  it('redirects to C01 checking phase when ORDER-06 returns 202 CHECK_REQUIRED', async () => {
    confirmOrderPaymentMock.mockResolvedValueOnce({
      data: {
        order: {
          ...BASE_ORDER,
          payment_status: 'APPROVAL_UNKNOWN',
          requires_result_check: true,
        },
        result: 'CHECK_REQUIRED',
        next_check_after_seconds: 5,
      },
      httpStatus: 202,
      serverTime: SERVER_TIME,
    });

    const { wrapper, router } = await mountCallback(
      '/orders/902/payment/success?paymentKey=pk_1&orderId=TEST-902&amount=27000',
    );

    expect(wrapper.find('[data-testid="payment-callback-completed"]').exists()).toBe(false);
    expect(router.currentRoute.value.fullPath).toBe('/orders/902/payment?phase=checking');
  });

  it('blocks completion and renders error when amount mismatches expectedSession or server returns 422 PAYMENT_AMOUNT_MISMATCH', async () => {
    sessionStorage.setItem(
      'wm:payment:expected:902',
      JSON.stringify({
        order_id: '902',
        order_number: 'TEST-902',
        amount: 27000,
        expires_at: '2026-12-14T01:30:00.000000Z',
      }),
    );

    const clientMismatch = await mountCallback(
      '/orders/902/payment/success?paymentKey=pk_1&orderId=TEST-902&amount=1000',
    );
    expect(confirmOrderPaymentMock).not.toHaveBeenCalled();
    expect(clientMismatch.wrapper.find('[data-testid="payment-callback-completed"]').exists()).toBe(
      false,
    );
    expect(clientMismatch.wrapper.find('[data-testid="payment-callback-error"]').exists()).toBe(
      true,
    );

    sessionStorage.clear();
    confirmOrderPaymentMock.mockRejectedValueOnce(
      new ApiError({
        kind: 'api',
        status: 422,
        code: 'PAYMENT_AMOUNT_MISMATCH',
        message: '결제 금액이 일치하지 않습니다.',
      }),
    );

    const serverMismatch = await mountCallback(
      '/orders/902/payment/success?paymentKey=pk_1&orderId=TEST-902&amount=27000',
    );
    expect(confirmOrderPaymentMock).toHaveBeenCalledTimes(1);
    expect(serverMismatch.wrapper.find('[data-testid="payment-callback-completed"]').exists()).toBe(
      false,
    );
    expect(serverMismatch.wrapper.find('[data-testid="payment-callback-error"]').exists()).toBe(
      true,
    );
  });

  it('does not call ORDER-06 and shows error when paymentKey is missing', async () => {
    const { wrapper } = await mountCallback(
      '/orders/902/payment/success?orderId=TEST-902&amount=27000',
    );

    expect(confirmOrderPaymentMock).not.toHaveBeenCalled();
    expect(wrapper.find('[data-testid="payment-callback-error"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="payment-callback-completed"]').exists()).toBe(false);
  });

  it('recovers order via ORDER-02 UUID when path or query orderId is missing before calling ORDER-06 or ORDER-07', async () => {
    const requestUuid = '11111111-1111-4111-8111-111111111111';
    sessionStorage.setItem('wm:payment:last-request-id', requestUuid);

    fetchOrderByRequestIdMock.mockResolvedValueOnce({
      order: BASE_ORDER,
      result: 'READY',
      next_check_after_seconds: null,
    });
    confirmOrderPaymentMock.mockResolvedValueOnce({
      data: {
        order: PAID_ORDER,
        result: 'CONFIRMED',
        next_check_after_seconds: null,
      },
      httpStatus: 200,
      serverTime: SERVER_TIME,
    });

    const successRecover = await mountCallback(
      '/orders/payment/success?paymentKey=pk_1&amount=27000',
    );
    expect(fetchOrderByRequestIdMock).toHaveBeenCalledWith(requestUuid);
    expect(confirmOrderPaymentMock).toHaveBeenCalledWith(
      '902',
      {
        order_number: 'TEST-902',
        payment_key: 'pk_1',
        amount: 27000,
      },
      expect.any(AbortSignal),
    );
    expect(successRecover.wrapper.find('[data-testid="payment-callback-completed"]').exists()).toBe(
      true,
    );

    sessionStorage.setItem('wm:payment:last-request-id', requestUuid);
    fetchOrderByRequestIdMock.mockResolvedValueOnce({
      order: BASE_ORDER,
      result: 'READY',
      next_check_after_seconds: null,
    });
    reportOrderPaymentInterruptionMock.mockResolvedValueOnce({
      data: {
        order: {
          ...BASE_ORDER,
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

    const failRecover = await mountCallback('/orders/payment/fail?code=USER_CANCEL');
    expect(fetchOrderByRequestIdMock).toHaveBeenCalledTimes(2);
    expect(reportOrderPaymentInterruptionMock).toHaveBeenCalledWith(
      '902',
      { provider_code: 'USER_CANCEL' },
      expect.any(AbortSignal),
    );
    expect(failRecover.router.currentRoute.value.fullPath).toBe(
      '/orders/902/payment?phase=failed&reason=USER_CANCEL',
    );
  });

  it('calls ORDER-07 on fail callback and branches to completed, C01, or C02 based on server result', async () => {
    reportOrderPaymentInterruptionMock.mockResolvedValueOnce({
      data: {
        order: PAID_ORDER,
        result: 'CONFIRMED',
        next_check_after_seconds: null,
      },
      httpStatus: 200,
      serverTime: SERVER_TIME,
    });

    const confirmedMount = await mountCallback(
      '/orders/902/payment/fail?code=PAY_PROCESS_CANCELED',
    );
    expect(reportOrderPaymentInterruptionMock).toHaveBeenCalledWith(
      '902',
      { provider_code: 'PAY_PROCESS_CANCELED' },
      expect.any(AbortSignal),
    );
    expect(confirmedMount.wrapper.find('[data-testid="payment-callback-completed"]').exists()).toBe(
      true,
    );

    reportOrderPaymentInterruptionMock.mockResolvedValueOnce({
      data: {
        order: {
          ...BASE_ORDER,
          payment_status: 'APPROVAL_UNKNOWN',
          requires_result_check: true,
        },
        result: 'CHECK_REQUIRED',
        next_check_after_seconds: 5,
      },
      httpStatus: 202,
      serverTime: SERVER_TIME,
    });

    const checkingMount = await mountCallback('/orders/902/payment/fail?code=PAY_PROCESS_CANCELED');
    expect(checkingMount.router.currentRoute.value.fullPath).toBe(
      '/orders/902/payment?phase=checking',
    );

    reportOrderPaymentInterruptionMock.mockResolvedValueOnce({
      data: {
        order: {
          ...BASE_ORDER,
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

    const failedMount = await mountCallback('/orders/902/payment/fail?code=PAY_PROCESS_CANCELED');
    expect(failedMount.router.currentRoute.value.fullPath).toBe(
      '/orders/902/payment?phase=failed&reason=PAY_PROCESS_CANCELED',
    );
  });
});

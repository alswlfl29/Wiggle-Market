import { flushPromises, mount } from '@vue/test-utils';
import { nextTick } from 'vue';
import { createMemoryHistory, createRouter } from 'vue-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clearAuthSession } from '../features/auth/composables/useAuthSession';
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
    recheckOrderPaymentResultMock.mockResolvedValueOnce({
      data: {
        order: unknownOrder,
        result: 'CHECK_REQUIRED',
        next_check_after_seconds: 5,
      },
      httpStatus: 202,
      serverTime: SERVER_TIME,
    });

    const unknownMount = await mountOrderPayment('/orders/902/payment');
    expect(fetchPaymentSessionMock).not.toHaveBeenCalled();
    expect(recheckOrderPaymentResultMock).toHaveBeenCalledWith('902', expect.any(AbortSignal));
    expect(unknownMount.wrapper.find('[data-testid="toss-pay-button"]').exists()).toBe(false);
    expect(unknownMount.wrapper.find('[data-testid="payment-checking-card"]').exists()).toBe(true);
    expect(unknownMount.wrapper.find('[data-testid="next-check-hint"]').text()).toContain(
      '약 5초 뒤',
    );
    unknownMount.wrapper.unmount();

    fetchOrderDetailMock.mockResolvedValueOnce({ order: READY_ORDER, serverTime: SERVER_TIME });
    fetchPaymentSessionMock.mockRejectedValueOnce(
      new ApiError({
        kind: 'api',
        status: 409,
        code: 'PAYMENT_IN_PROGRESS',
        message: '결제 확인 중입니다.',
      }),
    );
    recheckOrderPaymentResultMock
      .mockResolvedValueOnce({
        data: {
          order: unknownOrder,
          result: 'CHECK_REQUIRED',
          next_check_after_seconds: 5,
        },
        httpStatus: 202,
        serverTime: SERVER_TIME,
      })
      .mockResolvedValueOnce({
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
    expect(conflictMount.wrapper.find('[data-testid="next-check-hint"]').text()).toContain(
      '약 5초 뒤',
    );

    await conflictMount.wrapper.find('[data-testid="recheck-payment-button"]').trigger('click');
    await flushPromises();

    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(3);
    expect(conflictMount.wrapper.find('[data-testid="payment-completed-card"]').exists()).toBe(
      true,
    );
  });

  it('automatically polls ORDER-08 after guidance interval and transitions C01 -> B06 completed without extra calls', async () => {
    vi.useFakeTimers();

    const unknownOrder: OrderDetail = {
      ...READY_ORDER,
      payment_status: 'APPROVAL_UNKNOWN',
      requires_result_check: true,
    };
    const confirmedOrder: OrderDetail = {
      ...READY_ORDER,
      status: 'PAID',
      payment_status: 'SUCCEEDED',
      allocation_state: 'SOLD',
      paid_at: SERVER_TIME,
      dispatch_notice: '결제일 기준 2영업일 이내 출고 예정',
      address: {
        recipient_name: '김꼬물',
        phone: '010-1234-5678',
        postal_code: '06234',
        road_address: '서울특별시 강남구 테헤란로 123',
        detail_address: '101호',
        delivery_request: '문 앞에 놓아주세요',
      },
      requires_result_check: false,
    };

    fetchOrderDetailMock.mockResolvedValueOnce({ order: unknownOrder, serverTime: SERVER_TIME });
    recheckOrderPaymentResultMock
      .mockResolvedValueOnce({
        data: {
          order: unknownOrder,
          result: 'CHECK_REQUIRED',
          next_check_after_seconds: 5,
        },
        httpStatus: 202,
        serverTime: SERVER_TIME,
      })
      .mockResolvedValueOnce({
        data: {
          order: confirmedOrder,
          result: 'CONFIRMED',
          next_check_after_seconds: null,
        },
        httpStatus: 200,
        serverTime: SERVER_TIME,
      });

    const { wrapper, router } = await mountOrderPayment('/orders/902/payment');

    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(1);
    expect(wrapper.find('[data-testid="payment-checking-card"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="next-check-hint"]').text()).toContain('약 5초 뒤');

    await vi.advanceTimersByTimeAsync(5000);
    await flushPromises();

    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(2);
    expect(wrapper.find('[data-testid="payment-completed-card"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="payment-paid-at"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="payment-completed-delivery"]').exists()).toBe(true);
    expect(wrapper.text()).toContain('주문이 완료됐어요');

    await vi.advanceTimersByTimeAsync(60000);
    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(2);
    expect(fetchPaymentSessionMock).not.toHaveBeenCalled();
    expect(requestTossTestCardPaymentMock).not.toHaveBeenCalled();

    const replaceSpy = vi.spyOn(router, 'replace').mockResolvedValue(undefined);
    await wrapper.find('[data-testid="completed-orders-link"]').trigger('click');
    await flushPromises();
    expect(replaceSpy).toHaveBeenCalledWith('/orders');

    await wrapper.find('[data-testid="view-order-detail-button"]').trigger('click');
    await flushPromises();
    expect(replaceSpy).toHaveBeenCalledWith('/orders/902');
    replaceSpy.mockRestore();
  });

  it.each([
    {
      label: 'FAILED',
      result: 'FAILED',
      orderOverrides: {
        status: 'FAILED' as const,
        payment_status: 'FAILED' as const,
        allocation_state: 'RELEASED' as const,
      },
      expectedBadge: '미결제',
      expectedSubtitle: '결제가 승인되지 않아 주문이 종료됐어요.',
    },
    {
      label: 'EXPIRED',
      result: 'EXPIRED',
      orderOverrides: {
        status: 'EXPIRED' as const,
        payment_status: 'FAILED' as const,
        allocation_state: 'RELEASED' as const,
      },
      expectedBadge: '기한 만료',
      expectedSubtitle: '결제 기한이 지나 주문이 종료됐어요.',
    },
    {
      label: 'CANCELLED (SYSTEM_LATE_APPROVAL)',
      result: 'CANCELLED',
      orderOverrides: {
        status: 'CANCELLED' as const,
        payment_status: 'CANCELLED' as const,
        allocation_state: 'RELEASED' as const,
        cancel_origin: 'SYSTEM_LATE_APPROVAL',
      },
      expectedBadge: '취소',
      expectedSubtitle: '결제 기한 이후 승인이 확인되어 자동으로 전액 취소됐어요.',
    },
  ])(
    'transitions C01 -> C02 for $label on auto-poll and stops timer',
    async ({ result, orderOverrides, expectedBadge, expectedSubtitle }) => {
      vi.useFakeTimers();

      const unknownOrder: OrderDetail = {
        ...READY_ORDER,
        payment_status: 'APPROVAL_UNKNOWN',
        requires_result_check: true,
      };
      const terminalOrder: OrderDetail = {
        ...READY_ORDER,
        ...orderOverrides,
        requires_result_check: false,
      };

      fetchOrderDetailMock.mockResolvedValueOnce({ order: unknownOrder, serverTime: SERVER_TIME });
      recheckOrderPaymentResultMock
        .mockResolvedValueOnce({
          data: {
            order: unknownOrder,
            result: 'CHECK_REQUIRED',
            next_check_after_seconds: 5,
          },
          httpStatus: 202,
          serverTime: SERVER_TIME,
        })
        .mockResolvedValueOnce({
          data: {
            order: terminalOrder,
            result,
            next_check_after_seconds: null,
          },
          httpStatus: 200,
          serverTime: SERVER_TIME,
        });

      const { wrapper, router } = await mountOrderPayment('/orders/902/payment');

      await vi.advanceTimersByTimeAsync(5000);
      await flushPromises();

      const failedCard = wrapper.find('[data-testid="payment-failed-card"]');
      expect(failedCard.exists()).toBe(true);
      expect(failedCard.text()).toContain(expectedBadge);
      expect(wrapper.find('[data-testid="payment-failure-subtitle"]').text()).toContain(
        expectedSubtitle,
      );

      await vi.advanceTimersByTimeAsync(60000);
      expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(2);

      await wrapper.find('[data-testid="retry-purchase-button"]').trigger('click');
      await flushPromises();
      expect(router.currentRoute.value.fullPath).toBe('/ticketing/801');
    },
  );

  it('stays in C01 checking card on 503 and network errors and recovers on CONFIRMED after backoff', async () => {
    vi.useFakeTimers();

    const unknownOrder: OrderDetail = {
      ...READY_ORDER,
      payment_status: 'APPROVAL_UNKNOWN',
      requires_result_check: true,
    };

    fetchOrderDetailMock.mockResolvedValueOnce({ order: unknownOrder, serverTime: SERVER_TIME });
    recheckOrderPaymentResultMock
      .mockRejectedValueOnce(
        new ApiError({
          kind: 'api',
          status: 503,
          code: 'SERVICE_UNAVAILABLE',
          message: '일시적으로 조회할 수 없습니다.',
        }),
      )
      .mockRejectedValueOnce(new Error('Network Error'))
      .mockResolvedValueOnce({
        data: {
          order: {
            ...READY_ORDER,
            status: 'PAID',
            payment_status: 'SUCCEEDED',
            allocation_state: 'SOLD',
            paid_at: SERVER_TIME,
            requires_result_check: false,
          },
          result: 'CONFIRMED',
          next_check_after_seconds: null,
        },
        httpStatus: 200,
        serverTime: SERVER_TIME,
      });

    const { wrapper } = await mountOrderPayment('/orders/902/payment');

    expect(wrapper.find('[data-testid="payment-checking-card"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="toss-pay-button"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="recheck-error"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="next-check-hint"]').text()).toContain('약 5초 뒤');

    await vi.advanceTimersByTimeAsync(5000);
    await flushPromises();

    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(2);
    expect(wrapper.find('[data-testid="payment-checking-card"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="toss-pay-button"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="recheck-error"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="next-check-hint"]').text()).toContain('약 10초 뒤');

    await vi.advanceTimersByTimeAsync(10000);
    await flushPromises();

    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(3);
    expect(wrapper.find('[data-testid="payment-completed-card"]').exists()).toBe(true);

    await vi.advanceTimersByTimeAsync(60000);
    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(3);
  });

  it('stops polling on unmount, on clearAuthSession logout, and prevents duplicate timers on rapid clicks or re-entry', async () => {
    vi.useFakeTimers();

    const unknownOrder: OrderDetail = {
      ...READY_ORDER,
      payment_status: 'APPROVAL_UNKNOWN',
      requires_result_check: true,
    };

    // 1. unmount 시 타이머 중단
    fetchOrderDetailMock.mockResolvedValueOnce({ order: unknownOrder, serverTime: SERVER_TIME });
    recheckOrderPaymentResultMock.mockResolvedValueOnce({
      data: {
        order: unknownOrder,
        result: 'CHECK_REQUIRED',
        next_check_after_seconds: 5,
      },
      httpStatus: 202,
      serverTime: SERVER_TIME,
    });

    const firstMount = await mountOrderPayment('/orders/902/payment');
    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(1);
    firstMount.wrapper.unmount();

    await vi.advanceTimersByTimeAsync(60000);
    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(1);

    // 2. clearAuthSession() 호출 시 로그인 필요 오류 전환 및 타이머 중단
    vi.clearAllMocks();
    fetchOrderDetailMock.mockResolvedValueOnce({ order: unknownOrder, serverTime: SERVER_TIME });
    recheckOrderPaymentResultMock.mockResolvedValueOnce({
      data: {
        order: unknownOrder,
        result: 'CHECK_REQUIRED',
        next_check_after_seconds: 5,
      },
      httpStatus: 202,
      serverTime: SERVER_TIME,
    });

    const logoutMount = await mountOrderPayment('/orders/902/payment');
    expect(logoutMount.wrapper.find('[data-testid="payment-checking-card"]').exists()).toBe(true);

    clearAuthSession();
    await nextTick();
    await flushPromises();

    expect(logoutMount.wrapper.find('[data-testid="payment-error-state"]').exists()).toBe(true);
    expect(logoutMount.wrapper.text()).toContain('로그인이 필요해요');

    await vi.advanceTimersByTimeAsync(60000);
    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(1);
    logoutMount.wrapper.unmount();

    // 3. recheck-payment-button 연속 클릭 및 라우트 재진입 시 단일 ORDER-08만 실행
    vi.clearAllMocks();
    let resolveInFlight!: (value: unknown) => void;
    fetchOrderDetailMock
      .mockResolvedValueOnce({ order: unknownOrder, serverTime: SERVER_TIME })
      .mockResolvedValueOnce({
        order: { ...unknownOrder, id: '903' },
        serverTime: SERVER_TIME,
      });
    recheckOrderPaymentResultMock
      .mockImplementationOnce(
        () =>
          new Promise((resolve) => {
            resolveInFlight = resolve;
          }),
      )
      .mockResolvedValueOnce({
        data: {
          order: { ...unknownOrder, id: '903' },
          result: 'CHECK_REQUIRED',
          next_check_after_seconds: 5,
        },
        httpStatus: 202,
        serverTime: SERVER_TIME,
      })
      .mockResolvedValueOnce({
        data: {
          order: { ...unknownOrder, id: '903' },
          result: 'CHECK_REQUIRED',
          next_check_after_seconds: 5,
        },
        httpStatus: 202,
        serverTime: SERVER_TIME,
      });

    const recheckMount = await mountOrderPayment('/orders/902/payment');
    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(1);

    // 1차 요청 완료 후 대기 상태 진입
    resolveInFlight({
      data: {
        order: unknownOrder,
        result: 'CHECK_REQUIRED',
        next_check_after_seconds: 5,
      },
      httpStatus: 202,
      serverTime: SERVER_TIME,
    });
    await flushPromises();

    // 다른 주문 라우트로 재진입 시 기존 902 타이머가 중단되고 903 단일 폴링만 유지된다.
    await recheckMount.router.push('/orders/903/payment?phase=checking');
    await flushPromises();
    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(2);
    expect(recheckOrderPaymentResultMock).toHaveBeenLastCalledWith('903', expect.any(AbortSignal));

    // 수동 재확인 버튼 연속 클릭은 진행 중 중복 호출을 막고 단일 호출만 발생해야 한다.
    const recheckButton = recheckMount.wrapper.find('[data-testid="recheck-payment-button"]');
    void recheckButton.trigger('click');
    void recheckButton.trigger('click');
    await flushPromises();
    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(3);

    await vi.advanceTimersByTimeAsync(5000);
    await flushPromises();
    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(4);
  });

  it('renders C02 failed card instead of completed card when zero-amount NO_CHARGE order is CANCELLED or FAILED', async () => {
    const cancelledZeroOrder: OrderDetail = {
      ...READY_ORDER,
      unit_price: 0,
      delivery_fee: 0,
      total_amount: 0,
      status: 'CANCELLED',
      payment_status: 'CANCELLED',
      payment_provider: 'NO_CHARGE',
      allocation_state: 'RELEASED',
      cancelled_at: SERVER_TIME,
    };
    fetchOrderDetailMock.mockResolvedValueOnce({
      order: cancelledZeroOrder,
      serverTime: SERVER_TIME,
    });

    const { wrapper } = await mountOrderPayment('/orders/902/payment');

    expect(wrapper.find('[data-testid="payment-failed-card"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="payment-completed-card"]').exists()).toBe(false);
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

import { flushPromises, mount } from '@vue/test-utils';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { defineComponent, nextTick } from 'vue';
import { clearAuthSession } from '../../auth/composables/useAuthSession';
import { ApiError } from '../../../types/apiError';
import type { OrderDetail, RecheckOrderResultResponse } from '../types';
import { useOrderResultPolling } from './useOrderResultPolling';

const recheckOrderPaymentResultMock = vi.fn();

vi.mock('../api/orderApi', () => ({
  recheckOrderPaymentResult: (...args: unknown[]) => recheckOrderPaymentResultMock(...args),
}));

const SERVER_TIME = '2026-12-14T01:10:00.000000Z';

function buildOrder(overrides: Partial<OrderDetail> = {}): OrderDetail {
  return {
    id: '902',
    order_number: 'TEST-20261214-000902',
    sale_id: '801',
    product_name: '아기 블록 기본 세트',
    quantity: 1,
    unit_price: 24000,
    delivery_fee: 3000,
    total_amount: 27000,
    status: 'PAYMENT_PENDING',
    payment_status: 'APPROVAL_UNKNOWN',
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
    requires_result_check: true,
    ...overrides,
  };
}

function buildRecheckResponse(
  result: string,
  nextCheckAfterSeconds: number | null = null,
  orderOverrides: Partial<OrderDetail> = {},
): RecheckOrderResultResponse {
  return {
    data: {
      order: buildOrder(orderOverrides),
      result,
      next_check_after_seconds: nextCheckAfterSeconds,
    },
    httpStatus: result === 'CHECK_REQUIRED' ? 202 : 200,
    serverTime: SERVER_TIME,
  };
}

function mountPollingHost(options?: {
  onResult?: (response: RecheckOrderResultResponse) => boolean;
  onFatalError?: (error: ApiError) => void;
  onLogout?: () => void;
}) {
  const onResult = vi.fn(
    options?.onResult ??
      ((response: RecheckOrderResultResponse) => response.data.result === 'CHECK_REQUIRED'),
  );
  const onFatalError = vi.fn(options?.onFatalError ?? (() => {}));
  const onLogout = vi.fn(options?.onLogout ?? (() => {}));

  const TestHost = defineComponent({
    setup() {
      const polling = useOrderResultPolling({
        onResult,
        onFatalError,
        onLogout,
      });
      return { polling };
    },
    template: '<div />',
  });

  const wrapper = mount(TestHost);
  return { wrapper, onResult, onFatalError, onLogout };
}

describe('useOrderResultPolling', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.useFakeTimers();
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('schedules automatic recheck after 202 CHECK_REQUIRED and stops after 200 CONFIRMED', async () => {
    recheckOrderPaymentResultMock
      .mockResolvedValueOnce(buildRecheckResponse('CHECK_REQUIRED', 5))
      .mockResolvedValueOnce(
        buildRecheckResponse('CONFIRMED', null, {
          status: 'PAID',
          payment_status: 'SUCCEEDED',
          allocation_state: 'SOLD',
          paid_at: SERVER_TIME,
          requires_result_check: false,
        }),
      );

    const { wrapper, onResult } = mountPollingHost();

    await wrapper.vm.polling.recheckNow('902');
    await flushPromises();

    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(1);
    expect(recheckOrderPaymentResultMock).toHaveBeenCalledWith('902', expect.any(AbortSignal));
    expect(onResult).toHaveBeenCalledTimes(1);
    expect(wrapper.vm.polling.nextCheckAfterSeconds.value).toBe(5);

    await vi.advanceTimersByTimeAsync(4999);
    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(1);

    await vi.advanceTimersByTimeAsync(1);
    await flushPromises();

    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(2);
    expect(onResult).toHaveBeenCalledTimes(2);
    expect(onResult).toHaveLastReturnedWith(false);
    expect(wrapper.vm.polling.nextCheckAfterSeconds.value).toBeNull();

    await vi.advanceTimersByTimeAsync(60000);
    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(2);
  });

  it('keeps polling with exponential backoff (5s -> 10s) on 503 or network error and recovers on CONFIRMED', async () => {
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
      .mockResolvedValueOnce(
        buildRecheckResponse('CONFIRMED', null, {
          status: 'PAID',
          payment_status: 'SUCCEEDED',
          allocation_state: 'SOLD',
          paid_at: SERVER_TIME,
          requires_result_check: false,
        }),
      );

    const { wrapper, onFatalError, onResult } = mountPollingHost();

    await wrapper.vm.polling.recheckNow('902');
    await flushPromises();

    expect(onFatalError).not.toHaveBeenCalled();
    expect(wrapper.vm.polling.errorMessage.value).toContain('결과 확인이 잠시 지연되고 있어요');
    expect(wrapper.vm.polling.nextCheckAfterSeconds.value).toBe(5);

    // 5초 후 2차 재시도 -> Network Error -> 10초 백오프
    await vi.advanceTimersByTimeAsync(5000);
    await flushPromises();

    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(2);
    expect(onFatalError).not.toHaveBeenCalled();
    expect(wrapper.vm.polling.errorMessage.value).toContain('결과 확인이 잠시 지연되고 있어요');
    expect(wrapper.vm.polling.nextCheckAfterSeconds.value).toBe(10);

    // 9.9초 시점에는 아직 발화하지 않음
    await vi.advanceTimersByTimeAsync(9999);
    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(2);

    // 10초 경과 시 3차 재시도 -> CONFIRMED 복구 및 중단
    await vi.advanceTimersByTimeAsync(1);
    await flushPromises();

    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(3);
    expect(onFatalError).not.toHaveBeenCalled();
    expect(onResult).toHaveBeenCalledTimes(1);
    expect(wrapper.vm.polling.errorMessage.value).toBeNull();
    expect(wrapper.vm.polling.nextCheckAfterSeconds.value).toBeNull();

    await vi.advanceTimersByTimeAsync(60000);
    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(3);
  });

  it('prevents duplicate concurrent recheckNow calls and cancels prior timer on scheduleNext', async () => {
    let resolveInFlight!: (value: RecheckOrderResultResponse) => void;
    recheckOrderPaymentResultMock
      .mockImplementationOnce(
        () =>
          new Promise<RecheckOrderResultResponse>((resolve) => {
            resolveInFlight = resolve;
          }),
      )
      .mockResolvedValueOnce(
        buildRecheckResponse('CONFIRMED', null, {
          status: 'PAID',
          payment_status: 'SUCCEEDED',
          allocation_state: 'SOLD',
          requires_result_check: false,
        }),
      );

    const { wrapper } = mountPollingHost();

    // 진행 중 recheckNow 중복 호출은 무시되어야 한다.
    const firstCall = wrapper.vm.polling.recheckNow('902');
    const duplicateCall = wrapper.vm.polling.recheckNow('902');
    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(1);

    resolveInFlight(buildRecheckResponse('CONFIRMED', null, { status: 'PAID' }));
    await Promise.all([firstCall, duplicateCall]);
    await flushPromises();

    // scheduleNext를 여러 번 호출해도 이전 타이머가 취소되어 마지막 단일 타이머만 발화해야 한다.
    wrapper.vm.polling.scheduleNext('902', 5);
    wrapper.vm.polling.scheduleNext('902', 3);

    await vi.advanceTimersByTimeAsync(3000);
    await flushPromises();
    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(2);

    await vi.advanceTimersByTimeAsync(10000);
    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(2);
  });

  it.each([
    { status: 401, code: 'UNAUTHENTICATED', message: '로그인이 필요합니다.' },
    { status: 403, code: 'FORBIDDEN', message: '접근 권한이 없습니다.' },
    { status: 404, code: 'RESOURCE_NOT_FOUND', message: '주문을 찾을 수 없습니다.' },
  ])(
    'stops immediately and calls onFatalError on $status $code',
    async ({ status, code, message }) => {
      const apiError = new ApiError({
        kind: 'api',
        status,
        code,
        message,
      });
      recheckOrderPaymentResultMock.mockRejectedValueOnce(apiError);

      const { wrapper, onFatalError, onResult } = mountPollingHost();

      await wrapper.vm.polling.recheckNow('902');
      await flushPromises();

      expect(onResult).not.toHaveBeenCalled();
      expect(onFatalError).toHaveBeenCalledTimes(1);
      expect(onFatalError).toHaveBeenCalledWith(apiError);
      expect(wrapper.vm.polling.nextCheckAfterSeconds.value).toBeNull();

      await vi.advanceTimersByTimeAsync(60000);
      expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(1);
    },
  );

  it('aborts in-flight request, clears timer, and calls onLogout when clearAuthSession is called', async () => {
    let capturedSignal: AbortSignal | undefined;
    recheckOrderPaymentResultMock.mockImplementationOnce(
      (_orderId: string, signal: AbortSignal) => {
        capturedSignal = signal;
        return new Promise(() => {});
      },
    );

    const { wrapper, onLogout, onFatalError } = mountPollingHost();

    void wrapper.vm.polling.recheckNow('902');
    expect(capturedSignal).toBeDefined();
    expect(capturedSignal?.aborted).toBe(false);

    clearAuthSession();
    await nextTick();
    await flushPromises();

    expect(capturedSignal?.aborted).toBe(true);
    expect(onLogout).toHaveBeenCalledTimes(1);
    expect(onFatalError).not.toHaveBeenCalled();
    expect(wrapper.vm.polling.checking.value).toBe(false);
    expect(wrapper.vm.polling.nextCheckAfterSeconds.value).toBeNull();

    // 예약된 타이머 상태에서도 로그아웃 시 즉시 취소되어야 한다.
    wrapper.vm.polling.scheduleNext('902', 5);
    clearAuthSession();
    await nextTick();
    await flushPromises();

    expect(onLogout).toHaveBeenCalledTimes(2);
    await vi.advanceTimersByTimeAsync(60000);
    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(1);
  });

  it('aborts in-flight request and clears scheduled timer on component unmount', async () => {
    let capturedSignal: AbortSignal | undefined;
    recheckOrderPaymentResultMock.mockImplementationOnce(
      (_orderId: string, signal: AbortSignal) => {
        capturedSignal = signal;
        return new Promise(() => {});
      },
    );

    const { wrapper } = mountPollingHost();

    void wrapper.vm.polling.recheckNow('902');
    expect(capturedSignal?.aborted).toBe(false);

    wrapper.unmount();

    expect(capturedSignal?.aborted).toBe(true);

    await vi.advanceTimersByTimeAsync(60000);
    expect(recheckOrderPaymentResultMock).toHaveBeenCalledTimes(1);
  });
});

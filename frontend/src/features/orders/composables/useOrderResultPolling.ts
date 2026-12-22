import { onBeforeUnmount, ref, watch } from 'vue';
import { useAuthSession } from '../../auth/composables/useAuthSession';
import { ApiError, isApiError } from '../../../types/apiError';
import { recheckOrderPaymentResult } from '../api/orderApi';
import type { RecheckOrderResultResponse } from '../types';

const DEFAULT_RECHECK_SECONDS = 5;
const MIN_RECHECK_SECONDS = 1;
const MAX_RECHECK_SECONDS = 60;

export interface UseOrderResultPollingOptions {
  /**
   * ORDER-08 응답 반영 후 아직 미해결 상태(확인 중 유지 필요)이면 true,
   * 최종 상태 확정 등으로 자동 확인을 중단해야 하면 false를 반환한다.
   */
  onResult: (response: RecheckOrderResultResponse) => boolean;
  /**
   * 401/403/404 등 폴링을 더 이상 진행할 수 없는 오류가 발생한 경우 호출된다.
   */
  onFatalError: (error: ApiError) => void;
  /**
   * 동일 탭 또는 다른 탭에서 로그아웃이 감지된 경우 호출된다.
   */
  onLogout?: () => void;
}

export function clampRecheckSeconds(seconds: number | null | undefined): number {
  if (typeof seconds !== 'number' || !Number.isFinite(seconds) || seconds <= 0) {
    return DEFAULT_RECHECK_SECONDS;
  }
  return Math.min(MAX_RECHECK_SECONDS, Math.max(MIN_RECHECK_SECONDS, Math.round(seconds)));
}

function isFatalPollingError(error: unknown): error is ApiError {
  if (!isApiError(error)) {
    return false;
  }
  return (
    error.status === 401 ||
    error.status === 403 ||
    error.status === 404 ||
    error.code === 'UNAUTHENTICATED' ||
    error.code === 'UNAUTHORIZED' ||
    error.code === 'TOKEN_EXPIRED' ||
    error.code === 'FORBIDDEN' ||
    error.code === 'RESOURCE_NOT_FOUND'
  );
}

export function useOrderResultPolling(options: UseOrderResultPollingOptions) {
  const { logoutVersion } = useAuthSession();

  const checking = ref(false);
  const errorMessage = ref<string | null>(null);
  const nextCheckAfterSeconds = ref<number | null>(null);

  let activeOrderId: string | null = null;
  let timerId: number | null = null;
  let abortController: AbortController | null = null;
  let consecutiveFailures = 0;
  let lastServerDelaySeconds = DEFAULT_RECHECK_SECONDS;
  let disposed = false;

  function clearTimer() {
    if (timerId !== null && typeof window !== 'undefined') {
      window.clearTimeout(timerId);
      timerId = null;
    }
  }

  function stop() {
    clearTimer();
    if (abortController) {
      abortController.abort();
      abortController = null;
    }
    activeOrderId = null;
    checking.value = false;
    nextCheckAfterSeconds.value = null;
    consecutiveFailures = 0;
  }

  function scheduleNext(orderId: string, seconds?: number | null) {
    if (disposed) {
      return;
    }
    clearTimer();
    activeOrderId = orderId;
    const delaySeconds = clampRecheckSeconds(seconds);
    nextCheckAfterSeconds.value = delaySeconds;

    if (typeof window === 'undefined') {
      return;
    }
    timerId = window.setTimeout(() => {
      timerId = null;
      if (disposed || activeOrderId !== orderId) {
        return;
      }
      void recheckNow(orderId);
    }, delaySeconds * 1000);
  }

  async function recheckNow(orderId: string): Promise<void> {
    if (disposed || !orderId || checking.value) {
      return;
    }

    clearTimer();
    if (abortController) {
      abortController.abort();
    }

    const controller = new AbortController();
    abortController = controller;
    activeOrderId = orderId;
    checking.value = true;
    errorMessage.value = null;

    try {
      const response = await recheckOrderPaymentResult(orderId, controller.signal);
      if (disposed || controller.signal.aborted || activeOrderId !== orderId) {
        return;
      }

      consecutiveFailures = 0;
      const stillUnresolved = options.onResult(response);
      if (!stillUnresolved || disposed || activeOrderId !== orderId) {
        stop();
        return;
      }

      const nextSeconds = clampRecheckSeconds(response.data.next_check_after_seconds);
      lastServerDelaySeconds = nextSeconds;
      scheduleNext(orderId, nextSeconds);
    } catch (error) {
      if (disposed || controller.signal.aborted || (isApiError(error) && error.isCanceled)) {
        return;
      }

      if (isFatalPollingError(error)) {
        stop();
        options.onFatalError(error);
        return;
      }

      // 일시 미조회·네트워크 단절·서버 지연 시 실패나 재결제로 전환하지 않고 확인 중을 유지한다.
      consecutiveFailures += 1;
      const backoffSeconds = clampRecheckSeconds(
        lastServerDelaySeconds * 2 ** Math.min(consecutiveFailures - 1, 4),
      );
      errorMessage.value =
        '결과 확인이 잠시 지연되고 있어요. 주문이 실패 처리된 것은 아니니 다시 결제하지 말고 잠시만 기다려 주세요.';
      scheduleNext(orderId, backoffSeconds);
    } finally {
      if (abortController === controller) {
        abortController = null;
        checking.value = false;
      }
    }
  }

  watch(logoutVersion, () => {
    const wasActive = activeOrderId !== null || timerId !== null || abortController !== null;
    stop();
    if (wasActive) {
      options.onLogout?.();
    }
  });

  onBeforeUnmount(() => {
    disposed = true;
    stop();
  });

  return {
    checking,
    errorMessage,
    nextCheckAfterSeconds,
    recheckNow,
    scheduleNext,
    stop,
  };
}

import { describe, expect, it, vi } from 'vitest';
import { initNetworkStatus, isOffline, onReturnRevalidate } from './networkStatus';

describe('networkStatus', () => {
  it('오프라인을 감지하고 온라인 복귀·포그라운드 복귀 시 재확인 콜백을 호출한다', () => {
    initNetworkStatus();
    const handler = vi.fn();
    const stop = onReturnRevalidate(handler);

    window.dispatchEvent(new Event('offline'));
    expect(isOffline()).toBe(true);
    expect(handler).not.toHaveBeenCalled();

    document.dispatchEvent(new Event('visibilitychange'));
    expect(handler).not.toHaveBeenCalled();

    window.dispatchEvent(new Event('online'));
    expect(isOffline()).toBe(false);
    expect(handler).toHaveBeenCalledTimes(1);

    document.dispatchEvent(new Event('visibilitychange'));
    expect(handler).toHaveBeenCalledTimes(2);

    stop();
    window.dispatchEvent(new Event('online'));
    expect(handler).toHaveBeenCalledTimes(2);
  });
});

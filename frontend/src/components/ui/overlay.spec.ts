import { afterEach, describe, expect, it, vi } from 'vitest';
import { registerOverlay, setOverlayNavigationGuard, suppressOverlayHistoryBack } from './overlay';

describe('overlay history integration', () => {
  afterEach(() => {
    setOverlayNavigationGuard(() => false);
    vi.restoreAllMocks();
  });

  it('pushes virtual history on open and closes only the overlay on popstate', async () => {
    const pushSpy = vi.spyOn(window.history, 'pushState');
    const backSpy = vi.spyOn(window.history, 'back').mockImplementation(() => {});
    const onPopState = vi.fn(() => true);

    const unregister = registerOverlay({
      getContainer: () => null,
      onEscape: () => {},
      onPopState,
    });

    expect(pushSpy).toHaveBeenCalledTimes(1);
    const pushedState = window.history.state as Record<string, unknown> | null;
    expect(typeof pushedState?.__wmOverlayId).toBe('string');

    // 브라우저 뒤로가기 시뮬레이션: 이전 히스토리 상태(__wmOverlayId 없음)로 복귀 후 popstate 발생
    window.history.replaceState({}, '', window.location.href);
    window.dispatchEvent(new PopStateEvent('popstate'));

    expect(onPopState).toHaveBeenCalledTimes(1);

    // popstate로 닫힌 뒤 unregister 호출 시 history.back()을 중복 호출하지 않는다.
    unregister();
    await Promise.resolve();
    expect(backSpy).not.toHaveBeenCalled();
  });

  it('calls history.back() when closed directly via UI button to clean up virtual history', async () => {
    const backSpy = vi.spyOn(window.history, 'back').mockImplementation(() => {});

    const unregister = registerOverlay({
      getContainer: () => null,
      onEscape: () => {},
      onPopState: () => true,
    });

    unregister();
    await Promise.resolve();
    expect(backSpy).toHaveBeenCalledTimes(1);
  });

  it('skips history.back() when closing an overlay triggers a route navigation', async () => {
    const backSpy = vi.spyOn(window.history, 'back').mockImplementation(() => {});
    setOverlayNavigationGuard(() => true);

    const unregister = registerOverlay({
      getContainer: () => null,
      onEscape: () => {},
      onPopState: () => true,
    });

    unregister();
    await Promise.resolve();
    expect(backSpy).not.toHaveBeenCalled();
  });

  it('skips history.back() and clears overlay state when suppressOverlayHistoryBack is called before closing', async () => {
    const backSpy = vi.spyOn(window.history, 'back').mockImplementation(() => {});

    const unregister = registerOverlay({
      getContainer: () => null,
      onEscape: () => {},
      onPopState: () => true,
    });

    expect((window.history.state as Record<string, unknown> | null)?.__wmOverlayId).toBeTruthy();

    suppressOverlayHistoryBack();
    expect((window.history.state as Record<string, unknown> | null)?.__wmOverlayId).toBeUndefined();

    unregister();
    await Promise.resolve();
    expect(backSpy).not.toHaveBeenCalled();
  });

  it('closes only the topmost overlay on popstate when overlays are nested', async () => {
    const backSpy = vi.spyOn(window.history, 'back').mockImplementation(() => {});
    const onPopA = vi.fn(() => true);
    const onPopB = vi.fn(() => true);

    const unregisterA = registerOverlay({
      getContainer: () => null,
      onEscape: () => {},
      onPopState: onPopA,
    });
    const stateA = { ...(window.history.state as Record<string, unknown>) };

    const unregisterB = registerOverlay({
      getContainer: () => null,
      onEscape: () => {},
      onPopState: onPopB,
    });

    // B에서 뒤로가기 → state가 A로 복귀
    window.history.replaceState(stateA, '', window.location.href);
    window.dispatchEvent(new PopStateEvent('popstate'));

    expect(onPopB).toHaveBeenCalledTimes(1);
    expect(onPopA).not.toHaveBeenCalled();

    unregisterB();
    await Promise.resolve();
    expect(backSpy).not.toHaveBeenCalled();

    // A를 UI 닫기 버튼으로 닫으면 history.back() 1회 호출
    unregisterA();
    await Promise.resolve();
    expect(backSpy).toHaveBeenCalledTimes(1);
  });

  it('restores virtual history when onPopState rejects closing (e.g. loading)', async () => {
    const pushSpy = vi.spyOn(window.history, 'pushState');
    const backSpy = vi.spyOn(window.history, 'back').mockImplementation(() => {});
    const onPopState = vi.fn(() => false);

    const unregister = registerOverlay({
      getContainer: () => null,
      onEscape: () => {},
      onPopState,
    });
    expect(pushSpy).toHaveBeenCalledTimes(1);

    window.history.replaceState({}, '', window.location.href);
    window.dispatchEvent(new PopStateEvent('popstate'));

    expect(onPopState).toHaveBeenCalledTimes(1);
    expect(pushSpy).toHaveBeenCalledTimes(2);
    expect(typeof (window.history.state as Record<string, unknown> | null)?.__wmOverlayId).toBe(
      'string',
    );

    unregister();
    await Promise.resolve();
    expect(backSpy).toHaveBeenCalledTimes(1);
  });
});

import { getCurrentInstance, onBeforeUnmount, readonly, ref } from 'vue';

const online = ref(typeof navigator === 'undefined' ? true : navigator.onLine);
const returnHandlers = new Set<() => void>();
let initialized = false;

function notifyReturn(): void {
  for (const handler of [...returnHandlers]) {
    try {
      handler();
    } catch {
      // 한 화면의 재확인 오류가 다른 화면의 재확인을 막지 않게 한다.
    }
  }
}

function handleOnline(): void {
  online.value = true;
  notifyReturn();
}

function handleOffline(): void {
  online.value = false;
}

function handleVisibility(): void {
  if (document.visibilityState === 'visible' && online.value) {
    notifyReturn();
  }
}

export function initNetworkStatus(): void {
  if (initialized || typeof window === 'undefined') {
    return;
  }
  initialized = true;
  online.value = navigator.onLine;
  window.addEventListener('online', handleOnline);
  window.addEventListener('offline', handleOffline);
  document.addEventListener('visibilitychange', handleVisibility);
}

export function isOffline(): boolean {
  return !online.value;
}

export function useNetworkStatus() {
  initNetworkStatus();
  return { isOnline: readonly(online) };
}

/** 온라인 복귀·포그라운드 복귀 시 서버 상태를 다시 확인하는 콜백을 등록한다. */
export function onReturnRevalidate(handler: () => void): () => void {
  initNetworkStatus();
  returnHandlers.add(handler);
  return () => {
    returnHandlers.delete(handler);
  };
}

export function useRevalidateOnReturn(handler: () => void): void {
  const stop = onReturnRevalidate(handler);
  if (getCurrentInstance()) {
    onBeforeUnmount(stop);
  }
}

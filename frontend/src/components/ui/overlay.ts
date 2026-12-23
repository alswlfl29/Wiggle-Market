const FOCUSABLE_SELECTOR = [
  'a[href]',
  'button:not([disabled]):not([aria-disabled="true"])',
  'input:not([disabled]):not([type="hidden"])',
  'select:not([disabled])',
  'textarea:not([disabled])',
  '[tabindex]:not([tabindex="-1"])',
].join(', ');

let scrollLockCount = 0;
let previousBodyOverflow = '';

export interface OverlayEntry {
  getContainer: () => HTMLElement | null;
  onEscape: (event: KeyboardEvent) => void;
  /**
   * 브라우저 뒤로가기(`popstate`)로 오버레이 닫기가 요청될 때 호출된다.
   * `false`를 반환하면 닫기를 거부하고 가상 히스토리 엔트리를 복원한다(예: `loading` 중).
   */
  onPopState?: () => boolean | void;
  /**
   * 가상 히스토리(`history.pushState`) 사용 여부. 기본값은 `true`.
   */
  useHistory?: boolean;
}

interface InternalOverlayEntry extends OverlayEntry {
  overlayId: string;
  hasHistoryEntry: boolean;
  closedByPopState: boolean;
  pushedState: Record<string, unknown> | null;
  pushedUrl: string;
}

const OVERLAY_STATE_KEY = '__wmOverlayId';

const activeOverlays: InternalOverlayEntry[] = [];
let keydownListenerAttached = false;
let popstateListenerAttached = false;
let overlayIdSeq = 0;
let isNavigationInFlight: () => boolean = () => false;

/**
 * 라우터가 네비게이션을 진행 중인지 알려주는 가드를 등록한다.
 * 오버레이를 닫으면서 동시에 라우트 이동이 시작된 경우 `history.back()`이
 * 새 라우트 이동을 되돌리는 레이스 컨디션을 방지한다.
 */
export function setOverlayNavigationGuard(guard: () => boolean): void {
  isNavigationInFlight = guard;
}

/**
 * 현재 열려 있는 오버레이를 닫으면서 라우트 이동을 수행할 때
 * 가상 히스토리 정리용 `window.history.back()` 호출을 억제한다.
 * (`history.back()`이 비동기 `popstate`를 발생시켜 새 화면의 이탈 방지 가드를
 * 트리거하는 레이스 컨디션을 원천 차단한다.)
 */
export function suppressOverlayHistoryBack(): void {
  for (const entry of activeOverlays) {
    if (entry.hasHistoryEntry) {
      entry.closedByPopState = true;
    }
  }
  if (typeof window !== 'undefined' && typeof window.history?.replaceState === 'function') {
    const state = window.history.state as Record<string, unknown> | null;
    if (state && OVERLAY_STATE_KEY in state) {
      const cleanedState = { ...state };
      delete cleanedState[OVERLAY_STATE_KEY];
      try {
        window.history.replaceState(cleanedState, '', window.location.href);
      } catch {
        // ignore history state cleanup failure
      }
    }
  }
}

function readCurrentOverlayHistoryId(): string | null {
  if (typeof window === 'undefined') {
    return null;
  }
  const state = window.history.state as Record<string, unknown> | null;
  const id = state?.[OVERLAY_STATE_KEY];
  return typeof id === 'string' && id.length > 0 ? id : null;
}

function pushOverlayHistoryEntry(entry: InternalOverlayEntry): void {
  if (
    typeof window === 'undefined' ||
    typeof window.history?.pushState !== 'function' ||
    entry.useHistory === false
  ) {
    return;
  }
  const baseState =
    window.history.state && typeof window.history.state === 'object'
      ? { ...(window.history.state as Record<string, unknown>) }
      : {};
  const nextState: Record<string, unknown> = {
    ...baseState,
    [OVERLAY_STATE_KEY]: entry.overlayId,
  };
  const currentUrl = window.location.href;
  try {
    window.history.pushState(nextState, '', currentUrl);
    entry.hasHistoryEntry = true;
    entry.pushedState = nextState;
    entry.pushedUrl = currentUrl;
  } catch {
    entry.hasHistoryEntry = false;
  }
}

function handleGlobalPopState() {
  const currentOverlayId = readCurrentOverlayHistoryId();
  for (let i = activeOverlays.length - 1; i >= 0; i -= 1) {
    const top = activeOverlays[i];
    if (!top.hasHistoryEntry) {
      continue;
    }
    if (top.overlayId === currentOverlayId) {
      return;
    }
    if (top.onPopState) {
      const allowed = top.onPopState();
      if (allowed === false) {
        if (top.pushedState && typeof window !== 'undefined' && window.history?.pushState) {
          try {
            window.history.pushState(top.pushedState, '', top.pushedUrl);
          } catch {
            // ignore restore failure
          }
        }
        return;
      }
      top.closedByPopState = true;
    }
    return;
  }
}

function handleGlobalKeydown(event: KeyboardEvent) {
  const top = activeOverlays[activeOverlays.length - 1];
  if (!top) {
    return;
  }

  if (event.key === 'Escape') {
    top.onEscape(event);
    return;
  }

  if (event.key === 'Tab') {
    trapFocusOnTab(event, top.getContainer());
  }
}

export function registerOverlay(entry: OverlayEntry): () => void {
  if (typeof document === 'undefined') {
    return () => {};
  }

  const internalEntry: InternalOverlayEntry = {
    ...entry,
    overlayId: `wm-overlay-${++overlayIdSeq}`,
    hasHistoryEntry: false,
    closedByPopState: false,
    pushedState: null,
    pushedUrl: '',
  };

  activeOverlays.push(internalEntry);
  if (!keydownListenerAttached) {
    document.addEventListener('keydown', handleGlobalKeydown);
    keydownListenerAttached = true;
  }
  if (!popstateListenerAttached && typeof window !== 'undefined') {
    window.addEventListener('popstate', handleGlobalPopState);
    popstateListenerAttached = true;
  }
  if (internalEntry.onPopState && internalEntry.useHistory !== false) {
    pushOverlayHistoryEntry(internalEntry);
  }

  let unregistered = false;
  return () => {
    if (unregistered) {
      return;
    }
    unregistered = true;
    const index = activeOverlays.indexOf(internalEntry);
    if (index !== -1) {
      activeOverlays.splice(index, 1);
    }
    if (
      internalEntry.hasHistoryEntry &&
      !internalEntry.closedByPopState &&
      typeof window !== 'undefined' &&
      typeof window.history?.back === 'function'
    ) {
      const targetOverlayId = internalEntry.overlayId;
      const targetUrl = internalEntry.pushedUrl;
      void Promise.resolve().then(() => {
        if (
          !isNavigationInFlight() &&
          readCurrentOverlayHistoryId() === targetOverlayId &&
          window.location.href === targetUrl
        ) {
          window.history.back();
        }
      });
    }
    if (activeOverlays.length === 0) {
      if (keydownListenerAttached) {
        document.removeEventListener('keydown', handleGlobalKeydown);
        keydownListenerAttached = false;
      }
      if (popstateListenerAttached && typeof window !== 'undefined') {
        window.removeEventListener('popstate', handleGlobalPopState);
        popstateListenerAttached = false;
      }
    }
  };
}

export function lockBodyScroll(): () => void {
  if (typeof document === 'undefined') {
    return () => {};
  }

  let released = false;
  if (scrollLockCount === 0) {
    previousBodyOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
  }
  scrollLockCount += 1;

  return () => {
    if (released) {
      return;
    }
    released = true;
    scrollLockCount = Math.max(0, scrollLockCount - 1);
    if (scrollLockCount === 0) {
      document.body.style.overflow = previousBodyOverflow;
    }
  };
}

export function getFocusableElements(container: HTMLElement): HTMLElement[] {
  return Array.from(container.querySelectorAll<HTMLElement>(FOCUSABLE_SELECTOR)).filter((el) => {
    if (
      el.hasAttribute('disabled') ||
      el.getAttribute('aria-hidden') === 'true' ||
      el.closest('[hidden], [aria-hidden="true"]') !== null
    ) {
      return false;
    }
    const style = window.getComputedStyle(el);
    return style.display !== 'none' && style.visibility !== 'hidden';
  });
}

export function focusInitialElement(container: HTMLElement | null): void {
  if (!container) {
    return;
  }

  const autofocusEl = container.querySelector<HTMLElement>('[autofocus]');
  if (autofocusEl && !autofocusEl.hasAttribute('disabled')) {
    autofocusEl.focus();
    return;
  }

  const focusables = getFocusableElements(container);
  if (focusables.length > 0) {
    focusables[0].focus();
    return;
  }

  container.focus();
}

export function trapFocusOnTab(event: KeyboardEvent, container: HTMLElement | null): void {
  if (event.key !== 'Tab' || !container) {
    return;
  }

  const focusables = getFocusableElements(container);
  if (focusables.length === 0) {
    event.preventDefault();
    container.focus();
    return;
  }

  const first = focusables[0];
  const last = focusables[focusables.length - 1];
  const active = document.activeElement as HTMLElement | null;

  if (event.shiftKey) {
    if (!active || active === first || !container.contains(active)) {
      event.preventDefault();
      last.focus();
    }
    return;
  }

  if (!active || active === last || !container.contains(active)) {
    event.preventDefault();
    first.focus();
  }
}

export function restoreFocus(element: HTMLElement | null): void {
  if (element && element.isConnected && typeof element.focus === 'function') {
    element.focus();
  }
}

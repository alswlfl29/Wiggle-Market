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

interface OverlayEntry {
  getContainer: () => HTMLElement | null;
  onEscape: (event: KeyboardEvent) => void;
}

const activeOverlays: OverlayEntry[] = [];
let keydownListenerAttached = false;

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

  activeOverlays.push(entry);
  if (!keydownListenerAttached) {
    document.addEventListener('keydown', handleGlobalKeydown);
    keydownListenerAttached = true;
  }

  let unregistered = false;
  return () => {
    if (unregistered) {
      return;
    }
    unregistered = true;
    const index = activeOverlays.indexOf(entry);
    if (index !== -1) {
      activeOverlays.splice(index, 1);
    }
    if (activeOverlays.length === 0 && keydownListenerAttached) {
      document.removeEventListener('keydown', handleGlobalKeydown);
      keydownListenerAttached = false;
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

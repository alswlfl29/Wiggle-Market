const savedScrollPositions = new Map<string, number>();

export function saveListScrollPosition(key: string, scrollY?: number): void {
  const y = scrollY ?? (typeof window !== 'undefined' ? window.scrollY : 0);
  if (Number.isFinite(y) && y >= 0) {
    savedScrollPositions.set(key, y);
  }
}

export function consumeListScrollPosition(key: string): number | null {
  if (!savedScrollPositions.has(key)) {
    return null;
  }
  const y = savedScrollPositions.get(key) ?? null;
  savedScrollPositions.delete(key);
  return y;
}

export function clearListScrollPosition(key?: string): void {
  if (key) {
    savedScrollPositions.delete(key);
    return;
  }
  savedScrollPositions.clear();
}

export function restoreWindowScroll(scrollY: number): void {
  if (typeof window === 'undefined' || !Number.isFinite(scrollY) || scrollY < 0) {
    return;
  }
  window.scrollTo({ top: scrollY, behavior: 'auto' });
  if (typeof window.requestAnimationFrame === 'function') {
    window.requestAnimationFrame(() => {
      window.scrollTo({ top: scrollY, behavior: 'auto' });
    });
  }
}

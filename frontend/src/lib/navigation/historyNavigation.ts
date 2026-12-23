import { useRouter, type Router } from 'vue-router';
import { isIsolatedBackTargetPath } from './oneWayFlow';

export interface GoBackOptions {
  /**
   * true이면 브라우저 히스토리 대신 fallbackPath로 즉시 replace 이동한다.
   * 결제 완료·취소 완료 등 단방향 플로우 종료 화면에서 사용한다.
   */
  ignoreHistory?: boolean;
}

interface RouterNavigationTracker {
  distinctBackStack: string[];
  navigatingViaBack: boolean;
  installCount: number;
  inFlightCount: number;
  originalPush: Router['push'] | null;
  originalReplace: Router['replace'] | null;
  removeAfterEach: (() => void) | null;
}

const routerTrackers = new WeakMap<Router, RouterNavigationTracker>();
let activeRouterInFlightCount = 0;

export function isAppRouterNavigating(): boolean {
  return activeRouterInFlightCount > 0;
}

function extractPath(fullPath: string): string {
  return fullPath.split(/[?#]/)[0] ?? fullPath;
}

/**
 * 동일 path 내에서 하위 화면(drill-down)을 쿼리로 구분하는 경우(예: /messages?post_id=101)
 * 탭/필터 쿼리 변경과 구분하기 위한 논리 화면 키를 반환한다.
 */
function extractLogicalScreenKey(fullPath: string): string {
  const path = extractPath(fullPath);
  if (path === '/messages') {
    const queryIndex = fullPath.indexOf('?');
    if (queryIndex !== -1) {
      const hashIndex = fullPath.indexOf('#', queryIndex);
      const search =
        hashIndex === -1
          ? fullPath.slice(queryIndex + 1)
          : fullPath.slice(queryIndex + 1, hashIndex);
      const postId = new URLSearchParams(search).get('post_id')?.trim();
      if (postId) {
        return `/messages::post_id=${postId}`;
      }
    }
  }
  return path;
}

function resolveDefaultFallbackPath(
  currentRoute: Router['currentRoute']['value'],
  explicitFallback?: string,
): string {
  if (currentRoute?.path === '/messages') {
    const rawPostId = Array.isArray(currentRoute.query?.post_id)
      ? currentRoute.query.post_id[0]
      : currentRoute.query?.post_id;
    if (typeof rawPostId === 'string' && rawPostId.trim().length > 0) {
      return '/messages?perspective=AUTHOR';
    }
  }
  return explicitFallback ?? (currentRoute?.meta?.backTo as string | undefined) ?? '/';
}

function getOrCreateTracker(router: Router): RouterNavigationTracker {
  const existing = routerTrackers.get(router);
  if (existing) {
    return existing;
  }
  const tracker: RouterNavigationTracker = {
    distinctBackStack: [],
    navigatingViaBack: false,
    installCount: 0,
    inFlightCount: 0,
    originalPush: null,
    originalReplace: null,
    removeAfterEach: null,
  };
  routerTrackers.set(router, tracker);
  return tracker;
}

/**
 * Vue Router 인스턴스에 앱 내 distinct 경로 스택 추적을 설치한다.
 * 동일 라우터에 중복 호출되어도 1회만 등록된다.
 */
export function installHistoryNavigation(router: Router): () => void {
  const tracker = getOrCreateTracker(router);
  tracker.installCount += 1;
  if (!tracker.originalPush) {
    const originalPush = router.push.bind(router);
    tracker.originalPush = router.push;
    router.push = ((to) => {
      tracker.inFlightCount += 1;
      activeRouterInFlightCount += 1;
      return Promise.resolve(originalPush(to)).finally(() => {
        if (tracker.inFlightCount > 0) {
          tracker.inFlightCount -= 1;
          activeRouterInFlightCount = Math.max(0, activeRouterInFlightCount - 1);
        }
      });
    }) as Router['push'];
  }
  if (!tracker.originalReplace) {
    const originalReplace = router.replace.bind(router);
    tracker.originalReplace = router.replace;
    router.replace = ((to) => {
      tracker.inFlightCount += 1;
      activeRouterInFlightCount += 1;
      return Promise.resolve(originalReplace(to)).finally(() => {
        if (tracker.inFlightCount > 0) {
          tracker.inFlightCount -= 1;
          activeRouterInFlightCount = Math.max(0, activeRouterInFlightCount - 1);
        }
      });
    }) as Router['replace'];
  }
  if (!tracker.removeAfterEach) {
    tracker.removeAfterEach = router.afterEach((to, from) => {
      if (tracker.navigatingViaBack) {
        tracker.navigatingViaBack = false;
        return;
      }
      if (
        from.matched.length > 0 &&
        extractLogicalScreenKey(to.fullPath) !== extractLogicalScreenKey(from.fullPath) &&
        !isIsolatedBackTargetPath(from.path) &&
        !from.meta?.oneWayFlow
      ) {
        tracker.distinctBackStack.push(from.fullPath);
      }
    });
  }
  let released = false;
  return () => {
    if (released) {
      return;
    }
    released = true;
    tracker.installCount = Math.max(0, tracker.installCount - 1);
    if (tracker.installCount > 0) {
      return;
    }
    if (tracker.originalPush) {
      router.push = tracker.originalPush;
      tracker.originalPush = null;
    }
    if (tracker.originalReplace) {
      router.replace = tracker.originalReplace;
      tracker.originalReplace = null;
    }
    tracker.removeAfterEach?.();
    tracker.removeAfterEach = null;
    if (tracker.inFlightCount > 0) {
      activeRouterInFlightCount = Math.max(0, activeRouterInFlightCount - tracker.inFlightCount);
      tracker.inFlightCount = 0;
    }
  };
}

export function getRouterHistoryBack(router: Router): { supported: boolean; back: string | null } {
  const routerState = router.options?.history?.state as { back?: string | null } | undefined;
  if (routerState && 'back' in routerState) {
    return {
      supported: true,
      back:
        typeof routerState.back === 'string' && routerState.back.length > 0
          ? routerState.back
          : null,
    };
  }
  if (typeof window !== 'undefined') {
    const windowState = window.history.state as { back?: string | null } | null;
    if (windowState && 'back' in windowState) {
      return {
        supported: true,
        back:
          typeof windowState.back === 'string' && windowState.back.length > 0
            ? windowState.back
            : null,
      };
    }
  }
  return { supported: false, back: null };
}

export function hasInternalBackHistory(router: Router): boolean {
  const tracker = getOrCreateTracker(router);
  if (tracker.distinctBackStack.length > 0) {
    return true;
  }
  const historyState = getRouterHistoryBack(router);
  if (historyState.back && !isIsolatedBackTargetPath(historyState.back)) {
    return true;
  }
  return false;
}

/**
 * 앱 내 공통 뒤로가기 유틸 함수.
 * - 앱 내부 이동 히스토리가 있으면 이전 페이지로 이동(`router.back()`)해 브라우저 뒤로가기와 일치시킨다.
 * - 동일 경로 내 쿼리 변경만 누적된 경우 직전 distinct 경로로 복귀한다.
 * - 외부 링크·새 탭 직접 진입 등으로 내부 히스토리가 없거나 직전 경로가 격리 대상이면 `fallbackPath`(기본 `/`)로 `replace` 이동한다.
 */
export function goBack(
  router: Router,
  fallbackPath?: string,
  options: GoBackOptions = {},
): Promise<unknown> | void {
  const currentRoute = router.currentRoute.value;
  const currentScreenKey = extractLogicalScreenKey(currentRoute.fullPath);
  const resolvedFallback = resolveDefaultFallbackPath(currentRoute, fallbackPath);
  const tracker = getOrCreateTracker(router);

  if (options.ignoreHistory || currentRoute?.meta?.oneWayFlow) {
    tracker.distinctBackStack.length = 0;
    return router.replace(resolvedFallback);
  }

  const historyState = getRouterHistoryBack(router);
  if (historyState.back) {
    const backPath = extractPath(historyState.back);
    const backScreenKey = extractLogicalScreenKey(historyState.back);
    if (backScreenKey !== currentScreenKey && !isIsolatedBackTargetPath(backPath)) {
      tracker.distinctBackStack.pop();
      tracker.navigatingViaBack = true;
      router.back();
      return;
    }
  }

  while (tracker.distinctBackStack.length > 0) {
    const previousDistinctPath = tracker.distinctBackStack.pop()!;
    const prevPath = extractPath(previousDistinctPath);
    const prevScreenKey = extractLogicalScreenKey(previousDistinctPath);
    if (prevScreenKey !== currentScreenKey && !isIsolatedBackTargetPath(prevPath)) {
      tracker.navigatingViaBack = true;
      return router.replace(previousDistinctPath);
    }
  }

  return router.replace(resolvedFallback);
}

/**
 * Vue 컴포넌트(`<script setup>`)에서 사용할 수 있는 공통 뒤로가기 컴포저블.
 */
export function useGoBack() {
  const router = useRouter();
  return {
    goBack: (fallbackPath?: string, options?: GoBackOptions) =>
      goBack(router, fallbackPath, options),
    hasInternalBackHistory: () => hasInternalBackHistory(router),
  };
}

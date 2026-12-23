import { onBeforeUnmount, onMounted, toValue, type MaybeRefOrGetter } from 'vue';
import { onBeforeRouteLeave, type RouteLocationNormalized } from 'vue-router';

export interface UnsavedChangesGuardOptions {
  /**
   * SPA 라우트 이탈 시 확인 컨펌 문구.
   */
  message?: string;
  /**
   * 특정 목적지 이동 시 이탈 확인을 우회할지 결정한다 (예: 로그인 만료 리다이렉트).
   */
  shouldBypass?: (to: RouteLocationNormalized) => boolean;
  /**
   * 기본 `window.confirm` 대신 커스텀 컨펌 함수를 주입한다.
   */
  confirm?: (message: string) => boolean | Promise<boolean>;
}

const DEFAULT_LEAVE_MESSAGE = '작성 중인 내용이 저장되지 않았습니다. 페이지를 나가시겠어요?';

/**
 * 작성 중인 폼(`isDirty`)의 의도치 않은 이탈을 방지하는 컴포저블.
 * - 브라우저 새로고침/탭 닫기/외부 이동: `beforeunload` 이벤트 등록
 * - SPA 라우트 이탈/뒤로가기: `onBeforeRouteLeave` 가드에서 확인 컨펌 표시, 취소 시 현재 히스토리 위치 유지
 */
export function useUnsavedChangesGuard(
  isDirty: MaybeRefOrGetter<boolean>,
  options: UnsavedChangesGuardOptions = {},
) {
  let bypassNextNavigation = false;
  const message = options.message ?? DEFAULT_LEAVE_MESSAGE;

  function isGuardActive(): boolean {
    return !bypassNextNavigation && Boolean(toValue(isDirty));
  }

  function handleBeforeUnload(event: BeforeUnloadEvent) {
    if (!isGuardActive()) {
      return;
    }
    event.preventDefault();
    event.returnValue = '';
  }

  onMounted(() => {
    if (typeof window !== 'undefined') {
      window.addEventListener('beforeunload', handleBeforeUnload);
    }
  });

  onBeforeUnmount(() => {
    if (typeof window !== 'undefined') {
      window.removeEventListener('beforeunload', handleBeforeUnload);
    }
  });

  onBeforeRouteLeave(async (to) => {
    if (!isGuardActive()) {
      bypassNextNavigation = false;
      return true;
    }
    if (options.shouldBypass?.(to)) {
      return true;
    }
    const confirmFn =
      options.confirm ??
      ((msg: string) => (typeof window !== 'undefined' ? window.confirm(msg) : true));
    const confirmed = await confirmFn(message);
    return confirmed ? true : false;
  });

  function allowNextNavigation(): void {
    bypassNextNavigation = true;
  }

  function resetNavigationBypass(): void {
    bypassNextNavigation = false;
  }

  return {
    allowNextNavigation,
    resetNavigationBypass,
  };
}

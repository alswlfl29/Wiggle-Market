<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, useSlots } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import {
  UiBottomNavigation,
  UiStickyActionBar,
  UiTopNavigation,
  type UiBottomNavItem,
  type UiTopNavigationAlign,
  type UiTopNavigationVariant,
} from '../components/ui';
import { APP_BOTTOM_NAV_ITEMS, SELLER_BOTTOM_NAV_ITEMS } from './navigation';

export interface AppLayoutProps {
  title?: string;
  showTopNav?: boolean;
  showBack?: boolean;
  backLabel?: string;
  topNavAlign?: UiTopNavigationAlign;
  topNavVariant?: UiTopNavigationVariant;
  showBottomNav?: boolean;
  hasStickyAction?: boolean;
  bottomNavItems?: UiBottomNavItem[];
  activeNavKey?: string;
  noPadding?: boolean;
}

const props = withDefaults(defineProps<AppLayoutProps>(), {
  title: undefined,
  showTopNav: undefined,
  showBack: undefined,
  backLabel: '뒤로 가기',
  topNavAlign: undefined,
  topNavVariant: undefined,
  showBottomNav: undefined,
  hasStickyAction: undefined,
  bottomNavItems: undefined,
  activeNavKey: undefined,
  noPadding: false,
});

const emit = defineEmits<{
  back: [];
}>();

const slots = useSlots();
const route = useRoute();
const router = useRouter();

const isScrolled = ref(false);
const distinctBackStack: string[] = [];
let navigatingViaBack = false;
let removeAfterEach: (() => void) | null = null;

const resolvedShowTopNav = computed(() => props.showTopNav ?? route?.meta?.showTopNav ?? true);
const resolvedTitle = computed(() => props.title ?? route?.meta?.title ?? '꼬물장터');
const resolvedShowBack = computed(() => props.showBack ?? route?.meta?.showBack ?? false);
const resolvedTopNavAlign = computed<UiTopNavigationAlign>(
  () => props.topNavAlign ?? route?.meta?.topNavAlign ?? 'center',
);
const resolvedTopNavVariant = computed<UiTopNavigationVariant>(
  () => props.topNavVariant ?? route?.meta?.topNavVariant ?? 'normal',
);
const resolvedShowBottomNav = computed(
  () => props.showBottomNav ?? route?.meta?.showBottomNav ?? true,
);
const resolvedHasStickyAction = computed(
  () =>
    props.hasStickyAction ??
    (Boolean(slots['sticky-action']) || Boolean(route?.meta?.hasStickyAction)),
);
const resolvedActiveNavKey = computed(() => props.activeNavKey ?? route?.meta?.navKey);
const resolvedBottomNavItems = computed<UiBottomNavItem[]>(() => {
  if (props.bottomNavItems) {
    return props.bottomNavItems;
  }
  return route?.meta?.navMode === 'seller' ? SELLER_BOTTOM_NAV_ITEMS : APP_BOTTOM_NAV_ITEMS;
});

const mainClasses = computed(() => [
  'wm-app-main',
  {
    'wm-app-main--no-padding': props.noPadding,
    'wm-app-main--with-bottom-nav': resolvedShowBottomNav.value && !resolvedHasStickyAction.value,
    'wm-app-main--with-sticky-action':
      !resolvedShowBottomNav.value && resolvedHasStickyAction.value,
    'wm-app-main--with-both-bars': resolvedShowBottomNav.value && resolvedHasStickyAction.value,
  },
]);

function updateScrollState() {
  if (typeof window === 'undefined') {
    return;
  }
  isScrolled.value = window.scrollY > 4;
}

function extractPath(fullPath: string): string {
  return fullPath.split(/[?#]/)[0] ?? fullPath;
}

function getHistoryBack(): { supported: boolean; back: string | null } {
  const routerState = router?.options?.history?.state as { back?: string | null } | undefined;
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

function handleBack() {
  emit('back');
  if (!router) {
    return;
  }
  const backTo = route?.meta?.backTo;
  const historyState = getHistoryBack();
  if (historyState.back && extractPath(historyState.back) !== route.path) {
    distinctBackStack.pop();
    navigatingViaBack = true;
    router.back();
    return;
  }
  if (distinctBackStack.length > 0) {
    const previousDistinctPath = distinctBackStack.pop()!;
    navigatingViaBack = true;
    void router.replace(previousDistinctPath);
    return;
  }
  if (backTo) {
    void router.push(backTo);
    return;
  }
  if (!historyState.supported && typeof window !== 'undefined' && window.history.length > 1) {
    navigatingViaBack = true;
    router.back();
    return;
  }
  void router.push('/');
}

onMounted(() => {
  updateScrollState();
  window.addEventListener('scroll', updateScrollState, { passive: true });
  if (router) {
    removeAfterEach = router.afterEach((to, from) => {
      if (navigatingViaBack) {
        navigatingViaBack = false;
      } else if (from.matched.length > 0 && to.path !== from.path) {
        distinctBackStack.push(from.fullPath);
      }
    });
  }
});

onBeforeUnmount(() => {
  window.removeEventListener('scroll', updateScrollState);
  removeAfterEach?.();
  removeAfterEach = null;
});
</script>

<template>
  <div class="wm-app-viewport">
    <div class="wm-app-shell" data-testid="app-shell">
      <a class="wm-skip-link" href="#main-content">본문으로 건너뛰기</a>

      <slot name="header">
        <UiTopNavigation
          v-if="resolvedShowTopNav"
          :title="resolvedTitle"
          :show-back="resolvedShowBack"
          :back-label="backLabel"
          :align="resolvedTopNavAlign"
          :variant="resolvedTopNavVariant"
          :elevated="isScrolled"
          @back="handleBack"
        >
          <template v-if="$slots['header-leading']" #leading>
            <slot name="header-leading" />
          </template>
          <template v-if="$slots['header-title']" #title>
            <slot name="header-title" />
          </template>
          <template v-if="$slots['header-trailing']" #trailing>
            <slot name="header-trailing" />
          </template>
          <template v-if="$slots['header-toolbar']" #toolbar>
            <slot name="header-toolbar" />
          </template>
        </UiTopNavigation>
      </slot>

      <main id="main-content" :class="mainClasses" tabindex="-1">
        <slot />
      </main>

      <UiStickyActionBar v-if="$slots['sticky-action']" :with-bottom-nav="resolvedShowBottomNav">
        <slot name="sticky-action" />
      </UiStickyActionBar>

      <UiBottomNavigation
        v-if="resolvedShowBottomNav"
        :items="resolvedBottomNavItems"
        :active-key="resolvedActiveNavKey"
      />
    </div>
  </div>
</template>

<style scoped>
.wm-app-viewport {
  min-height: 100dvh;
  width: 100%;
  background-color: var(--wm-color-soft);
  display: flex;
  justify-content: center;
  overflow-x: clip;
}

.wm-app-shell {
  position: relative;
  display: flex;
  flex-direction: column;
  width: 100%;
  max-width: var(--wm-shell-max-width);
  min-height: 100dvh;
  background-color: var(--wm-color-white);
  box-sizing: border-box;
  overflow-x: clip;
}

@media (min-width: 481px) {
  .wm-app-shell {
    border-left: 1px solid var(--wm-color-line);
    border-right: 1px solid var(--wm-color-line);
  }
}

.wm-skip-link {
  position: fixed;
  top: -100px;
  left: 50%;
  transform: translateX(-50%);
  z-index: 50;
  padding: var(--wm-space-2) var(--wm-space-4);
  border-radius: var(--wm-radius-md);
  background-color: var(--wm-color-ink);
  color: var(--wm-color-white);
  font-size: var(--wm-text-label-size);
  line-height: var(--wm-text-label-line);
  font-weight: 600;
  text-decoration: none;
}

.wm-skip-link:focus {
  top: calc(var(--wm-space-2) + var(--wm-safe-area-top));
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: var(--wm-focus-offset);
}

.wm-app-main {
  flex: 1 1 auto;
  width: 100%;
  box-sizing: border-box;
  padding: var(--wm-space-4) var(--wm-gutter) calc(var(--wm-space-6) + var(--wm-safe-area-bottom));
}

.wm-app-main:focus {
  outline: none;
}

.wm-app-main--no-padding {
  padding-top: 0;
  padding-left: 0;
  padding-right: 0;
}

.wm-app-main--with-bottom-nav {
  padding-bottom: calc(
    var(--wm-bottom-nav-height) + var(--wm-safe-area-bottom) + var(--wm-space-6)
  );
}

.wm-app-main--with-sticky-action {
  padding-bottom: calc(
    var(--wm-sticky-action-height) + var(--wm-safe-area-bottom) + var(--wm-space-6)
  );
}

.wm-app-main--with-both-bars {
  padding-bottom: calc(
    var(--wm-bottom-nav-height) + var(--wm-sticky-action-height) + var(--wm-safe-area-bottom) +
      var(--wm-space-6)
  );
}

@media (max-width: 359px) {
  .wm-app-main:not(.wm-app-main--no-padding) {
    padding-left: var(--wm-gutter-narrow);
    padding-right: var(--wm-gutter-narrow);
  }
}
</style>

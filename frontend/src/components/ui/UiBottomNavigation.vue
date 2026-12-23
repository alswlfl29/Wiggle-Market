<script lang="ts">
import type { RouteLocationRaw } from 'vue-router';

export type UiBottomNavIconName =
  | 'home'
  | 'ticketing'
  | 'trade'
  | 'messages'
  | 'my'
  | 'seller-products'
  | 'seller-orders'
  | 'seller-questions'
  | 'seller-profile';

export interface UiBottomNavItem {
  key: string;
  label: string;
  to: RouteLocationRaw;
  icon: UiBottomNavIconName;
  exact?: boolean;
  matchPaths?: string[];
  badgeCount?: number;
  disabled?: boolean;
}

function normalizePath(path: string): string {
  if (!path || path === '/') {
    return '/';
  }
  return path.replace(/\/+$/, '');
}

function matchesPrefix(currentPath: string, targetPath: string, exact = false): boolean {
  const current = normalizePath(currentPath);
  const target = normalizePath(targetPath);

  if (exact || target === '/') {
    return current === target;
  }

  return current === target || current.startsWith(`${target}/`);
}

export function isBottomNavItemActive(
  item: UiBottomNavItem,
  currentPath: string,
  activeKey?: string,
): boolean {
  if (activeKey !== undefined && activeKey !== '') {
    return item.key === activeKey;
  }

  const targetPath = typeof item.to === 'string' ? item.to : (item.to.path ?? '');
  if (targetPath && matchesPrefix(currentPath, targetPath, item.exact)) {
    return true;
  }

  if (item.matchPaths && item.matchPaths.length > 0) {
    return item.matchPaths.some((prefix) => matchesPrefix(currentPath, prefix, false));
  }

  return false;
}
</script>

<script setup lang="ts">
import { computed } from 'vue';
import { RouterLink, useRoute } from 'vue-router';

export interface UiBottomNavigationProps {
  items: UiBottomNavItem[];
  activeKey?: string;
  currentPath?: string;
  ariaLabel?: string;
  fixed?: boolean;
}

const props = withDefaults(defineProps<UiBottomNavigationProps>(), {
  activeKey: undefined,
  currentPath: undefined,
  ariaLabel: '하단 주요 메뉴',
  fixed: true,
});

const emit = defineEmits<{
  select: [item: UiBottomNavItem];
}>();

const route = useRoute();

const resolvedPath = computed(() => props.currentPath ?? route?.path ?? '/');

function isItemActive(item: UiBottomNavItem): boolean {
  return isBottomNavItemActive(item, resolvedPath.value, props.activeKey);
}

function formatBadge(count?: number): string {
  if (!count || count <= 0) {
    return '';
  }
  return count > 99 ? '99+' : String(count);
}

function handleSelect(item: UiBottomNavItem, event: MouseEvent) {
  if (item.disabled) {
    event.preventDefault();
    event.stopPropagation();
    return;
  }
  emit('select', item);
}
</script>

<template>
  <nav
    class="wm-bottom-nav"
    :class="{ 'wm-bottom-nav--fixed': fixed }"
    :aria-label="ariaLabel"
    data-testid="bottom-navigation"
  >
    <ul
      class="wm-bottom-nav__list"
      :style="{ gridTemplateColumns: `repeat(${Math.max(items.length, 1)}, minmax(0, 1fr))` }"
    >
      <li v-for="item in items" :key="item.key" class="wm-bottom-nav__item">
        <RouterLink
          :to="item.to"
          class="wm-bottom-nav__link"
          :class="{
            'wm-bottom-nav__link--active': isItemActive(item),
            'wm-bottom-nav__link--disabled': item.disabled,
          }"
          :aria-current="isItemActive(item) ? 'page' : undefined"
          :aria-disabled="item.disabled ? 'true' : undefined"
          :tabindex="item.disabled ? -1 : undefined"
          :data-nav-key="item.key"
          :data-active="isItemActive(item) ? 'true' : 'false'"
          @click="(event: MouseEvent) => handleSelect(item, event)"
        >
          <span class="wm-bottom-nav__icon-wrap" aria-hidden="true">
            <svg
              v-if="item.icon === 'home'"
              viewBox="0 0 24 24"
              width="22"
              height="22"
              fill="currentColor"
            >
              <path
                d="M11.35 3.43a1 1 0 0 1 1.3 0l7 6.08a1 1 0 0 1 .35.76V19a2 2 0 0 1-2 2h-3.5a1 1 0 0 1-1-1v-4.5h-3V20a1 1 0 0 1-1 1H6a2 2 0 0 1-2-2v-8.73a1 1 0 0 1 .35-.76l7-6.08Z"
              />
            </svg>

            <svg
              v-else-if="item.icon === 'ticketing'"
              viewBox="0 0 24 24"
              width="22"
              height="22"
              fill="currentColor"
            >
              <path
                d="M7 2a1 1 0 0 1 1 1v1h8V3a1 1 0 1 1 2 0v1h1a2 2 0 0 1 2 2v13a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h1V3a1 1 0 0 1 1-1Zm12 8H5v9h14v-9Zm-9.5 2.5a1 1 0 1 1 0 2 1 1 0 0 1 0-2Zm5 0a1 1 0 1 1 0 2 1 1 0 0 1 0-2Zm-5 3.25a1 1 0 1 1 0 2 1 1 0 0 1 0-2Zm5 0a1 1 0 1 1 0 2 1 1 0 0 1 0-2Z"
              />
            </svg>

            <svg
              v-else-if="item.icon === 'trade'"
              viewBox="0 0 24 24"
              width="22"
              height="22"
              fill="currentColor"
            >
              <path
                d="M15.25 4a1 1 0 0 1 .96.73l1.24 4.27H19a1 1 0 1 1 0 2h-.97l-.57 2.29A3.5 3.5 0 0 1 14.07 16H9.93a3.5 3.5 0 0 1-3.39-2.71L5.2 8H4a1 1 0 1 1 0-2h2a1 1 0 0 1 .97.76L7.53 9h7.84l-1.08-3.73A1 1 0 0 1 15.25 4ZM9 17.5a2 2 0 1 1 0 4 2 2 0 0 1 0-4Zm6 0a2 2 0 1 1 0 4 2 2 0 0 1 0-4Z"
              />
            </svg>

            <svg
              v-else-if="item.icon === 'messages'"
              viewBox="0 0 24 24"
              width="22"
              height="22"
              fill="currentColor"
            >
              <path
                d="M5 4h14a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H9.41l-3.7 3.24A1 1 0 0 1 4 20.5V6a2 2 0 0 1 2-2Z"
              />
            </svg>

            <svg
              v-else-if="item.icon === 'seller-products'"
              viewBox="0 0 24 24"
              width="22"
              height="22"
              fill="currentColor"
            >
              <path
                d="M4 5a2 2 0 0 1 2-2h12a2 2 0 0 1 2 2v2a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V5Zm1 5h14v9a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2v-9Zm4.5 2a1 1 0 0 0 0 2h5a1 1 0 1 0 0-2h-5Z"
              />
            </svg>

            <svg
              v-else-if="item.icon === 'seller-orders'"
              viewBox="0 0 24 24"
              width="22"
              height="22"
              fill="currentColor"
            >
              <path
                d="M6 3a2 2 0 0 0-2 2v14.77a1 1 0 0 0 1.55.83L7.5 19.3l2 1.33a1 1 0 0 0 1.1 0l1.4-.93 1.4.93a1 1 0 0 0 1.1 0l2-1.33 1.95 1.3A1 1 0 0 0 20 19.77V5a2 2 0 0 0-2-2H6Zm2.5 5a1 1 0 0 1 1-1h5a1 1 0 1 1 0 2h-5a1 1 0 0 1-1-1Zm0 4a1 1 0 0 1 1-1h5a1 1 0 1 1 0 2h-5a1 1 0 0 1-1-1Zm0 4a1 1 0 0 1 1-1h3a1 1 0 1 1 0 2h-3a1 1 0 0 1-1-1Z"
              />
            </svg>

            <svg
              v-else-if="item.icon === 'seller-questions'"
              viewBox="0 0 24 24"
              width="22"
              height="22"
              fill="currentColor"
            >
              <path
                d="M4 5a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H9.2l-3.6 2.7A.75.75 0 0 1 4.4 15.1V13H6a2 2 0 0 1-2-2V5Zm14.5 3H19a2 2 0 0 1 2 2v5a2 2 0 0 1-2 2h-.5v2.1a.75.75 0 0 1-1.2.6L14.2 17H11a2 2 0 0 1-1.9-1.38l.1-.12H15a3.5 3.5 0 0 0 3.5-3.5V8Z"
              />
            </svg>

            <svg
              v-else-if="item.icon === 'seller-profile'"
              viewBox="0 0 24 24"
              width="22"
              height="22"
              fill="currentColor"
            >
              <path
                d="M5.12 4A2 2 0 0 0 3.2 5.45L2.12 9.2A3 3 0 0 0 5 13h.5v6a2 2 0 0 0 2 2h9a2 2 0 0 0 2-2v-6h.5a3 3 0 0 0 2.88-3.8l-1.08-3.75A2 2 0 0 0 18.88 4H5.12ZM10 15h4v4h-4v-4Z"
              />
            </svg>

            <svg v-else viewBox="0 0 24 24" width="22" height="22" fill="currentColor">
              <path
                d="M12 4a4 4 0 1 1 0 8 4 4 0 0 1 0-8Zm0 10c4.42 0 8 2.01 8 4.5V20a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1v-1.5c0-2.49 3.58-4.5 8-4.5Z"
              />
            </svg>

            <span
              v-if="item.badgeCount && item.badgeCount > 0"
              class="wm-bottom-nav__badge"
              :aria-label="`새 알림 ${formatBadge(item.badgeCount)}건`"
            >
              {{ formatBadge(item.badgeCount) }}
            </span>
          </span>

          <span class="wm-bottom-nav__label">{{ item.label }}</span>
        </RouterLink>
      </li>
    </ul>
  </nav>
</template>

<style scoped>
.wm-bottom-nav {
  width: 100%;
  box-sizing: border-box;
  background-color: var(--wm-color-white);
  border-top: 1px solid var(--wm-color-line);
  padding-bottom: var(--wm-safe-area-bottom);
  z-index: var(--wm-z-bottom-nav);
}

.wm-bottom-nav--fixed {
  position: fixed;
  bottom: 0;
  left: 50%;
  transform: translateX(-50%);
  max-width: var(--wm-shell-max-width);
}

.wm-bottom-nav__list {
  display: grid;
  margin: 0;
  padding: 4px 4px 6px;
  list-style: none;
  min-height: var(--wm-bottom-nav-height);
  box-sizing: border-box;
}

.wm-bottom-nav__item {
  min-width: 0;
  display: flex;
}

.wm-bottom-nav__link {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 2px;
  width: 100%;
  min-width: var(--wm-touch-min);
  min-height: 52px;
  padding: 4px 2px;
  border-radius: var(--wm-radius-md);
  text-decoration: none;
  color: var(--wm-color-sub);
  user-select: none;
  transition:
    color var(--wm-transition-fast),
    background-color var(--wm-transition-fast),
    opacity var(--wm-transition-fast);
}

.wm-bottom-nav__link:hover:not(.wm-bottom-nav__link--disabled) {
  background-color: var(--wm-color-soft);
}

.wm-bottom-nav__link:active:not(.wm-bottom-nav__link--disabled) .wm-bottom-nav__icon-wrap {
  opacity: 0.5;
}

.wm-bottom-nav__link:focus-visible {
  outline: var(--wm-focus-width) solid var(--wm-color-focus-ring);
  outline-offset: -2px;
}

.wm-bottom-nav__icon-wrap {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border-radius: var(--wm-radius-full);
  transition:
    background-color var(--wm-transition-fast),
    color var(--wm-transition-fast),
    opacity var(--wm-transition-fast);
}

.wm-bottom-nav__label {
  display: block;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: var(--wm-text-caption-size);
  line-height: 16px;
  font-weight: 500;
  letter-spacing: -0.01em;
}

/* Active state: Siltstone Nav tokens + non-color cues (bold label + surface circle + aria-current) */
.wm-bottom-nav__link--active {
  color: var(--wm-color-nav-active-label);
}

.wm-bottom-nav__link--active .wm-bottom-nav__icon-wrap {
  background-color: var(--wm-color-nav-active-bg);
  color: var(--wm-color-nav-active-icon);
}

.wm-bottom-nav__link--active .wm-bottom-nav__label {
  font-weight: 700;
}

.wm-bottom-nav__link--disabled {
  color: var(--wm-color-muted);
  cursor: not-allowed;
  opacity: 0.5;
}

.wm-bottom-nav__badge {
  position: absolute;
  top: 0;
  right: -4px;
  min-width: 16px;
  height: 16px;
  padding: 0 4px;
  border-radius: var(--wm-radius-full);
  background-color: var(--wm-color-error);
  color: var(--wm-color-white);
  font-size: 10px;
  line-height: 16px;
  font-weight: 700;
  text-align: center;
  box-sizing: border-box;
}

@media (max-width: 359px) {
  .wm-bottom-nav__list {
    padding: 4px 2px 6px;
  }

  .wm-bottom-nav__label {
    font-size: 11px;
  }
}
</style>

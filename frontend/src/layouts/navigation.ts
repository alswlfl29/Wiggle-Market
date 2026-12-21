import type {
  UiBottomNavItem,
  UiTopNavigationAlign,
  UiTopNavigationVariant,
} from '../components/ui';

export const APP_BOTTOM_NAV_ITEMS: UiBottomNavItem[] = [
  {
    key: 'home',
    label: '홈',
    to: '/',
    icon: 'home',
    exact: true,
  },
  {
    key: 'ticketing',
    label: '티켓팅',
    to: '/ticketing',
    icon: 'ticketing',
    matchPaths: ['/ticketing'],
  },
  {
    key: 'trade',
    label: '나눔·중고',
    to: '/trades',
    icon: 'trade',
    matchPaths: ['/trades'],
  },
  {
    key: 'messages',
    label: '쪽지',
    to: '/messages',
    icon: 'messages',
    matchPaths: ['/messages'],
  },
  {
    key: 'my',
    label: '마이',
    to: '/my',
    icon: 'my',
    matchPaths: ['/my', '/orders', '/seller'],
  },
];

declare module 'vue-router' {
  interface RouteMeta {
    title?: string;
    description?: string;
    showTopNav?: boolean;
    showBack?: boolean;
    backTo?: string;
    preferHistoryBack?: boolean;
    topNavAlign?: UiTopNavigationAlign;
    topNavVariant?: UiTopNavigationVariant;
    showBottomNav?: boolean;
    hasStickyAction?: boolean;
    navKey?: string;
  }
}

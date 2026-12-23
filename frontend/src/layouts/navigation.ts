import type {
  UiBottomNavItem,
  UiTopNavigationAlign,
  UiTopNavigationVariant,
} from '../components/ui';

export type AppNavMode = 'member' | 'seller';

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
    matchPaths: ['/my', '/orders'],
  },
];

export const SELLER_BOTTOM_NAV_ITEMS: UiBottomNavItem[] = [
  {
    key: 'seller-products',
    label: '상품',
    to: '/seller',
    icon: 'seller-products',
    exact: true,
  },
  {
    key: 'seller-orders',
    label: '주문',
    to: '/seller/orders',
    icon: 'seller-orders',
    matchPaths: ['/seller/orders'],
  },
  {
    key: 'seller-questions',
    label: 'Q&A',
    to: '/seller/questions',
    icon: 'seller-questions',
    matchPaths: ['/seller/questions'],
  },
  {
    key: 'seller-profile',
    label: '업체 정보',
    to: '/seller/profile',
    icon: 'seller-profile',
    matchPaths: ['/seller/profile'],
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
    navMode?: AppNavMode;
    navKey?: string;
  }
}

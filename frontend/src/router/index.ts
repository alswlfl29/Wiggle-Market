import { createRouter, createWebHistory } from 'vue-router';
import '../layouts/navigation';

export default createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    {
      path: '/',
      name: 'home',
      component: () => import('../views/BootstrapView.vue'),
      meta: {
        title: '꼬물장터',
        topNavAlign: 'left',
        showBack: false,
        showBottomNav: true,
        navKey: 'home',
      },
    },
    {
      path: '/ticketing',
      name: 'ticketing',
      component: () => import('../views/RouteShellView.vue'),
      meta: {
        title: '티켓팅',
        description: '오늘 오픈하는 육아용품 티켓팅 목록 영역입니다.',
        showBack: true,
        backTo: '/',
        showBottomNav: true,
        navKey: 'ticketing',
      },
    },
    {
      path: '/ticketing/:id',
      name: 'ticketing-detail',
      component: () => import('../views/RouteShellView.vue'),
      meta: {
        title: '상품 상세',
        description: '상품 상세 정보와 하단 고정 구매 액션 영역입니다.',
        showBack: true,
        backTo: '/ticketing',
        showBottomNav: false,
        hasStickyAction: true,
        navKey: 'ticketing',
      },
    },
    {
      path: '/trades',
      name: 'trades',
      component: () => import('../views/RouteShellView.vue'),
      meta: {
        title: '나눔·중고',
        description: '우리 동네 나눔·중고 거래 목록 영역입니다.',
        showBack: true,
        backTo: '/',
        showBottomNav: true,
        navKey: 'trade',
      },
    },
    {
      path: '/messages',
      name: 'messages',
      component: () => import('../views/RouteShellView.vue'),
      meta: {
        title: '쪽지',
        description: '판매·나눔 및 구매 대화 목록 영역입니다.',
        showBack: true,
        backTo: '/',
        showBottomNav: true,
        navKey: 'messages',
      },
    },
    {
      path: '/my',
      name: 'my',
      component: () => import('../views/RouteShellView.vue'),
      meta: {
        title: '마이페이지',
        description: '내 정보, 주문, 판매 관리 메뉴 영역입니다.',
        showBack: true,
        backTo: '/',
        showBottomNav: true,
        navKey: 'my',
      },
    },
  ],
});

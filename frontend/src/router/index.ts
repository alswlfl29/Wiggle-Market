import { createRouter, createWebHistory } from 'vue-router';
import '../layouts/navigation';

export default createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  scrollBehavior(to, from, savedPosition) {
    if (savedPosition) {
      return savedPosition;
    }
    if (to.hash) {
      return { el: to.hash };
    }
    if (to.path === from.path) {
      return false;
    }
    return { top: 0, left: 0 };
  },
  routes: [
    {
      path: '/',
      name: 'home',
      component: () => import('../views/HomeView.vue'),
      meta: {
        title: '꼬물장터',
        showTopNav: false,
        showBack: false,
        showBottomNav: true,
        navKey: 'home',
      },
    },
    {
      path: '/ticketing',
      name: 'ticketing',
      component: () => import('../views/TicketingListView.vue'),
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
      component: () => import('../views/TicketingDetailView.vue'),
      meta: {
        title: '상품 상세',
        description: '상품 상세 정보와 하단 고정 구매 액션 영역입니다.',
        showBack: true,
        backTo: '/ticketing',
        preferHistoryBack: true,
        showBottomNav: false,
        hasStickyAction: true,
        navKey: 'ticketing',
      },
    },
    {
      path: '/ticketing/:id/order',
      name: 'ticketing-order',
      component: () => import('../views/TicketingOrderEntryView.vue'),
      meta: {
        title: '배송지 입력',
        description: '확보된 재고와 기한으로 배송지 입력에 진입하는 영역입니다.',
        showBack: true,
        showBottomNav: false,
        hasStickyAction: false,
        navKey: 'ticketing',
      },
    },
    {
      path: '/ticketing/:id/order/confirm',
      name: 'ticketing-order-confirm',
      component: () => import('../views/TicketingOrderEntryView.vue'),
      meta: { title: '주문 확인', showBack: true, showBottomNav: false, navKey: 'ticketing' },
    },
    {
      path: '/ticketing/:id/questions/new',
      name: 'ticketing-question-create',
      component: () => import('../views/TicketingQuestionCreateView.vue'),
      meta: {
        title: '상품 문의 작성',
        description: '판매업체에 비공개 상품 문의를 작성하는 영역입니다.',
        showBack: true,
        showBottomNav: false,
        hasStickyAction: true,
        navKey: 'ticketing',
      },
    },
    {
      path: '/ticketing/:id/questions/:questionId',
      name: 'ticketing-question-detail',
      component: () => import('../views/TicketingQuestionDetailView.vue'),
      meta: {
        title: '내 문의 상세',
        description: '내가 작성한 비공개 상품 문의와 답변을 확인·수정·삭제하는 영역입니다.',
        showBack: true,
        showBottomNav: false,
        hasStickyAction: true,
        navKey: 'ticketing',
      },
    },
    {
      path: '/login',
      name: 'login',
      component: () => import('../views/LoginView.vue'),
      meta: {
        title: '로그인',
        description: '네이버 로그인 및 회원 가입 진입 영역입니다.',
        showBack: true,
        showBottomNav: false,
      },
    },
    {
      path: '/auth/callback',
      name: 'auth-callback',
      component: () => import('../views/AuthCallbackView.vue'),
      meta: {
        title: '로그인 확인',
        showTopNav: false,
        showBack: false,
        showBottomNav: false,
      },
    },
    {
      path: '/signup/member',
      name: 'signup-member',
      component: () => import('../views/MemberSignupView.vue'),
      meta: {
        title: '회원 정보 입력',
        description: '일반 회원 활동 정보 입력 및 가입 영역입니다.',
        showBack: true,
        backTo: '/login',
        showBottomNav: false,
      },
    },
    {
      path: '/seller/login',
      name: 'seller-login',
      component: () => import('../views/SellerLoginView.vue'),
      meta: {
        title: '판매업체 로그인',
        description: '판매업체 로그인 및 입점 가입 진입 영역입니다.',
        showBack: true,
        backTo: '/login',
        showBottomNav: false,
      },
    },
    {
      path: '/signup/seller',
      name: 'signup-seller',
      component: () => import('../views/SellerSignupView.vue'),
      meta: {
        title: '업체 회원 가입',
        description: '판매자 정보, 스토어 정보 입력 및 가입 완료 영역입니다.',
        showBack: true,
        backTo: '/seller/login',
        showBottomNav: false,
      },
    },
    {
      path: '/seller',
      name: 'seller-home',
      component: () => import('../views/RouteShellView.vue'),
      meta: {
        title: '업체 관리',
        description: '판매 상품, 주문 및 문의 관리 영역입니다.',
        showBack: true,
        backTo: '/',
        showBottomNav: false,
      },
    },
    {
      path: '/seller/products/new',
      name: 'seller-product-create',
      component: () => import('../views/RouteShellView.vue'),
      meta: {
        title: '상품 등록',
        description: '판매 상품 등록 및 인증 확인 영역입니다.',
        showBack: true,
        backTo: '/seller',
        showBottomNav: false,
      },
    },
    {
      path: '/orders',
      name: 'orders',
      component: () => import('../views/OrderListView.vue'),
      meta: {
        title: '내 주문 내역',
        description: '진행 중 및 완료된 티켓팅 주문 목록 영역입니다.',
        showBack: true,
        backTo: '/my',
        showBottomNav: true,
        navKey: 'my',
      },
    },
    {
      path: '/orders/:orderId',
      name: 'order-detail',
      component: () => import('../views/OrderDetailView.vue'),
      meta: {
        title: '주문 상세',
        description: '주문 당시 스냅샷, 본인 배송지, 결제·취소 상태 확인 영역입니다.',
        showBack: true,
        backTo: '/orders',
        preferHistoryBack: true,
        showBottomNav: false,
        hasStickyAction: true,
        navKey: 'my',
      },
    },
    {
      path: '/orders/:orderId/payment',
      name: 'order-payment',
      component: () => import('../views/RouteShellView.vue'),
      meta: {
        title: '결제 진행',
        description: '테스트 결제 진행 및 결과 확인 영역입니다.',
        showBack: true,
        backTo: '/orders',
        preferHistoryBack: true,
        showBottomNav: false,
        navKey: 'my',
      },
    },
    {
      path: '/orders/:orderId/cancel',
      name: 'order-cancel',
      component: () => import('../views/RouteShellView.vue'),
      meta: {
        title: '전체 취소',
        description: '주문 전체 취소 처리 및 상태 확인 영역입니다.',
        showBack: true,
        backTo: '/orders',
        preferHistoryBack: true,
        showBottomNav: false,
        navKey: 'my',
      },
    },
    {
      path: '/trades',
      name: 'trades',
      component: () => import('../views/TradeListView.vue'),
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
      path: '/trades/new',
      name: 'trade-create',
      component: () => import('../views/RouteShellView.vue'),
      meta: {
        title: '나눔·중고 등록',
        description: '사용하지 않는 육아용품 나눔·중고 등록 영역입니다.',
        showBack: true,
        backTo: '/trades',
        showBottomNav: false,
        navKey: 'trade',
      },
    },
    {
      path: '/trades/:id',
      name: 'trade-detail',
      component: () => import('../views/RouteShellView.vue'),
      meta: {
        title: '물품 상세',
        description: '우리 동네 나눔·중고 물품 상세 영역입니다.',
        showBack: true,
        backTo: '/trades',
        preferHistoryBack: true,
        showBottomNav: false,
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

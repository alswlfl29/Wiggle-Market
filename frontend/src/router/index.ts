import {
  createRouter,
  createWebHistory,
  type RouteLocationNormalized,
  type RouteLocationRaw,
} from 'vue-router';
import { setOverlayNavigationGuard } from '../components/ui/overlay';
import { ensureAuthSession } from '../features/auth/composables/useAuthSession';
import type { MemberRole } from '../features/auth/types';
import {
  parseAuthCallbackLocation,
  resolveReturnToForRole,
  sanitizeInternalPath,
} from '../features/auth/utils/returnTo';
import { getActiveOrderReservationForSale } from '../features/ticketing/store/orderReservationStore';
import {
  installHistoryNavigation,
  isAppRouterNavigating,
  isOrderCancelCompleted,
  isOrderFlowTerminated,
  isSaleOrderConsumed,
} from '../lib/navigation';
import '../layouts/navigation';

const AUTH_ROUTE_PATHS = new Set([
  '/login',
  '/seller/login',
  '/auth/callback',
  '/oauth/callback',
  '/signup/member',
  '/signup/seller',
]);

const CALLBACK_ROUTE_NAMES = new Set([
  'order-payment-success',
  'order-payment-fail',
  'order-payment-success-recover',
  'order-payment-fail-recover',
]);

export function isAuthRoutePath(path: string): boolean {
  return AUTH_ROUTE_PATHS.has(path);
}

export function isSellerRoutePath(path: string): boolean {
  return (path === '/seller' || path.startsWith('/seller/')) && path !== '/seller/login';
}

export function isAdminRoutePath(path: string): boolean {
  return path === '/admin' || path.startsWith('/admin/');
}

export function resolveRoleRouteRedirect(
  toPath: string,
  _toFullPath: string,
  role: MemberRole | null | undefined,
): RouteLocationRaw | null {
  if (isAuthRoutePath(toPath)) {
    return null;
  }

  if (isSellerRoutePath(toPath)) {
    if (role === 'MEMBER') {
      return '/';
    }
    if (role === 'ADMIN') {
      return '/my';
    }
    return null;
  }

  if (isAdminRoutePath(toPath)) {
    if (role === 'SELLER') {
      return '/seller';
    }
    if (role === 'MEMBER') {
      return '/';
    }
    return null;
  }

  if (role === 'SELLER') {
    return '/seller';
  }

  return null;
}

function hasCallbackExchangeParams(to: RouteLocationNormalized): boolean {
  const rawSearch = new URLSearchParams(
    Object.entries(to.query).flatMap(([k, v]) => (typeof v === 'string' ? [[k, v]] : [])),
  ).toString();
  const { exchangeCode, errorCode } = parseAuthCallbackLocation(to.hash ?? '', rawSearch);
  return Boolean(exchangeCode || errorCode);
}

/**
 * 단방향 플로우(인증·OAuth 콜백, 만료된 주문서, 완료/종료된 결제·취소)에 대한
 * 뒤로가기/직접 재진입을 감지해 안전한 경로로 `replace` 리다이렉트한다.
 */
export function resolveOneWayFlowRedirect(
  to: Pick<RouteLocationNormalized, 'path' | 'name' | 'params' | 'query' | 'hash'>,
  from: Pick<RouteLocationNormalized, 'path' | 'name' | 'matched'> | null,
  member: { role: MemberRole } | null | undefined,
): RouteLocationRaw | null {
  const isSpaNavigation = Boolean(from && from.matched && from.matched.length > 0);

  // 1. 로그인 / OAuth 콜백 / 가입 경로: 이미 인증된 사용자의 뒤로가기 재진입 차단
  if (member) {
    if (to.path === '/login' || to.path === '/seller/login') {
      const safeReturnTo = sanitizeInternalPath(to.query.redirect ?? to.query.return_to);
      return { path: resolveReturnToForRole(member.role, safeReturnTo), replace: true };
    }
    if (to.path === '/auth/callback' || to.path === '/oauth/callback') {
      if (!hasCallbackExchangeParams(to as RouteLocationNormalized)) {
        return { path: resolveReturnToForRole(member.role, null), replace: true };
      }
    }
    if (to.path === '/signup/member' || to.path === '/signup/seller') {
      return { path: resolveReturnToForRole(member.role, null), replace: true };
    }
  }

  // 2. 만료/소비된 주문서(B04/B05) 재진입 차단
  if (to.name === 'ticketing-order' || to.name === 'ticketing-order-confirm') {
    const saleId = String(to.params.id ?? '');
    if (saleId && !getActiveOrderReservationForSale(saleId) && isSaleOrderConsumed(saleId)) {
      return { path: `/ticketing/${encodeURIComponent(saleId)}`, replace: true };
    }
  }

  // 3. 이미 완료/취소/종료된 결제 진행·콜백 화면 SPA 재진입 차단
  // (주소창 직접 입력/새로고침 초기 진입은 서버 최신 상태 조회로 판단한다.)
  if (
    isSpaNavigation &&
    (to.name === 'order-payment' ||
      to.name === 'order-payment-success' ||
      to.name === 'order-payment-fail')
  ) {
    const orderId = String(to.params.orderId ?? '');
    if (orderId && isOrderFlowTerminated(orderId)) {
      const fromCallbackToFailedNotice =
        to.name === 'order-payment' &&
        to.query.phase === 'failed' &&
        typeof from?.name === 'string' &&
        CALLBACK_ROUTE_NAMES.has(from.name);
      if (!fromCallbackToFailedNotice) {
        return { path: `/orders/${encodeURIComponent(orderId)}`, replace: true };
      }
    }
  }

  // 4. 이미 취소 완료된 주문 취소 화면 SPA 재진입 차단
  if (isSpaNavigation && to.name === 'order-cancel') {
    const orderId = String(to.params.orderId ?? '');
    if (orderId && isOrderCancelCompleted(orderId)) {
      return { path: `/orders/${encodeURIComponent(orderId)}`, replace: true };
    }
  }

  return null;
}

const router = createRouter({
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
        showTopNav: false,
        showBack: false,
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
        oneWayFlow: true,
      },
    },
    {
      path: '/oauth/callback',
      name: 'oauth-callback',
      component: () => import('../views/AuthCallbackView.vue'),
      meta: {
        title: '로그인 확인',
        showTopNav: false,
        showBack: false,
        showBottomNav: false,
        oneWayFlow: true,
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
      component: () => import('../views/SellerSalesView.vue'),
      meta: {
        title: '꼬물장터',
        showTopNav: false,
        showBack: false,
        showBottomNav: true,
        navMode: 'seller',
        navKey: 'seller-products',
      },
    },
    {
      path: '/seller/orders',
      name: 'seller-orders',
      component: () => import('../views/SellerSalesView.vue'),
      meta: {
        title: '주문 관리',
        showTopNav: false,
        showBack: false,
        showBottomNav: true,
        navMode: 'seller',
        navKey: 'seller-orders',
      },
    },
    {
      path: '/seller/questions',
      name: 'seller-questions',
      component: () => import('../views/SellerSalesView.vue'),
      meta: {
        title: 'Q&A 관리',
        showTopNav: false,
        showBack: false,
        showBottomNav: true,
        navMode: 'seller',
        navKey: 'seller-questions',
      },
    },
    {
      path: '/seller/profile',
      name: 'seller-profile',
      component: () => import('../views/SellerProfileView.vue'),
      meta: {
        title: '업체 정보',
        description: '판매업체 공개 스토어 정보와 비공개 판매자 정보를 조회·수정하는 영역입니다.',
        showTopNav: true,
        showBack: false,
        showBottomNav: true,
        navMode: 'seller',
        navKey: 'seller-profile',
      },
    },
    {
      path: '/seller/sales/:saleId/orders',
      name: 'seller-sale-orders',
      component: () => import('../views/SellerSaleOrdersView.vue'),
      meta: {
        title: '이 상품의 주문',
        showBack: true,
        backTo: '/seller/orders',
        preferHistoryBack: true,
        showBottomNav: false,
        navMode: 'seller',
        navKey: 'seller-orders',
      },
    },
    {
      path: '/seller/sales/:saleId/orders/:orderId',
      name: 'seller-sale-order-detail',
      component: () => import('../views/SellerOrderDetailView.vue'),
      meta: {
        title: '주문 상세',
        showBack: true,
        backTo: '/seller/orders',
        preferHistoryBack: true,
        showBottomNav: false,
        navMode: 'seller',
        navKey: 'seller-orders',
      },
    },
    {
      path: '/seller/sales/:saleId/questions',
      name: 'seller-sale-questions',
      component: () => import('../views/SellerSaleQuestionsView.vue'),
      meta: {
        title: '이 판매글의 Q&A',
        showBack: true,
        backTo: '/seller/questions',
        preferHistoryBack: true,
        showBottomNav: false,
        navMode: 'seller',
        navKey: 'seller-questions',
      },
    },
    {
      path: '/seller/sales/:saleId/questions/:questionId',
      name: 'seller-sale-question-detail',
      component: () => import('../views/SellerQuestionDetailView.vue'),
      meta: {
        title: 'Q&A 답변',
        showBack: true,
        backTo: '/seller/questions',
        preferHistoryBack: true,
        showBottomNav: false,
        navMode: 'seller',
        navKey: 'seller-questions',
      },
    },
    {
      path: '/seller/sales/:saleId/edit',
      name: 'seller-sale-edit',
      component: () => import('../views/SellerProductCreateView.vue'),
      meta: {
        title: '상품 수정',
        description: '판매 시작 전 본인 상품·판매 정보를 수정하는 영역입니다.',
        showTopNav: false,
        showBack: true,
        backTo: '/seller',
        preferHistoryBack: true,
        showBottomNav: false,
        hasStickyAction: true,
        navMode: 'seller',
        navKey: 'seller-products',
      },
    },
    {
      path: '/seller/products/new',
      name: 'seller-product-create',
      component: () => import('../views/SellerProductCreateView.vue'),
      meta: {
        title: '상품 등록',
        description: '판매 상품 등록 및 인증 확인 영역입니다.',
        showTopNav: false,
        showBack: true,
        backTo: '/seller',
        showBottomNav: false,
        hasStickyAction: true,
        navMode: 'seller',
        navKey: 'seller-products',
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
      path: '/orders/payment/success',
      name: 'order-payment-success-recover',
      component: () => import('../views/OrderPaymentCallbackView.vue'),
      meta: {
        title: '결제 결과 확인',
        description: '테스트 결제 성공 복귀 후 서버 승인 확인 영역입니다.',
        showBack: true,
        backTo: '/orders',
        oneWayFlow: true,
        showBottomNav: false,
        navKey: 'my',
      },
    },
    {
      path: '/orders/payment/fail',
      name: 'order-payment-fail-recover',
      component: () => import('../views/OrderPaymentCallbackView.vue'),
      meta: {
        title: '결제 중단 확인',
        description: '테스트 결제 중단·실패 복귀 후 서버 결과 확인 영역입니다.',
        showBack: true,
        backTo: '/orders',
        oneWayFlow: true,
        showBottomNav: false,
        navKey: 'my',
      },
    },
    {
      path: '/orders/:orderId/payment',
      name: 'order-payment',
      component: () => import('../views/OrderPaymentView.vue'),
      meta: {
        title: '결제 진행',
        description: '테스트 결제 진행 및 결과 확인 영역입니다.',
        showBack: true,
        backTo: '/orders',
        oneWayFlow: true,
        showBottomNav: false,
        hasStickyAction: true,
        navKey: 'my',
      },
    },
    {
      path: '/orders/:orderId/payment/success',
      name: 'order-payment-success',
      component: () => import('../views/OrderPaymentCallbackView.vue'),
      meta: {
        title: '결제 결과 확인',
        description: '테스트 결제 성공 복귀 후 서버 승인 확인 영역입니다.',
        showBack: true,
        backTo: '/orders',
        oneWayFlow: true,
        showBottomNav: false,
        hasStickyAction: true,
        navKey: 'my',
      },
    },
    {
      path: '/orders/:orderId/payment/fail',
      name: 'order-payment-fail',
      component: () => import('../views/OrderPaymentCallbackView.vue'),
      meta: {
        title: '결제 중단 확인',
        description: '테스트 결제 중단·실패 복귀 후 서버 결과 확인 영역입니다.',
        showBack: true,
        backTo: '/orders',
        oneWayFlow: true,
        showBottomNav: false,
        hasStickyAction: true,
        navKey: 'my',
      },
    },
    {
      path: '/orders/:orderId/cancel',
      name: 'order-cancel',
      component: () => import('../views/OrderCancelView.vue'),
      meta: {
        title: '전체 취소',
        description: '주문 전체 취소 처리 및 상태 확인 영역입니다.',
        showBack: true,
        backTo: '/orders',
        oneWayFlow: true,
        showBottomNav: false,
        hasStickyAction: true,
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
        showTopNav: false,
        showBack: false,
        backTo: '/',
        showBottomNav: true,
        navKey: 'trade',
      },
    },
    {
      path: '/trades/new',
      name: 'trade-create',
      component: () => import('../views/TradeWriteView.vue'),
      meta: {
        title: '나눔·중고 등록',
        description: '사용하지 않는 육아용품 나눔·중고 등록 영역입니다.',
        showBack: true,
        backTo: '/trades',
        showBottomNav: false,
        hasStickyAction: true,
        navKey: 'trade',
      },
    },
    {
      path: '/trades/:id',
      name: 'trade-detail',
      component: () => import('../views/TradeDetailView.vue'),
      meta: {
        title: '나눔·중고 상세',
        description: '우리 동네 나눔·중고 물품 상세 영역입니다.',
        showBack: true,
        backTo: '/trades',
        preferHistoryBack: true,
        showBottomNav: false,
        hasStickyAction: true,
        navKey: 'trade',
      },
    },
    {
      path: '/trades/:id/contact',
      name: 'trade-contact',
      component: () => import('../views/TradeContactView.vue'),
      meta: {
        title: '쪽지로 거래 협의',
        description: '쪽지로 거래 장소와 시간을 협의하기 전 안내 영역입니다.',
        showBack: true,
        preferHistoryBack: true,
        showBottomNav: false,
        hasStickyAction: true,
        navKey: 'trade',
      },
    },
    {
      path: '/trades/:id/edit',
      name: 'trade-edit',
      component: () => import('../views/TradeWriteView.vue'),
      meta: {
        title: '나눔·중고 수정',
        description: '나눔·중고 게시글 수정 및 삭제 확인 영역입니다.',
        showBack: true,
        preferHistoryBack: true,
        showBottomNav: false,
        hasStickyAction: true,
        navKey: 'trade',
      },
    },
    {
      path: '/trades/:id/report',
      name: 'trade-report',
      component: () => import('../views/ReportCreateView.vue'),
      meta: {
        title: '신고 접수',
        description: '나눔·중고 게시글 신고 접수 영역입니다.',
        showBack: true,
        preferHistoryBack: true,
        showBottomNav: false,
        hasStickyAction: true,
        navKey: 'trade',
      },
    },
    {
      path: '/reports/complete',
      name: 'report-complete',
      component: () => import('../views/ReportCompleteView.vue'),
      meta: {
        title: '신고 접수 완료',
        description: '신고 접수 완료 및 안내 영역입니다.',
        showBack: true,
        backTo: '/my/reports',
        oneWayFlow: true,
        showBottomNav: false,
        hasStickyAction: true,
        navKey: 'my',
      },
    },
    {
      path: '/messages',
      name: 'messages',
      component: () => import('../views/MessagesView.vue'),
      meta: {
        title: '쪽지',
        description: '판매·나눔 및 구매 대화 목록 영역입니다.',
        showTopNav: false,
        showBack: true,
        backTo: '/',
        showBottomNav: true,
        navKey: 'messages',
      },
    },
    {
      path: '/messages/:conversationId',
      name: 'message-detail',
      component: () => import('../views/MessageDetailView.vue'),
      meta: {
        title: '쪽지 대화',
        description: '거래 상대와 약속을 정하는 쪽지 대화방 영역입니다.',
        showBack: true,
        backTo: '/messages',
        preferHistoryBack: true,
        showBottomNav: false,
        navKey: 'messages',
      },
    },
    {
      path: '/messages/:conversationId/report',
      name: 'message-report',
      component: () => import('../views/ReportCreateView.vue'),
      meta: {
        title: '신고 접수',
        description: '쪽지 대화 신고 접수 영역입니다.',
        showBack: true,
        preferHistoryBack: true,
        showBottomNav: false,
        hasStickyAction: true,
        navKey: 'messages',
      },
    },
    {
      path: '/messages/:conversationId/confirm',
      name: 'trade-confirm',
      component: () => import('../views/TradeConfirmView.vue'),
      meta: {
        title: '거래 확정',
        description: '대화 상대를 거래 상대로 확정하는 화면입니다.',
        showBack: true,
        preferHistoryBack: true,
        showBottomNav: false,
        hasStickyAction: true,
        navKey: 'messages',
      },
    },
    {
      path: '/messages/:conversationId/reservation',
      name: 'trade-reservation',
      component: () => import('../views/TradeReservationView.vue'),
      meta: {
        title: '예약 중',
        description: '현재 진행 중인 예약 안내 및 상태 변경 진입 화면입니다.',
        showBack: true,
        preferHistoryBack: true,
        showBottomNav: false,
        hasStickyAction: true,
        navKey: 'messages',
      },
    },
    {
      path: '/messages/:conversationId/complete',
      name: 'trade-complete',
      component: () => import('../views/TradeCompleteView.vue'),
      meta: {
        title: '거래 완료',
        description: '거래 완료 결과 안내 화면입니다.',
        showBack: true,
        preferHistoryBack: true,
        showBottomNav: false,
        hasStickyAction: true,
        navKey: 'messages',
      },
    },
    {
      path: '/messages/:conversationId/cancel-confirm',
      name: 'trade-cancel-confirm',
      component: () => import('../views/TradeCancelConfirmView.vue'),
      meta: {
        title: '예약 취소 확인',
        description: '예약 취소 전 재확인 화면입니다.',
        showBack: true,
        preferHistoryBack: true,
        showBottomNav: false,
        hasStickyAction: true,
        navKey: 'messages',
      },
    },
    {
      path: '/messages/:conversationId/complete-confirm',
      name: 'trade-complete-confirm',
      component: () => import('../views/TradeCompleteConfirmView.vue'),
      meta: {
        title: '거래 완료 확인',
        description: '직거래 완료 전 재확인 화면입니다.',
        showBack: true,
        preferHistoryBack: true,
        showBottomNav: false,
        hasStickyAction: true,
        navKey: 'messages',
      },
    },
    {
      path: '/my',
      name: 'my',
      component: () => import('../views/MyPageView.vue'),
      meta: {
        title: '마이페이지',
        description: '내 정보, 주문, 판매 관리 메뉴 영역입니다.',
        showTopNav: false,
        showBack: false,
        backTo: '/',
        showBottomNav: true,
        navKey: 'my',
      },
    },
    {
      path: '/my/posts',
      name: 'my-posts',
      component: () => import('../views/MyTradePostsView.vue'),
      meta: {
        title: '내 게시글',
        description: '내가 등록한 판매·나눔 게시글 목록 영역입니다.',
        showBack: true,
        backTo: '/my',
        showBottomNav: true,
        navKey: 'my',
      },
    },
    {
      path: '/my/trades',
      name: 'my-trades',
      component: () => import('../views/MyTradesView.vue'),
      meta: {
        title: '나의 거래',
        description: '예약 확정·취소·완료 거래 이력 영역입니다.',
        showBack: true,
        backTo: '/my',
        showBottomNav: true,
        navKey: 'my',
      },
    },
    {
      path: '/my/profile',
      name: 'my-profile',
      component: () => import('../views/MemberProfileView.vue'),
      meta: {
        title: '내 프로필',
        description: '닉네임과 활동지역을 관리하는 영역입니다.',
        showBack: true,
        backTo: '/my',
        showBottomNav: false,
        navKey: 'my',
      },
    },
    {
      path: '/my/reports',
      name: 'my-reports',
      component: () => import('../views/MyReportsView.vue'),
      meta: {
        title: '내 신고',
        description: '본인이 접수한 개인 거래 신고 내역 확인 영역입니다.',
        showBack: true,
        backTo: '/my',
        showBottomNav: false,
        navKey: 'my',
      },
    },
    {
      path: '/my/reports/:reportId',
      name: 'my-report-detail',
      component: () => import('../views/MyReportDetailView.vue'),
      meta: {
        title: '신고 상세',
        description: '본인이 접수한 개인 거래 신고 상세 영역입니다.',
        showBack: true,
        backTo: '/my/reports',
        preferHistoryBack: true,
        showBottomNav: false,
        navKey: 'my',
      },
    },
    {
      path: '/admin/reports',
      name: 'admin-reports',
      component: () => import('../views/RouteShellView.vue'),
      meta: {
        title: '신고 관리',
        description: '관리자 개인 거래 신고 조회 전용 영역입니다.',
        showBack: true,
        backTo: '/my',
        showBottomNav: false,
        navKey: 'my',
      },
    },
    {
      path: '/admin/sellers',
      name: 'admin-sellers',
      component: () => import('../views/RouteShellView.vue'),
      meta: {
        title: '업체 관리',
        description: '관리자 판매업체 정보 조회 전용 영역입니다.',
        showBack: true,
        backTo: '/my',
        showBottomNav: false,
        navKey: 'my',
      },
    },
  ],
});

installHistoryNavigation(router);
setOverlayNavigationGuard(isAppRouterNavigating);

router.beforeEach(async (to, from) => {
  const member = await ensureAuthSession();
  const oneWayRedirect = resolveOneWayFlowRedirect(to, from, member);
  if (oneWayRedirect) {
    return oneWayRedirect;
  }
  if (isAuthRoutePath(to.path)) {
    return true;
  }
  const redirect = resolveRoleRouteRedirect(to.path, to.fullPath, member?.role ?? null);
  if (redirect) {
    return typeof redirect === 'string' ? { path: redirect, replace: true } : redirect;
  }
  return true;
});

export default router;

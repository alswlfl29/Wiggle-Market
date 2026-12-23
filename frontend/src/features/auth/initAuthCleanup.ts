import { watch } from 'vue';
import { abortHttpRequests } from '../../lib/http';
import { resetOneWayFlowState } from '../../lib/navigation';
import type { Router } from 'vue-router';
import { useAuthSession } from './composables/useAuthSession';
import { clearAllCheckoutDrafts } from '../orders/composables/useOrderCheckout';
import { clearOrderListSnapshot } from '../orders/state/orderListCache';
import { clearSellerSaleEditCache } from '../sellerProducts/state/sellerSaleEditCache';
import { clearActiveOrderReservation } from '../ticketing/store/orderReservationStore';

// Clear only app-owned private state; other session storage belongs to its owner.
const PRIVATE_STORAGE_PREFIXES = [
  'wm:payment:',
  'wm:order-request:',
  'wm:qna-draft:',
  'wm:seller-sale-edit-cache:',
  'wm:messages:scroll:',
  'wm:nav:',
];

export function clearPrivateCaches(): void {
  clearOrderListSnapshot();
  clearAllCheckoutDrafts();
  clearSellerSaleEditCache();
  resetOneWayFlowState();
  try {
    clearActiveOrderReservation();
    const storage = window.sessionStorage;
    const keys = Array.from({ length: storage.length }, (_, index) => storage.key(index));
    for (const key of keys) {
      if (key && PRIVATE_STORAGE_PREFIXES.some((prefix) => key.startsWith(prefix))) {
        storage.removeItem(key);
      }
    }
  } catch {
    // Memory state is cleared even if browser storage is unavailable.
  }
}

export function initAuthCleanup(router: Router): void {
  let logoutPending = false;
  watch(
    useAuthSession().logoutVersion,
    () => {
      abortHttpRequests();
      logoutPending = true;
      clearPrivateCaches();
    },
    { flush: 'sync' },
  );
  // Route-leave hooks may save a draft while leaving after logout.
  router.afterEach(() => {
    if (logoutPending) {
      clearPrivateCaches();
      logoutPending = false;
    }
  });
}

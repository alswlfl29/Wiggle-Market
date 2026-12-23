import { ref } from 'vue';
import { clearSaleOrderConsumed } from '../../../lib/navigation';
import type {
  ActiveOrderReservationSession,
  OrderReservation,
  OrderReservationSaleSnapshot,
  SaleDetail,
} from '../types';

const STORAGE_KEY = 'wm:active-order-reservation';

function loadFromStorage(): ActiveOrderReservationSession | null {
  if (typeof window === 'undefined' || !window.sessionStorage) {
    return null;
  }
  try {
    const raw = window.sessionStorage.getItem(STORAGE_KEY);
    if (!raw) {
      return null;
    }
    const parsed = JSON.parse(raw) as Partial<ActiveOrderReservationSession>;
    if (
      !parsed ||
      !parsed.reservation ||
      typeof parsed.reservation.id !== 'string' ||
      typeof parsed.reservation.sale_id !== 'string' ||
      typeof parsed.reservation.expires_at !== 'string' ||
      !parsed.sale ||
      typeof parsed.sale.id !== 'string'
    ) {
      return null;
    }
    return {
      reservation: parsed.reservation,
      sale: parsed.sale,
      server_time_offset_ms:
        typeof parsed.server_time_offset_ms === 'number' &&
        Number.isFinite(parsed.server_time_offset_ms)
          ? parsed.server_time_offset_ms
          : 0,
    };
  } catch {
    return null;
  }
}

function saveToStorage(session: ActiveOrderReservationSession | null): void {
  if (typeof window === 'undefined' || !window.sessionStorage) {
    return;
  }
  try {
    if (!session) {
      window.sessionStorage.removeItem(STORAGE_KEY);
    } else {
      window.sessionStorage.setItem(STORAGE_KEY, JSON.stringify(session));
    }
  } catch {
    // sessionStorage 저장이 차단된 환경에서도 메모리 상태는 유지한다.
  }
}

const activeSessionRef = ref<ActiveOrderReservationSession | null>(loadFromStorage());

export function createSaleSnapshot(sale: SaleDetail): OrderReservationSaleSnapshot {
  return {
    id: sale.id,
    title: sale.title,
    unit_price: sale.unit_price,
    delivery_fee: sale.delivery_fee,
    per_member_limit: sale.per_member_limit,
    remaining_quantity: sale.remaining_quantity,
    starts_at: sale.starts_at,
    ends_at: sale.ends_at,
    dispatch_notice: sale.dispatch_notice ?? null,
  };
}

export function setActiveOrderReservation(
  reservation: OrderReservation,
  sale: OrderReservationSaleSnapshot,
  serverTime: string | null = null,
): ActiveOrderReservationSession {
  const serverMs = serverTime ? Date.parse(serverTime) : Number.NaN;
  const offsetMs = Number.isNaN(serverMs) ? 0 : serverMs - Date.now();

  const session: ActiveOrderReservationSession = {
    reservation,
    sale,
    server_time_offset_ms: offsetMs,
  };
  activeSessionRef.value = session;
  saveToStorage(session);
  clearSaleOrderConsumed(reservation.sale_id);
  return session;
}

export function getActiveOrderReservationForSale(
  saleId: string,
): ActiveOrderReservationSession | null {
  const current = activeSessionRef.value ?? loadFromStorage();
  if (current && !activeSessionRef.value) {
    activeSessionRef.value = current;
  }
  if (!current || current.reservation.sale_id !== saleId) {
    return null;
  }
  return current;
}

export function clearActiveOrderReservation(reservationId?: string): void {
  if (reservationId && activeSessionRef.value?.reservation.id !== reservationId) {
    return;
  }
  activeSessionRef.value = null;
  saveToStorage(null);
}

export function getServerNowMs(session: ActiveOrderReservationSession): number {
  return Date.now() + session.server_time_offset_ms;
}

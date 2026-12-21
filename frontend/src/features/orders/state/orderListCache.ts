import type { OrderCounts, OrderDetail, OrderFilterKey, OrderSummary } from '../types';

export interface OrderListSnapshot {
  filter: OrderFilterKey;
  items: OrderSummary[];
  counts: OrderCounts;
  page: number;
  hasNext: boolean;
  serverTime: string | null;
  scrollY: number;
}

let cachedSnapshot: OrderListSnapshot | null = null;

export function saveOrderListSnapshot(snapshot: OrderListSnapshot): void {
  cachedSnapshot = {
    ...snapshot,
    items: snapshot.items.map((item) => ({ ...item })),
    counts: { ...snapshot.counts },
  };
}

export function consumeOrderListSnapshot(filter: OrderFilterKey): OrderListSnapshot | null {
  if (!cachedSnapshot || cachedSnapshot.filter !== filter) {
    return null;
  }
  const result = cachedSnapshot;
  cachedSnapshot = null;
  return result;
}

export function peekOrderListSnapshot(): OrderListSnapshot | null {
  return cachedSnapshot;
}

export function patchCachedOrderSummary(order: OrderDetail): void {
  if (!cachedSnapshot) {
    return;
  }
  const idx = cachedSnapshot.items.findIndex((item) => item.id === order.id);
  if (idx === -1) {
    return;
  }
  cachedSnapshot.items[idx] = {
    id: order.id,
    order_number: order.order_number,
    sale_id: order.sale_id,
    product_name: order.product_name,
    quantity: order.quantity,
    unit_price: order.unit_price,
    delivery_fee: order.delivery_fee,
    total_amount: order.total_amount,
    status: order.status,
    payment_status: order.payment_status,
    allocation_state: order.allocation_state,
    created_at: order.created_at,
    expires_at: order.expires_at,
    paid_at: order.paid_at,
    cancelled_at: order.cancelled_at,
  };
}

export function clearOrderListSnapshot(): void {
  cachedSnapshot = null;
}

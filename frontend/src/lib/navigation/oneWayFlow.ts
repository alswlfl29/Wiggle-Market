export type TerminatedOrderFlowReason = 'completed' | 'failed' | 'expired' | 'cancelled';

const TERMINATED_ORDERS_KEY = 'wm:nav:terminated-orders';
const COMPLETED_CANCELS_KEY = 'wm:nav:completed-cancels';
const CONSUMED_SALES_KEY = 'wm:nav:consumed-sales';
const POSITIVE_ID_PATTERN = /^[1-9][0-9]*$/;

const ISOLATED_EXACT_PATHS = new Set([
  '/auth/callback',
  '/oauth/callback',
  '/orders/payment/success',
  '/orders/payment/fail',
]);

const ISOLATED_PATTERNS = [
  /^\/orders\/[^/]+\/payment\/(success|fail)$/,
  /^\/ticketing\/[^/]+\/order(\/confirm)?$/,
];

const memoryTerminatedOrders = new Map<string, TerminatedOrderFlowReason>();
const memoryCompletedCancels = new Set<string>();
const memoryConsumedSales = new Set<string>();

function readJsonMap(key: string): Record<string, TerminatedOrderFlowReason> {
  if (typeof sessionStorage === 'undefined') {
    return {};
  }
  try {
    const raw = sessionStorage.getItem(key);
    if (!raw) {
      return {};
    }
    const parsed = JSON.parse(raw) as unknown;
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
      return {};
    }
    return parsed as Record<string, TerminatedOrderFlowReason>;
  } catch {
    return {};
  }
}

function writeJsonMap(key: string, map: Record<string, TerminatedOrderFlowReason>): void {
  if (typeof sessionStorage === 'undefined') {
    return;
  }
  try {
    sessionStorage.setItem(key, JSON.stringify(map));
  } catch {
    // sessionStorage unavailable
  }
}

function readJsonSet(key: string): Set<string> {
  if (typeof sessionStorage === 'undefined') {
    return new Set();
  }
  try {
    const raw = sessionStorage.getItem(key);
    if (!raw) {
      return new Set();
    }
    const parsed = JSON.parse(raw) as unknown;
    if (!Array.isArray(parsed)) {
      return new Set();
    }
    return new Set(parsed.filter((item): item is string => typeof item === 'string'));
  } catch {
    return new Set();
  }
}

function writeJsonSet(key: string, set: Set<string>): void {
  if (typeof sessionStorage === 'undefined') {
    return;
  }
  try {
    sessionStorage.setItem(key, JSON.stringify([...set]));
  } catch {
    // sessionStorage unavailable
  }
}

/**
 * 브라우저/앱 뒤로가기 시 재진입해서는 안 되는 일회성·콜백·주문서 경로인지 판별한다.
 */
export function isIsolatedBackTargetPath(path: string): boolean {
  const normalized = path.split(/[?#]/)[0] ?? path;
  if (ISOLATED_EXACT_PATHS.has(normalized)) {
    return true;
  }
  return ISOLATED_PATTERNS.some((pattern) => pattern.test(normalized));
}

export function markOrderFlowTerminated(
  orderId: string | null | undefined,
  reason: TerminatedOrderFlowReason,
): void {
  if (!orderId || !POSITIVE_ID_PATTERN.test(orderId)) {
    return;
  }
  memoryTerminatedOrders.set(orderId, reason);
  const stored = readJsonMap(TERMINATED_ORDERS_KEY);
  stored[orderId] = reason;
  writeJsonMap(TERMINATED_ORDERS_KEY, stored);
}

export function getOrderFlowTerminatedReason(
  orderId: string | null | undefined,
): TerminatedOrderFlowReason | null {
  if (!orderId || !POSITIVE_ID_PATTERN.test(orderId)) {
    return null;
  }
  const inMemory = memoryTerminatedOrders.get(orderId);
  if (inMemory) {
    return inMemory;
  }
  const stored = readJsonMap(TERMINATED_ORDERS_KEY);
  const reason = stored[orderId];
  if (reason) {
    memoryTerminatedOrders.set(orderId, reason);
    return reason;
  }
  return null;
}

export function isOrderFlowTerminated(orderId: string | null | undefined): boolean {
  return getOrderFlowTerminatedReason(orderId) !== null;
}

export function clearOrderFlowTerminated(orderId?: string | null): void {
  if (orderId) {
    memoryTerminatedOrders.delete(orderId);
    const stored = readJsonMap(TERMINATED_ORDERS_KEY);
    delete stored[orderId];
    writeJsonMap(TERMINATED_ORDERS_KEY, stored);
    return;
  }
  memoryTerminatedOrders.clear();
  try {
    sessionStorage.removeItem(TERMINATED_ORDERS_KEY);
  } catch {
    // sessionStorage unavailable
  }
}

export function markOrderCancelCompleted(orderId: string | null | undefined): void {
  if (!orderId || !POSITIVE_ID_PATTERN.test(orderId)) {
    return;
  }
  memoryCompletedCancels.add(orderId);
  const stored = readJsonSet(COMPLETED_CANCELS_KEY);
  stored.add(orderId);
  writeJsonSet(COMPLETED_CANCELS_KEY, stored);
  markOrderFlowTerminated(orderId, 'cancelled');
}

export function isOrderCancelCompleted(orderId: string | null | undefined): boolean {
  if (!orderId || !POSITIVE_ID_PATTERN.test(orderId)) {
    return false;
  }
  if (memoryCompletedCancels.has(orderId)) {
    return true;
  }
  const stored = readJsonSet(COMPLETED_CANCELS_KEY);
  if (stored.has(orderId)) {
    memoryCompletedCancels.add(orderId);
    return true;
  }
  return false;
}

export function markSaleOrderConsumed(saleId: string | null | undefined): void {
  if (!saleId || !POSITIVE_ID_PATTERN.test(saleId)) {
    return;
  }
  memoryConsumedSales.add(saleId);
  const stored = readJsonSet(CONSUMED_SALES_KEY);
  stored.add(saleId);
  writeJsonSet(CONSUMED_SALES_KEY, stored);
}

export function isSaleOrderConsumed(saleId: string | null | undefined): boolean {
  if (!saleId || !POSITIVE_ID_PATTERN.test(saleId)) {
    return false;
  }
  if (memoryConsumedSales.has(saleId)) {
    return true;
  }
  const stored = readJsonSet(CONSUMED_SALES_KEY);
  if (stored.has(saleId)) {
    memoryConsumedSales.add(saleId);
    return true;
  }
  return false;
}

export function clearSaleOrderConsumed(saleId?: string | null): void {
  if (saleId) {
    memoryConsumedSales.delete(saleId);
    const stored = readJsonSet(CONSUMED_SALES_KEY);
    stored.delete(saleId);
    writeJsonSet(CONSUMED_SALES_KEY, stored);
    return;
  }
  memoryConsumedSales.clear();
  try {
    sessionStorage.removeItem(CONSUMED_SALES_KEY);
  } catch {
    // sessionStorage unavailable
  }
}

export function resetOneWayFlowState(): void {
  clearOrderFlowTerminated();
  memoryCompletedCancels.clear();
  clearSaleOrderConsumed();
  try {
    sessionStorage.removeItem(COMPLETED_CANCELS_KEY);
  } catch {
    // sessionStorage unavailable
  }
}

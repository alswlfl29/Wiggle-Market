// C04CONFIRM(주문 상세 확인 다이얼로그)에서 명시적으로 확인한 1회성 취소 트리거.
// URL 쿼리에 남기지 않아 새로고침·이탈 후 복귀 시 ORDER-09 자동 재전송을 방지한다.
const confirmedOrderIds = new Set<string>();

export function markCancelConfirmedFromDetail(orderId: string): void {
  if (!orderId) {
    return;
  }
  confirmedOrderIds.add(orderId);
}

export function consumeCancelConfirmedFromDetail(orderId: string): boolean {
  if (!orderId || !confirmedOrderIds.has(orderId)) {
    return false;
  }
  confirmedOrderIds.delete(orderId);
  return true;
}

export function clearCancelConfirmedFromDetail(orderId?: string): void {
  if (orderId) {
    confirmedOrderIds.delete(orderId);
    return;
  }
  confirmedOrderIds.clear();
}

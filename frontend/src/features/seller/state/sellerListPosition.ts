// 서버 데이터는 캐시하지 않는다. 복귀 시 본인 목록과 건수를 다시 조회한다.
let position: { path: string; pages: number; scrollY: number; draft: string } | null = null;
export function saveSellerListPosition(value: NonNullable<typeof position>) {
  position = value;
}
export function takeSellerListPosition(path: string) {
  const saved = position?.path === path ? position : null;
  position = null;
  return saved;
}
export function clearSellerListPosition() {
  position = null;
}

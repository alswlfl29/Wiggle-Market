// 질문 목록 복귀용 일시 메모리. 서버 데이터는 보관하지 않고 복귀 시 다시 조회한다.
let position: { path: string; pages: number; scrollY: number; draft: string } | null = null;
export function saveSellerQuestionListPosition(value: NonNullable<typeof position>) {
  position = value;
}
export function takeSellerQuestionListPosition(path: string) {
  const saved = position?.path === path ? position : null;
  position = null;
  return saved;
}
export function clearSellerQuestionListPosition() {
  position = null;
}

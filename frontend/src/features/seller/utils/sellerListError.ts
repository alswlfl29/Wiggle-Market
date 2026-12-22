import { isApiError } from '../../../types/apiError';
export function sellerListError(error: unknown) {
  const status = isApiError(error) ? error.status : null;
  if (status === 401)
    return {
      state: 'forbidden' as const,
      title: '업체 로그인이 필요해요',
      description: '판매업체 계정으로 로그인해 주세요.',
      actionLabel: '업체 로그인',
      status,
    };
  if (status === 403)
    return {
      state: 'forbidden' as const,
      title: '업체 관리 권한이 없어요',
      description: '판매업체 계정의 본인 판매글만 관리할 수 있어요.',
      actionLabel: '홈으로 이동',
      status,
    };
  if (status === 404)
    return {
      state: 'forbidden' as const,
      title: '판매글을 확인할 수 없어요',
      description: '존재하지 않거나 접근할 수 없는 판매글이에요.',
      actionLabel: '판매글 목록',
      status,
    };
  return {
    state: 'error' as const,
    title: '목록을 불러오지 못했어요',
    description: '연결 상태와 검색 조건을 확인한 뒤 다시 시도해 주세요.',
    actionLabel: '다시 시도',
    status,
  };
}

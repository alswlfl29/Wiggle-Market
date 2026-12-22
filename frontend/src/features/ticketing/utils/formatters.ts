import type { CheckMatchStatus, CheckResultStatus, ManufactureDatePrecision } from '../types';

const NUMBER_FORMATTER = new Intl.NumberFormat('ko-KR');

export function formatKrw(amount: number): string {
  return `${NUMBER_FORMATTER.format(amount)}원`;
}

export function formatDeliveryFee(fee: number): string {
  if (fee <= 0) {
    return '무료배송';
  }
  return formatKrw(fee);
}

function padTwo(value: number): string {
  return String(value).padStart(2, '0');
}

export function formatDateTimeShort(isoString: string | null | undefined): string {
  if (!isoString) {
    return '-';
  }
  const date = new Date(isoString);
  if (Number.isNaN(date.getTime())) {
    return isoString;
  }
  const month = padTwo(date.getMonth() + 1);
  const day = padTwo(date.getDate());
  const hours = padTwo(date.getHours());
  const minutes = padTwo(date.getMinutes());
  return `${month}.${day} ${hours}:${minutes}`;
}

export function formatDateYmd(isoOrDate: string | null | undefined): string {
  if (!isoOrDate) {
    return '-';
  }
  const trimmed = isoOrDate.trim();
  if (/^\d{4}-\d{2}-\d{2}$/.test(trimmed)) {
    return trimmed.replaceAll('-', '.');
  }
  const date = new Date(trimmed);
  if (Number.isNaN(date.getTime())) {
    return trimmed;
  }
  const year = date.getFullYear();
  const month = padTwo(date.getMonth() + 1);
  const day = padTwo(date.getDate());
  return `${year}.${month}.${day}`;
}

export function formatSalePeriod(startsAt: string, endsAt: string): string {
  const start = new Date(startsAt);
  const end = new Date(endsAt);
  if (Number.isNaN(start.getTime()) || Number.isNaN(end.getTime())) {
    return `${startsAt} - ${endsAt}`;
  }
  const sameDay =
    start.getFullYear() === end.getFullYear() &&
    start.getMonth() === end.getMonth() &&
    start.getDate() === end.getDate();

  const startText = formatDateTimeShort(startsAt);
  if (sameDay) {
    return `${startText} - ${padTwo(end.getHours())}:${padTwo(end.getMinutes())}`;
  }
  return `${startText} - ${formatDateTimeShort(endsAt)}`;
}

export function formatSaleStartSentence(startsAt: string): string {
  const date = new Date(startsAt);
  if (Number.isNaN(date.getTime())) {
    return '판매 시작 시각에 오픈해요.';
  }
  const month = date.getMonth() + 1;
  const day = date.getDate();
  const hours = date.getHours();
  const minutes = date.getMinutes();
  const period = hours < 12 ? '오전' : '오후';
  const displayHour = hours % 12 === 0 ? 12 : hours % 12;
  const minuteText = minutes > 0 ? ` ${minutes}분` : '';
  return `${month}월 ${day}일 ${period} ${displayHour}시${minuteText}에 시작해요.`;
}

export function formatManufacturedDate(
  rawDate: string | null | undefined,
  precision?: ManufactureDatePrecision | null,
): string {
  if (!rawDate) {
    return '-';
  }
  const trimmed = rawDate.trim();
  const parts = trimmed.split('-');
  if (precision === 'YEAR' && parts[0]) {
    return `${parts[0]}년`;
  }
  if (precision === 'MONTH' && parts[0] && parts[1]) {
    return `${parts[0]}년 ${Number(parts[1])}월`;
  }
  if (parts[0] && parts[1] && parts[2]) {
    return `${parts[0]}년 ${Number(parts[1])}월 ${Number(parts[2])}일`;
  }
  if (parts[0] && parts[1]) {
    return `${parts[0]}년 ${Number(parts[1])}월`;
  }
  return trimmed;
}

const CERTIFICATION_TYPE_LABELS: Record<string, string> = {
  SAFETY_CERTIFICATION: '어린이제품 안전인증',
  SAFETY_CONFIRMATION: '어린이제품 안전확인',
  SUPPLIER_CONFORMITY: '공급자적합성확인',
  NOT_APPLICABLE: '인증 대상 아님',
  EXEMPT: '인증 대상 아님',
};

export function formatCertificationType(type: string | null | undefined): string {
  if (!type) {
    return '미입력';
  }
  return CERTIFICATION_TYPE_LABELS[type] ?? type;
}

const NOTICE_GROUP_LABELS: Record<string, string> = {
  INFANT_GOODS: '유아용품 상품정보제공고시',
  CHILDREN_TOY: '완구 상품정보제공고시',
  CHILDREN_PRODUCT: '어린이제품 상품정보제공고시',
  BABY_GEAR: '유아용품 상품정보제공고시',
  APPAREL_TEXTILE: '유아용 섬유제품 상품정보제공고시',
};

export function formatNoticeGroupName(
  code: string | null | undefined,
  name?: string | null,
): string {
  if (name) {
    return name;
  }
  if (!code) {
    return '상품정보제공고시';
  }
  return NOTICE_GROUP_LABELS[code] ?? `${code} 상품정보제공고시`;
}

const ATTRIBUTE_LABELS: Record<string, string> = {
  material: '재질',
  recommended_age: '사용 연령',
  weight: '중량',
  size: '크기',
  color: '색상',
  components: '구성품',
  caution: '취급 주의사항',
  folding_type: '접이 방식',
  seat_direction: '좌석 방향',
  max_load_kg: '권장 최대 하중(kg)',
  installation_type: '설치 방식',
  rotation_type: '회전 방식',
  max_weight_kg: '권장 최대 체중(kg)',
};

export function formatAttributeLabel(key: string): string {
  return ATTRIBUTE_LABELS[key] ?? key;
}

export function formatCheckResultLabel(
  status: CheckResultStatus,
  kind: 'CERTIFICATION' | 'RECALL',
): string {
  switch (status) {
    case 'SUCCESS':
      return kind === 'CERTIFICATION' ? '공식 기록 조회됨' : '리콜 기록 조회됨';
    case 'EMPTY':
      return '정상 0건';
    case 'UNSUPPORTED':
      return '조회 미지원';
    case 'ERROR':
      return '조회 오류';
  }
}

export function formatMatchStatusLabel(status: CheckMatchStatus): string {
  switch (status) {
    case 'MATCH':
      return '공식 기록과 일치';
    case 'MISMATCH':
      return '공식 기록과 불일치';
    case 'INDETERMINATE':
      return '일치 여부 판정 불가';
    case 'NOT_APPLICABLE':
      return '대조 대상 없음';
  }
}

export function formatRestrictionLabel(restrictionFound: boolean | null): string {
  if (restrictionFound === true) {
    return '제한 확인';
  }
  if (restrictionFound === false) {
    return '제한 없음 확인';
  }
  return '제한 여부 판정 불가';
}

export function formatCertificationStatusLabel(
  status: string | null | undefined,
  raw?: string | null,
): string {
  if (raw) {
    if (status === 'VALID') {
      return `${raw} (유효)`;
    }
    if (status === 'INVALID') {
      return `${raw} (비적합)`;
    }
    return raw;
  }
  if (status === 'VALID') {
    return '적합';
  }
  if (status === 'INVALID') {
    return '비적합';
  }
  return '상태 미확인';
}

export function isSafeHttpUrl(url: string | null | undefined): boolean {
  if (!url) {
    return false;
  }
  const trimmed = url.trim();
  return /^https?:\/\//i.test(trimmed);
}

export function isSafeImageUrl(url: string | null | undefined): boolean {
  if (!url) {
    return false;
  }
  const trimmed = url.trim();
  if (trimmed.startsWith('/')) {
    return !trimmed.startsWith('//');
  }
  return /^https?:\/\//i.test(trimmed);
}

const INTERNAL_FILE_CONTENT_URL_PATTERN = /^\/api\/v1\/files\/[1-9][0-9]*\/content$/;

export function isInternalFileImageUrl(url: string | null | undefined): boolean {
  if (!url) {
    return false;
  }
  return INTERNAL_FILE_CONTENT_URL_PATTERN.test(url.trim());
}

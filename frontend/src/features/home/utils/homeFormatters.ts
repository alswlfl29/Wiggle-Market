import type {
  HomeSaleDisplayStatus,
  HomeSaleSummary,
  HomeTradeType,
  HomeViewerProfile,
} from '../types';

const NUMBER_FORMATTER = new Intl.NumberFormat('ko-KR');
const SEOUL_TIMEZONE = 'Asia/Seoul';

interface SeoulDateParts {
  year: number;
  month: number;
  day: number;
  hour: number;
  minute: number;
}

function getSeoulDateParts(date: Date): SeoulDateParts | null {
  if (Number.isNaN(date.getTime())) {
    return null;
  }
  const formatter = new Intl.DateTimeFormat('en-US', {
    timeZone: SEOUL_TIMEZONE,
    year: 'numeric',
    month: 'numeric',
    day: 'numeric',
    hour: 'numeric',
    minute: 'numeric',
    hourCycle: 'h23',
  });
  const parts = formatter.formatToParts(date);
  const read = (type: Intl.DateTimeFormatPartTypes): number => {
    const raw = parts.find((item) => item.type === type)?.value;
    return raw ? Number(raw) : 0;
  };
  return {
    year: read('year'),
    month: read('month'),
    day: read('day'),
    hour: read('hour'),
    minute: read('minute'),
  };
}

function padTwo(value: number): string {
  return String(value).padStart(2, '0');
}

export function extractViewerRegionName(profile: HomeViewerProfile | null): string | null {
  if (!profile || !profile.region) {
    return null;
  }
  if (typeof profile.region === 'string') {
    const trimmed = profile.region.trim();
    return trimmed.length > 0 ? trimmed : null;
  }
  if (typeof profile.region === 'object' && typeof profile.region.name === 'string') {
    const trimmed = profile.region.name.trim();
    return trimmed.length > 0 ? trimmed : null;
  }
  return null;
}

export function formatHomePrice(amount: number): string {
  return `${NUMBER_FORMATTER.format(amount)}원`;
}

export function formatTradePrice(tradeType: HomeTradeType, price: number): string {
  if (tradeType === 'SHARE' || price <= 0) {
    return '무료 나눔';
  }
  return formatHomePrice(price);
}

export function formatSaleStatusMeta(
  sale: Pick<HomeSaleSummary, 'display_status' | 'starts_at' | 'ends_at'>,
  referenceIso?: string | null,
): string {
  const status: HomeSaleDisplayStatus = sale.display_status;
  if (status === 'SOLD_OUT') {
    return '품절';
  }
  if (status === 'ENDED') {
    return '판매 종료';
  }
  if (status === 'RESTRICTED') {
    return '판매 제한';
  }
  if (status === 'SCHEDULED' || status === 'UPCOMING') {
    return formatUpcomingStartLabel(sale.starts_at);
  }

  const endDate = new Date(sale.ends_at);
  const endParts = getSeoulDateParts(endDate);
  if (!endParts) {
    return '판매 중';
  }

  const refDate = referenceIso ? new Date(referenceIso) : new Date();
  const refParts = getSeoulDateParts(refDate);
  if (
    refParts &&
    refParts.year === endParts.year &&
    refParts.month === endParts.month &&
    refParts.day === endParts.day
  ) {
    return `오늘 ${padTwo(endParts.hour)}:${padTwo(endParts.minute)}까지 판매 중`;
  }

  return '판매 중';
}

export function formatUpcomingStartLabel(startsAt: string): string {
  const parts = getSeoulDateParts(new Date(startsAt));
  if (!parts) {
    return '판매 예정';
  }
  const period = parts.hour < 12 ? '오전' : '오후';
  const displayHour = parts.hour % 12 === 0 ? 12 : parts.hour % 12;
  const minuteText = parts.minute > 0 ? ` ${parts.minute}분` : '';
  return `${parts.month}월 ${parts.day}일 ${period} ${displayHour}시${minuteText} 시작`;
}

export function formatTradeRelativeTime(createdAt: string, referenceIso?: string | null): string {
  const createdDate = new Date(createdAt);
  if (Number.isNaN(createdDate.getTime())) {
    return '';
  }

  const refDate = referenceIso ? new Date(referenceIso) : new Date();
  const diffMs = Math.max(0, refDate.getTime() - createdDate.getTime());
  const diffMinutes = Math.floor(diffMs / 60_000);

  if (diffMinutes < 1) {
    return '방금 전';
  }
  if (diffMinutes < 60) {
    return `${diffMinutes}분 전`;
  }

  const diffHours = Math.floor(diffMinutes / 60);
  if (diffHours < 24) {
    return `${diffHours}시간 전`;
  }

  const diffDays = Math.floor(diffHours / 24);
  if (diffDays <= 7) {
    return `${diffDays}일 전`;
  }

  const parts = getSeoulDateParts(createdDate);
  if (!parts) {
    return '';
  }
  return `${parts.month}월 ${parts.day}일`;
}

export function formatTradeSubtitle(
  regionName: string | null | undefined,
  createdAt: string,
  referenceIso?: string | null,
): string {
  const timeText = formatTradeRelativeTime(createdAt, referenceIso);
  const trimmedRegion = regionName?.trim();
  if (trimmedRegion && timeText) {
    return `${trimmedRegion}에서 ${timeText} 등록`;
  }
  if (trimmedRegion) {
    return trimmedRegion;
  }
  if (timeText) {
    return `${timeText} 등록`;
  }
  return '동네 거래';
}

export function sanitizeRedirectPath(targetPath: string): string {
  const trimmed = targetPath.trim();
  if (!trimmed.startsWith('/') || trimmed.startsWith('//')) {
    return '/';
  }
  return trimmed;
}

export function buildLoginRedirectPath(targetPath: string): string {
  const safePath = sanitizeRedirectPath(targetPath);
  return `/login?redirect=${encodeURIComponent(safePath)}`;
}

export function resolveProtectedPath(targetPath: string, isAuthenticated: boolean): string {
  const safePath = sanitizeRedirectPath(targetPath);
  return isAuthenticated ? safePath : buildLoginRedirectPath(safePath);
}

export function isSafeHomeImageUrl(url: string | null | undefined): boolean {
  if (!url) {
    return false;
  }
  const trimmed = url.trim();
  if (trimmed.startsWith('/')) {
    return !trimmed.startsWith('//');
  }
  return /^https?:\/\//i.test(trimmed);
}

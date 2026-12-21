export type ApiId = string;
export type ApiSeq = string;
export type ApiUuid = string;
export type ApiTimestamp = string;

export interface ApiMeta {
  request_id: string;
  server_time: ApiTimestamp;
}

export interface ApiResponse<T> {
  data: T;
  meta: ApiMeta;
}

export interface ApiPage<T> {
  items: T[];
  page: number;
  size: number;
  has_next: boolean;
}

function isPlainRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

export function isApiMeta(value: unknown): value is ApiMeta {
  return (
    isPlainRecord(value) &&
    typeof value.request_id === 'string' &&
    typeof value.server_time === 'string'
  );
}

export function isApiResponse<T = unknown>(value: unknown): value is ApiResponse<T> {
  return isPlainRecord(value) && 'data' in value && isApiMeta(value.meta);
}

import { http } from '../../../lib/http';
import type { ApiResponse } from '../../../types/api';
import type {
  CertificationOfficialRecord,
  CheckDifference,
  DomesticRecallOfficialRecord,
  ForeignRecallOfficialRecord,
  ProductCertificationCheck,
  ProductCheckAssessment,
  ProductCheckRequest,
  ProductCheckSource,
  ProductRecallCheck,
  ProductRecallScopeCheck,
} from '../types';

function normalizeSource(source: ProductCheckSource | null | undefined): ProductCheckSource | null {
  if (!source || typeof source !== 'object') {
    return null;
  }
  return {
    provider: source.provider ?? 'SAFETY_KOREA',
    api_id: source.api_id ?? '',
    endpoint: source.endpoint ?? null,
    display_name: source.display_name ?? '',
    query_conditions: Array.isArray(source.query_conditions) ? [...source.query_conditions] : [],
    external_result_code: source.external_result_code ?? null,
  };
}

function normalizeDifferences(
  differences: CheckDifference[] | null | undefined,
): CheckDifference[] {
  if (!Array.isArray(differences)) {
    return [];
  }
  return differences.map((diff) => ({
    ...diff,
    blocking: Boolean(diff.blocking),
    seller_value: diff.seller_value ?? null,
    official_value: diff.official_value ?? null,
  }));
}

function normalizeRecallScope<T>(
  scope: ProductRecallScopeCheck<T> | null | undefined,
): ProductRecallScopeCheck<T> | null {
  if (!scope || typeof scope !== 'object') {
    return null;
  }
  return {
    result_status: scope.result_status,
    match_status: scope.match_status,
    restriction_found:
      typeof scope.restriction_found === 'boolean' ? scope.restriction_found : null,
    checked_at: scope.checked_at ?? null,
    source: normalizeSource(scope.source),
    official_records: Array.isArray(scope.official_records) ? [...scope.official_records] : [],
    differences: normalizeDifferences(scope.differences),
  };
}

function normalizeCheckItem(
  item: ProductCertificationCheck | ProductRecallCheck,
): ProductCertificationCheck | ProductRecallCheck {
  if (item.check_kind === 'CERTIFICATION') {
    return {
      check_kind: 'CERTIFICATION',
      result_status: item.result_status,
      match_status: item.match_status,
      checked_at: item.checked_at ?? null,
      restriction_found:
        typeof item.restriction_found === 'boolean' ? item.restriction_found : null,
      source: normalizeSource(item.source),
      official_records: Array.isArray(item.official_records)
        ? (item.official_records as CertificationOfficialRecord[]).map((record) => ({
            ...record,
            derivation_models: Array.isArray(record.derivation_models)
              ? [...record.derivation_models]
              : [],
            image_urls: Array.isArray(record.image_urls) ? [...record.image_urls] : [],
          }))
        : [],
      differences: normalizeDifferences(item.differences),
    };
  }

  return {
    check_kind: 'RECALL',
    result_status: item.result_status,
    match_status: item.match_status,
    checked_at: item.checked_at ?? null,
    restriction_found: typeof item.restriction_found === 'boolean' ? item.restriction_found : null,
    domestic: normalizeRecallScope<DomesticRecallOfficialRecord>(item.domestic),
    foreign: normalizeRecallScope<ForeignRecallOfficialRecord>(item.foreign),
  };
}

export async function runProductSafetyCheck(
  payload: ProductCheckRequest,
  signal?: AbortSignal,
): Promise<ProductCheckAssessment> {
  const response = await http.post<ApiResponse<ProductCheckAssessment>>(
    '/seller/product-checks',
    payload,
    { signal },
  );

  const data = response.data.data;
  return {
    inputs: data.inputs,
    checks: Array.isArray(data.checks) ? data.checks.map(normalizeCheckItem) : [],
    registration_allowed: Boolean(data.registration_allowed),
    blocking_codes: Array.isArray(data.blocking_codes) ? [...data.blocking_codes] : [],
    guidance: Array.isArray(data.guidance) ? [...data.guidance] : [],
  };
}

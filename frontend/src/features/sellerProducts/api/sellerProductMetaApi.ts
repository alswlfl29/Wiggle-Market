import { http } from '../../../lib/http';
import type { ApiResponse } from '../../../types/api';
import type {
  CategoryGroup,
  CategoryListData,
  FieldDefinition,
  RegistrationPolicy,
} from '../types';

function sortByDisplayOrder<T extends { display_order: number }>(items: readonly T[]): T[] {
  return [...items].sort((a, b) => a.display_order - b.display_order);
}

function normalizeFields(fields: FieldDefinition[] | undefined): FieldDefinition[] {
  if (!Array.isArray(fields)) {
    return [];
  }
  return sortByDisplayOrder(fields).map((field) => ({
    ...field,
    source_field:
      field.source_field && field.source_field.trim() ? field.source_field.trim() : null,
    validation:
      field.validation && typeof field.validation === 'object' ? { ...field.validation } : {},
  }));
}

export async function fetchCategories(signal?: AbortSignal): Promise<CategoryGroup[]> {
  const response = await http.get<ApiResponse<CategoryListData>>('/categories', {
    signal,
    skipAuthHandler: true,
  });

  const items = response.data.data?.items;
  if (!Array.isArray(items)) {
    return [];
  }

  return sortByDisplayOrder(items).map((group) => ({
    ...group,
    children: Array.isArray(group.children) ? sortByDisplayOrder(group.children) : [],
  }));
}

export async function fetchCategoryRegistrationPolicy(
  categoryId: string,
  signal?: AbortSignal,
): Promise<RegistrationPolicy> {
  const response = await http.get<ApiResponse<RegistrationPolicy>>(
    `/categories/${encodeURIComponent(categoryId)}/registration-policy`,
    {
      signal,
      skipAuthHandler: true,
    },
  );

  const payload = response.data.data;
  return {
    category: payload.category,
    product_fields: normalizeFields(payload.product_fields),
    notice_group_code: payload.notice_group_code ?? null,
    notice_fields: normalizeFields(payload.notice_fields),
    certification_types: Array.isArray(payload.certification_types)
      ? [...payload.certification_types]
      : [],
    policy_ready: Boolean(payload.policy_ready),
  };
}

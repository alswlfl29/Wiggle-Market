import type { SellerSaleRegistrationResponse } from '../types';

const STORAGE_PREFIX = 'wm:seller-sale-edit-cache:v1:';

export interface CachedSellerSaleMeta {
  saleId: string;
  productVersion: number;
  saleVersion: number;
  supplyQuantity: number;
  canEdit: boolean;
  derivativeModel?: string | null;
  updatedAt?: string | null;
}

const memoryCache = new Map<string, CachedSellerSaleMeta>();

function readStorage(saleId: string): CachedSellerSaleMeta | null {
  if (typeof window === 'undefined' || !window.sessionStorage) {
    return null;
  }
  try {
    const raw = window.sessionStorage.getItem(`${STORAGE_PREFIX}${saleId}`);
    if (!raw) {
      return null;
    }
    const parsed = JSON.parse(raw) as Partial<CachedSellerSaleMeta>;
    if (
      parsed.saleId !== saleId ||
      typeof parsed.productVersion !== 'number' ||
      typeof parsed.saleVersion !== 'number' ||
      typeof parsed.supplyQuantity !== 'number'
    ) {
      return null;
    }
    return {
      saleId,
      productVersion: parsed.productVersion,
      saleVersion: parsed.saleVersion,
      supplyQuantity: parsed.supplyQuantity,
      canEdit: Boolean(parsed.canEdit),
      derivativeModel: parsed.derivativeModel ?? null,
      updatedAt: parsed.updatedAt ?? null,
    };
  } catch {
    return null;
  }
}

export function saveSellerSaleEditCache(
  sale: SellerSaleRegistrationResponse,
  extras?: { derivativeModel?: string | null },
): void {
  const entry: CachedSellerSaleMeta = {
    saleId: sale.id,
    productVersion: sale.product_version,
    saleVersion: sale.sale_version,
    supplyQuantity: sale.supply_quantity,
    canEdit: sale.can_edit,
    derivativeModel: extras?.derivativeModel ?? sale.product.derivative_model ?? null,
    updatedAt: sale.updated_at ?? null,
  };
  memoryCache.set(sale.id, entry);
  if (typeof window !== 'undefined' && window.sessionStorage) {
    try {
      window.sessionStorage.setItem(`${STORAGE_PREFIX}${sale.id}`, JSON.stringify(entry));
    } catch {
      // Ignore storage quota errors.
    }
  }
}

export function getSellerSaleEditCache(saleId: string): CachedSellerSaleMeta | null {
  const inMemory = memoryCache.get(saleId);
  if (inMemory) {
    return inMemory;
  }
  const fromStorage = readStorage(saleId);
  if (fromStorage) {
    memoryCache.set(saleId, fromStorage);
  }
  return fromStorage;
}

export function clearSellerSaleEditCache(saleId?: string): void {
  if (saleId) {
    memoryCache.delete(saleId);
    if (typeof window !== 'undefined' && window.sessionStorage) {
      try {
        window.sessionStorage.removeItem(`${STORAGE_PREFIX}${saleId}`);
      } catch {
        // Ignore storage errors.
      }
    }
    return;
  }
  memoryCache.clear();
}

import type { ExploreSaleSummary, ExploreTradeSummary } from '../types';

export interface ExploreListSnapshot<T> {
  filterKey: string;
  items: T[];
  page: number;
  hasNext: boolean;
  serverTime: string | null;
  scrollY: number;
  selectedRegionLabel?: string | null;
}

function createListSnapshotCache<T>() {
  let snapshot: ExploreListSnapshot<T> | null = null;

  return {
    save(next: ExploreListSnapshot<T>): void {
      snapshot = {
        ...next,
        items: next.items.map((item) => ({ ...item })),
      };
    },
    consume(filterKey: string): ExploreListSnapshot<T> | null {
      if (!snapshot || snapshot.filterKey !== filterKey) {
        return null;
      }
      const result = snapshot;
      snapshot = null;
      return result;
    },
    peek(): ExploreListSnapshot<T> | null {
      return snapshot;
    },
    clear(): void {
      snapshot = null;
    },
  };
}

export const tradeListCache = createListSnapshotCache<ExploreTradeSummary>();
export const saleListCache = createListSnapshotCache<ExploreSaleSummary>();

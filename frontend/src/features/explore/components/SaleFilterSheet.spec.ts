import { mount } from '@vue/test-utils';
import { describe, expect, it } from 'vitest';
import type { ExploreCategoryItem } from '../types';
import { createDefaultSaleFilters } from '../utils/listQuery';
import SaleFilterSheet from './SaleFilterSheet.vue';

const CATEGORIES: ExploreCategoryItem[] = [
  {
    id: '1',
    code: 'MOBILITY',
    name: '외출·이동',
    display_order: 1,
    children: [
      { id: '101', code: 'STROLLER', name: '유모차', display_order: 1 },
      { id: '102', code: 'CAR_SEAT', name: '카시트', display_order: 2 },
    ],
  },
  {
    id: '2',
    code: 'FEEDING',
    name: '수유·이유식',
    display_order: 2,
    children: [{ id: '201', code: 'BOTTLE', name: '젖병·젖꼭지', display_order: 1 }],
  },
];

const DEFAULT_FILTERS = createDefaultSaleFilters();

describe('SaleFilterSheet hierarchical category selection', () => {
  it('shows only top-level categories first and reveals child categories on parent selection', async () => {
    const wrapper = mount(SaleFilterSheet, {
      props: {
        open: true,
        filters: DEFAULT_FILTERS,
        categories: CATEGORIES,
      },
      global: { stubs: { Teleport: true } },
    });

    expect(wrapper.find('[data-category-id="1"]').exists()).toBe(true);
    expect(wrapper.find('[data-category-id="2"]').exists()).toBe(true);
    expect(wrapper.find('[data-category-id="101"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="sale-filter-sub-categories"]').exists()).toBe(false);

    await wrapper.get('[data-category-id="1"]').trigger('click');
    expect(wrapper.find('[data-testid="sale-filter-sub-categories"]').exists()).toBe(true);
    expect(wrapper.find('[data-category-id="101"]').exists()).toBe(true);
    expect(wrapper.find('[data-category-id="201"]').exists()).toBe(false);

    await wrapper.get('[data-category-id="101"]').trigger('click');
    await wrapper.get('[data-testid="sale-filter-apply"]').trigger('click');

    expect(wrapper.emitted('apply')?.[0]).toEqual([
      { categoryId: '101', minPrice: null, maxPrice: null },
    ]);
  });

  it('auto-expands parent category when reopened with an applied child category', async () => {
    const wrapper = mount(SaleFilterSheet, {
      props: {
        open: false,
        filters: { ...DEFAULT_FILTERS, categoryId: '201' },
        categories: CATEGORIES,
      },
      global: { stubs: { Teleport: true } },
    });

    await wrapper.setProps({ open: true });
    expect(wrapper.find('[data-testid="sale-filter-sub-categories"]').exists()).toBe(true);
    expect(wrapper.get('[data-category-id="2"]').attributes('data-selected')).toBe('true');
    expect(wrapper.get('[data-category-id="201"]').attributes('data-selected')).toBe('true');

    await wrapper.get('[data-testid="sale-filter-reset"]').trigger('click');
    expect(wrapper.find('[data-testid="sale-filter-sub-categories"]').exists()).toBe(false);
  });
});

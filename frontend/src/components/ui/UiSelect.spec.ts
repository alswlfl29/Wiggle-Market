import { mount } from '@vue/test-utils';
import { describe, expect, it } from 'vitest';
import UiSelect from './UiSelect.vue';

const options = [
  { label: '유모차', value: 'stroller' },
  { label: '카시트', value: 'carseat' },
  { label: '품절 품목', value: 'soldout', disabled: true },
];

describe('UiSelect', () => {
  it('renders options, binds label, and emits update:modelValue and change on selection', async () => {
    const wrapper = mount(UiSelect, {
      attachTo: document.body,
      props: {
        label: '카테고리',
        placeholder: '카테고리를 선택하세요',
        modelValue: '',
        options,
        required: true,
      },
    });

    const label = wrapper.get('label');
    const select = wrapper.get('select');
    const optionEls = wrapper.findAll('option');

    expect(label.attributes('for')).toBe(select.attributes('id'));
    expect(select.attributes('aria-required')).toBe('true');
    expect(optionEls).toHaveLength(4);
    expect(optionEls[0]?.attributes('disabled')).toBeDefined();
    expect(optionEls[3]?.attributes('disabled')).toBeDefined();

    select.element.focus();
    expect(document.activeElement).toBe(select.element);

    await select.setValue('carseat');
    expect(wrapper.emitted('update:modelValue')).toEqual([['carseat']]);
    expect(wrapper.emitted('change')).toEqual([['carseat']]);
    wrapper.unmount();
  });

  it('connects error message and status icon with aria-invalid and aria-describedby', () => {
    const wrapper = mount(UiSelect, {
      props: {
        label: '카테고리',
        modelValue: '',
        options,
        error: '카테고리를 선택해 주세요.',
      },
    });

    const select = wrapper.get('select');
    const message = wrapper.get('.wm-field__message');

    expect(select.attributes('aria-invalid')).toBe('true');
    expect(select.attributes('aria-describedby')).toBe(message.attributes('id'));
    expect(message.attributes('role')).toBe('alert');
    expect(wrapper.find('.wm-field__status-icon--error').exists()).toBe(true);
    wrapper.unmount();
  });

  it('blocks selection changes when disabled or readonly while preserving focus on readonly', async () => {
    const disabledWrapper = mount(UiSelect, {
      props: {
        label: '카테고리',
        modelValue: 'stroller',
        options,
        disabled: true,
      },
    });

    const disabledSelect = disabledWrapper.get('select');
    expect(disabledSelect.attributes('disabled')).toBeDefined();
    expect(disabledSelect.attributes('data-state')).toBe('disabled');
    await disabledSelect.trigger('change');
    expect(disabledWrapper.emitted('update:modelValue')).toBeUndefined();
    disabledWrapper.unmount();

    const readonlyWrapper = mount(UiSelect, {
      attachTo: document.body,
      props: {
        label: '고정 카테고리',
        modelValue: 'stroller',
        options,
        readonly: true,
      },
    });

    const readonlySelect = readonlyWrapper.get('select');
    readonlySelect.element.focus();
    expect(document.activeElement).toBe(readonlySelect.element);
    expect(readonlySelect.attributes('aria-readonly')).toBe('true');
    expect(readonlySelect.attributes('data-state')).toBe('readonly');

    readonlySelect.element.value = 'carseat';
    await readonlySelect.trigger('change');
    expect(readonlyWrapper.emitted('update:modelValue')).toBeUndefined();
    expect(readonlySelect.element.value).toBe('stroller');
    readonlyWrapper.unmount();
  });
});

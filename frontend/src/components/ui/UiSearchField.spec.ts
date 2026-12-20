import { mount } from '@vue/test-utils';
import { describe, expect, it } from 'vitest';
import UiSearchField from './UiSearchField.vue';

describe('UiSearchField', () => {
  it('emits update:modelValue and trimmed search on Enter and search button click', async () => {
    const wrapper = mount(UiSearchField, {
      props: {
        label: '상품 검색',
        modelValue: '',
      },
    });

    const label = wrapper.get('label');
    const input = wrapper.get('input');
    expect(label.attributes('for')).toBe(input.attributes('id'));

    await input.setValue('  유모차  ');
    expect(wrapper.emitted('update:modelValue')).toEqual([['  유모차  ']]);

    await wrapper.setProps({ modelValue: '  유모차  ' });
    await input.trigger('keydown', { key: 'Enter' });
    expect(wrapper.emitted('search')).toEqual([['유모차']]);

    await wrapper.setProps({ modelValue: '카시트' });
    await wrapper.get('.wm-searchfield__submit').trigger('click');
    expect(wrapper.emitted('search')).toEqual([['유모차'], ['카시트']]);
    wrapper.unmount();
  });

  it('prevents duplicate search for identical consecutive query and resets after clear', async () => {
    const wrapper = mount(UiSearchField, {
      attachTo: document.body,
      props: {
        modelValue: '분유포트',
      },
    });

    const input = wrapper.get('input');
    await input.trigger('keydown', { key: 'Enter' });
    await wrapper.get('.wm-searchfield__submit').trigger('click');
    expect(wrapper.emitted('search')).toEqual([['분유포트']]);

    // Clear resets duplicate guard and restores focus
    await wrapper.get('.wm-searchfield__clear').trigger('click');
    expect(wrapper.emitted('update:modelValue')).toEqual([['']]);
    expect(wrapper.emitted('clear')).toHaveLength(1);
    expect(document.activeElement).toBe(input.element);

    await wrapper.setProps({ modelValue: '' });
    await wrapper.setProps({ modelValue: '분유포트' });
    await input.trigger('keydown', { key: 'Enter' });
    expect(wrapper.emitted('search')).toEqual([['분유포트'], ['분유포트']]);
    wrapper.unmount();
  });

  it('clears value on Escape key and blocks empty submit unless allowEmptySubmit is true', async () => {
    const wrapper = mount(UiSearchField, {
      attachTo: document.body,
      props: {
        modelValue: '아기띠',
      },
    });

    const input = wrapper.get('input');
    await input.trigger('keydown', { key: 'Escape' });
    expect(wrapper.emitted('update:modelValue')).toEqual([['']]);
    expect(wrapper.emitted('clear')).toHaveLength(1);
    expect(document.activeElement).toBe(input.element);

    await wrapper.setProps({ modelValue: '   ' });
    await input.trigger('keydown', { key: 'Enter' });
    expect(wrapper.emitted('search')).toBeUndefined();

    await wrapper.setProps({ allowEmptySubmit: true });
    await input.trigger('keydown', { key: 'Enter' });
    expect(wrapper.emitted('search')).toEqual([['']]);
    wrapper.unmount();
  });

  it('blocks interactions in disabled and loading states without desyncing UI state', async () => {
    const disabledWrapper = mount(UiSearchField, {
      props: {
        modelValue: '유모차',
        disabled: true,
      },
    });

    const disabledInput = disabledWrapper.get('input');
    const disabledSubmit = disabledWrapper.get('.wm-searchfield__submit');
    expect(disabledInput.attributes('disabled')).toBeDefined();
    expect(disabledSubmit.attributes('disabled')).toBeDefined();
    expect(disabledWrapper.find('.wm-searchfield__clear').exists()).toBe(false);
    expect(disabledWrapper.attributes('data-state')).toBe('disabled');

    await disabledInput.trigger('keydown', { key: 'Enter' });
    await disabledSubmit.trigger('click');
    expect(disabledWrapper.emitted('search')).toBeUndefined();
    disabledWrapper.unmount();

    const loadingWrapper = mount(UiSearchField, {
      props: {
        modelValue: '유모차',
        loading: true,
      },
    });

    const loadingInput = loadingWrapper.get('input');
    const loadingSubmit = loadingWrapper.get('.wm-searchfield__submit');
    expect(loadingWrapper.attributes('data-state')).toBe('loading');
    expect(loadingInput.attributes('readonly')).toBeDefined();
    expect(loadingInput.attributes('aria-busy')).toBe('true');
    expect(loadingSubmit.attributes('disabled')).toBeDefined();
    expect(loadingWrapper.find('.wm-searchfield__spinner').exists()).toBe(true);
    expect(loadingWrapper.find('.wm-searchfield__clear').exists()).toBe(false);

    await loadingInput.trigger('keydown', { key: 'Enter' });
    await loadingSubmit.trigger('click');
    expect(loadingWrapper.emitted('search')).toBeUndefined();
    loadingWrapper.unmount();
  });

  it('connects error message with aria-describedby, aria-invalid, and alert role', () => {
    const wrapper = mount(UiSearchField, {
      props: {
        modelValue: '!',
        error: '검색어는 2자 이상 입력해 주세요.',
        ariaDescribedby: 'search-guide',
      },
    });

    const input = wrapper.get('input');
    const message = wrapper.get('.wm-searchfield__message');
    expect(input.attributes('aria-invalid')).toBe('true');
    expect(input.attributes('aria-describedby')).toBe(`search-guide ${message.attributes('id')}`);
    expect(message.attributes('role')).toBe('alert');
    expect(message.text()).toBe('검색어는 2자 이상 입력해 주세요.');
    wrapper.unmount();
  });
});

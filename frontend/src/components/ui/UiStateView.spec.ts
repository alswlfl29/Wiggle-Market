import { mount } from '@vue/test-utils';
import { describe, expect, it } from 'vitest';
import UiStateView from './UiStateView.vue';

describe('UiStateView', () => {
  it('renders SLOADING state with aria-busy and skeleton cards', () => {
    const wrapper = mount(UiStateView, {
      props: { state: 'loading', skeletonCount: 3 },
    });

    const section = wrapper.get('section');
    expect(section.attributes('role')).toBe('status');
    expect(section.attributes('aria-busy')).toBe('true');
    expect(wrapper.get('.wm-state-view__title').text()).toBe('불러오는 중');
    expect(wrapper.get('.wm-state-view__description').text()).toBe('상품 정보를 불러오고 있어요.');
    expect(wrapper.findAll('.wm-state-view__skeleton-card')).toHaveLength(3);
    expect(wrapper.find('.wm-state-view__actions').exists()).toBe(false);
    wrapper.unmount();
  });

  it('renders SEMPTY, SERROR, and SFORBIDDEN with distinct guidance and actions', async () => {
    const emptyWrapper = mount(UiStateView, {
      props: { state: 'empty' },
    });
    expect(emptyWrapper.get('.wm-state-view__title').text()).toBe('아직 등록된 물품이 없어요');
    expect(emptyWrapper.find('.wm-state-view__box').exists()).toBe(false);
    expect(emptyWrapper.get('button').text()).toBe('홈으로 이동');
    await emptyWrapper.get('button').trigger('click');
    expect(emptyWrapper.emitted('action')).toHaveLength(1);
    emptyWrapper.unmount();

    const errorWrapper = mount(UiStateView, {
      props: { state: 'error' },
    });
    expect(errorWrapper.get('section').attributes('role')).toBe('alert');
    expect(errorWrapper.get('.wm-state-view__title').text()).toBe('연결을 확인해 주세요');
    expect(errorWrapper.find('.wm-state-view__box--error').exists()).toBe(true);
    expect(errorWrapper.get('button').text()).toBe('다시 시도');
    await errorWrapper.get('button').trigger('click');
    expect(errorWrapper.emitted('action')).toHaveLength(1);
    errorWrapper.unmount();

    const forbiddenWrapper = mount(UiStateView, {
      props: { state: 'forbidden' },
    });
    expect(forbiddenWrapper.get('section').attributes('role')).toBe('status');
    expect(forbiddenWrapper.get('.wm-state-view__title').text()).toBe('이 화면을 볼 수 없어요');
    expect(forbiddenWrapper.find('.wm-state-view__box--forbidden').exists()).toBe(true);
    expect(forbiddenWrapper.get('button').text()).toBe('홈으로 이동');
    forbiddenWrapper.unmount();
  });

  it('blocks duplicate retry clicks when actionLoading is true', async () => {
    const wrapper = mount(UiStateView, {
      props: {
        state: 'error',
        actionLoading: true,
      },
    });

    const retryBtn = wrapper.get('button');
    expect(retryBtn.attributes('aria-busy')).toBe('true');
    expect(retryBtn.text()).toContain('확인 중');

    await retryBtn.trigger('click');
    await retryBtn.trigger('click');
    expect(wrapper.emitted('action')).toBeUndefined();
    wrapper.unmount();
  });

  it('supports custom actions slot for retry and next step actions', () => {
    const wrapper = mount(UiStateView, {
      props: { state: 'error' },
      slots: {
        actions:
          '<button type="button" data-testid="custom-retry">재시도</button><button type="button" data-testid="custom-home">홈</button>',
      },
    });

    expect(wrapper.find('[data-testid="custom-retry"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="custom-home"]').exists()).toBe(true);
    wrapper.unmount();
  });
});

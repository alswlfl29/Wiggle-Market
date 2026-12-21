import { mount } from '@vue/test-utils';
import { describe, expect, it } from 'vitest';
import UiTopNavigation from './UiTopNavigation.vue';

describe('UiTopNavigation', () => {
  it('renders title and back button, emitting back on click', async () => {
    const wrapper = mount(UiTopNavigation, {
      props: {
        title: '티켓팅',
        showBack: true,
      },
    });

    expect(wrapper.get('header').attributes('aria-label')).toBe('상단 내비게이션');
    expect(wrapper.text()).toContain('티켓팅');

    const backButton = wrapper.get('button[aria-label="뒤로 가기"]');
    await backButton.trigger('click');
    expect(wrapper.emitted('back')).toHaveLength(1);
  });

  it('supports extended variant, elevated state, and custom slots', () => {
    const wrapper = mount(UiTopNavigation, {
      props: {
        title: '우리 동네 나눔·중고',
        variant: 'extended',
        elevated: true,
      },
      slots: {
        trailing: '<button type="button">검색</button>',
        toolbar: '<div data-testid="toolbar">필터 영역</div>',
      },
    });

    const header = wrapper.get('header');
    expect(header.classes()).toContain('wm-top-nav--extended');
    expect(header.classes()).toContain('wm-top-nav--elevated');
    expect(header.classes()).toContain('wm-top-nav--bordered');
    expect(wrapper.get('.wm-top-nav__extended-title').text()).toBe('우리 동네 나눔·중고');
    expect(wrapper.get('[data-testid="toolbar"]').text()).toBe('필터 영역');
    expect(wrapper.text()).toContain('검색');
  });
});

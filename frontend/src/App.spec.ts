import { flushPromises, mount } from '@vue/test-utils';
import { createMemoryHistory, createRouter } from 'vue-router';
import { describe, expect, it } from 'vitest';
import App from './App.vue';
import BootstrapView from './views/BootstrapView.vue';

describe('application bootstrap', () => {
  it('renders the initial route inside the application layout', async () => {
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: '/', component: BootstrapView }],
    });
    await router.push('/');
    await router.isReady();
    const wrapper = mount(App, { global: { plugins: [router] } });
    await flushPromises();

    expect(wrapper.get('main h1').text()).toBe('Wiggle Market');
    expect(wrapper.text()).toContain('프로젝트 실행 환경이 준비되었습니다.');
    expect(wrapper.html()).toContain('<main');
    wrapper.unmount();
  });
});

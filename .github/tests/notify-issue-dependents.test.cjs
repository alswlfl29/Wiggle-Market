const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { test } = require('node:test');

// Exercise the actual inline workflow script without network access or posting comments.
const workflow = fs.readFileSync(
  path.join(__dirname, '../workflows/notify-issue-dependents.yml'),
  'utf8',
);
const script = workflow
  .match(/^          script: \|\n([\s\S]+)$/m)?.[1]
  .replace(/^            /gm, '');
assert.ok(script, 'The workflow must contain its inline notification script');
const run = new (Object.getPrototypeOf(async function () {}).constructor)(
  'github',
  'context',
  'core',
  script,
);
const repository = 'https://api.github.com/repos/example/market';
const source = {
  id: 100,
  number: 10,
  state: 'closed',
  state_reason: 'completed',
  closed_at: '2026-12-19T01:00:00Z',
  repository_url: repository,
};
const target = {
  id: 200,
  number: 20,
  state: 'open',
  repository_url: repository,
  assignees: [{ login: 'alice' }, { login: 'bob' }],
};

function fixture(options = {}) {
  const eventIssue = { ...source, ...options.eventIssue };
  const currentSource = { ...eventIssue, ...options.currentSource };
  const targets = options.targets ?? [structuredClone(target)];
  const prerequisites = options.prerequisites ?? [currentSource];
  const comments = options.comments ?? [];
  const commentsByIssue = new Map([[target.number, comments]]);
  const created = [];
  const calls = [];
  const failures = [];
  const github = {
    rest: {
      issues: {
        get: async (params) => {
          calls.push(['get', params.issue_number]);
          if (params.issue_number === currentSource.number)
            return { data: currentSource };
          if (params.issue_number === options.failTarget)
            throw Object.assign(new Error('API unavailable'), { status: 503 });
          return {
            data: targets.find((item) => item.number === params.issue_number),
          };
        },
        listComments: 'listComments',
        createComment: async (params) => {
          assert.equal(params.per_page, undefined);
          created.push(params);
          if (!commentsByIssue.has(params.issue_number))
            commentsByIssue.set(params.issue_number, []);
          commentsByIssue.get(params.issue_number).push({
            body: params.body,
            user: { login: 'github-actions[bot]' },
          });
        },
      },
    },
    paginate: async (route, params) => {
      assert.equal(params.per_page, 100);
      calls.push([route, params.issue_number]);
      if (route.endsWith('/blocking')) return targets;
      if (route.endsWith('/blocked_by')) return prerequisites;
      if (route === 'listComments')
        return commentsByIssue.get(params.issue_number) ?? [];
      throw new Error(`Unexpected route: ${route}`);
    },
  };
  const context = {
    eventName: 'issues',
    payload: { action: 'closed', issue: eventIssue },
    repo: { owner: 'example', repo: 'market' },
    serverUrl: 'https://github.com',
    runId: 123,
  };
  const core = {
    info() {},
    error() {},
    setFailed: (message) => failures.push(message),
  };
  return {
    github,
    context,
    core,
    calls,
    created,
    comments,
    failures,
    execute: () => run(github, context, core),
  };
}

test('mentions all current assignees when every dependency is completed', async () => {
  const f = fixture();
  await f.execute();
  assert.equal(f.created.length, 1);
  assert.equal(f.created[0].issue_number, 20);
  assert.match(f.created[0].body, /@alice @bob/);
  assert.match(f.created[0].body, /선행 이슈 #10/);
  assert.match(f.created[0].body, /선행 이슈가 모두 완료/);
  assert.match(f.created[0].body, /PR의 main 병합/);
  assert.match(f.created[0].body, /actions\/runs\/123/);
});

test('reports open and not-planned dependencies without claiming readiness', async () => {
  const f = fixture({
    prerequisites: [
      source,
      { id: 101, number: 11, state: 'open' },
      { id: 102, number: 12, state: 'closed', state_reason: 'not_planned' },
    ],
  });
  await f.execute();
  assert.match(f.created[0].body, /#11, #12 \(완료 아님 종료\)/);
  assert.doesNotMatch(f.created[0].body, /선행 이슈가 모두 완료/);
});

test('skips not-planned closures and non-issue events', async () => {
  for (const options of [
    { eventIssue: { state_reason: 'not_planned' } },
    { eventIssue: { pull_request: {} } },
  ]) {
    const f = fixture(options);
    await f.execute();
    assert.equal(f.calls.length, 0);
  }
  const f = fixture();
  f.context.eventName = 'pull_request';
  await f.execute();
  assert.equal(f.calls.length, 0);
});

test('ignores stale events after reopening or a later completion', async () => {
  for (const currentSource of [
    { state: 'open', state_reason: 'reopened' },
    { closed_at: '2026-12-19T02:00:00Z' },
  ]) {
    const f = fixture({ currentSource });
    await f.execute();
    assert.equal(f.created.length, 0);
    assert.equal(f.calls.length, 1);
  }
});

test('skips closed, unassigned, pull-request and foreign-repository targets', async () => {
  const f = fixture({
    targets: [
      { ...target, state: 'closed' },
      { ...target, number: 21, assignees: [] },
      { ...target, number: 22, pull_request: {} },
      { ...target, number: 23, repository_url: `${repository}-other` },
    ],
  });
  await f.execute();
  assert.equal(f.created.length, 0);
});

test('rerunning the same completion does not post a duplicate', async () => {
  const f = fixture();
  await f.execute();
  await f.execute();
  assert.equal(f.created.length, 1);
});

test('only the Actions bot marker suppresses a notification', async () => {
  const f = fixture({
    comments: [
      {
        user: { login: 'someone' },
        body: '<!-- dependency-notification:example/market:100:2026-12-19T01:00:00Z -->',
      },
    ],
  });
  await f.execute();
  assert.equal(f.created.length, 1);
});

test('a new completion after reopening produces a new notification', async () => {
  const first = fixture();
  await first.execute();
  const second = fixture({
    comments: first.comments,
    eventIssue: { closed_at: '2026-12-20T01:00:00Z' },
  });
  await second.execute();
  assert.equal(second.created.length, 1);
});

test('rechecks the relationship and completed state before posting', async () => {
  for (const prerequisites of [[], [{ ...source, state: 'open' }]]) {
    const f = fixture({ prerequisites });
    await f.execute();
    assert.equal(f.created.length, 0);
  }
});

test('an API failure fails the job but permits other targets to be notified', async () => {
  const f = fixture({
    targets: [target, { ...target, number: 21 }],
    failTarget: 20,
  });
  await f.execute();
  assert.equal(f.created.length, 1);
  assert.equal(f.created[0].issue_number, 21);
  assert.equal(f.failures.length, 1);
});

test('no downstream dependencies means no notification', async () => {
  const f = fixture({ targets: [] });
  await f.execute();
  assert.equal(f.created.length, 0);
});

test('each downstream issue gets its own notification', async () => {
  const f = fixture({ targets: [target, { ...target, number: 21 }] });
  await f.execute();
  assert.deepEqual(
    f.created.map((item) => item.issue_number),
    [20, 21],
  );
  await f.execute();
  assert.equal(f.created.length, 2);
});

test('issue titles and bodies cannot inject extra mentions or script content', async () => {
  const f = fixture({
    eventIssue: { title: '@outsider ${process.env.TOKEN}', body: 'untrusted' },
  });
  await f.execute();
  assert.doesNotMatch(f.created[0].body, /@outsider|process.env|untrusted/);
});

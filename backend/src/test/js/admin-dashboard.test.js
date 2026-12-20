const test = require('node:test');
const assert = require('node:assert/strict');
const { initDashboard } = require('../../main/resources/static/admin-dashboard.js');

class Element {
    constructor(tagName = 'div') {
        this.tagName = tagName;
        this.children = [];
        this.listeners = {};
        this.attributes = {};
        this.style = {};
        this.value = '';
        this.hidden = true;
        this.disabled = false;
        this.ownText = '';
    }
    set textContent(value) { this.ownText = String(value); this.children = []; }
    get textContent() { return this.ownText + this.children.map(child => child.textContent).join(''); }
    appendChild(child) { this.children.push(child); return child; }
    replaceChildren() { this.children = []; this.ownText = ''; }
    setAttribute(key, value) { this.attributes[key] = value; }
    addEventListener(name, listener) { this.listeners[name] = listener; }
}

function setup(fetcher) {
    const elements = new Map();
    const document = {
        getElementById(id) {
            if (!elements.has(id)) elements.set(id, new Element());
            return elements.get(id);
        },
        createElement(tag) { return new Element(tag); }
    };
    const get = id => document.getElementById(id);
    get('admin-token').value = 'test-admin';
    return { dashboard: initDashboard(document, fetcher), get };
}

function response(data, status = 200) {
    return { ok: status === 200, status, json: async () => data };
}

function deferred() {
    let resolve;
    const promise = new Promise(done => { resolve = done; });
    return { promise, resolve };
}

const emptyMembers = { members: [], averageClubCount: 0, distribution: [] };
const concurrent = (one, all) => [
    { minimumBlockedProviders: 1, blockedMillis: one, ratio: 0.000001 },
    { minimumBlockedProviders: 2, blockedMillis: 0, ratio: 0 },
    { minimumBlockedProviders: 3, blockedMillis: all, ratio: 0 }
];
const aiProviders = {
    providers: [
        { provider: 'OPENAI', blocked: true, openedAt: '2026-12-20T09:30:15.123456', cause: 'SERVER_ERROR',
            nextProbeAt: '2026-12-20T09:31:15' },
        { provider: 'GEMINI', blocked: false, openedAt: null, cause: null, nextProbeAt: null }
    ],
    months: [
        { month: '2026-11', elapsedMillis: 2592000000, concurrent: concurrent(0, 0), providers: [
            { provider: 'OPENAI', openingCount: 0, blockedMillis: 0, availability: 1 },
            { provider: 'GEMINI', openingCount: 0, blockedMillis: 0, availability: 1 }] },
        { month: '2026-12', elapsedMillis: 1000000, concurrent: concurrent(3723000, 0), providers: [
            { provider: 'OPENAI', openingCount: 2, blockedMillis: 3723000, availability: 0.996277 },
            { provider: 'GEMINI', openingCount: 0, blockedMillis: 0, availability: 1 }] }
    ]
};

function routeStatistics(url) {
    if (url.endsWith('/clubs')) return response({ clubs: [] });
    if (url.endsWith('/books')) return response({ books: [] });
    if (url.endsWith('/ai-providers')) return response(aiProviders);
    return response(emptyMembers);
}

test('전체 조회는 네 API를 독립 호출하며 실패한 영역만 숨긴다', async () => {
    const calls = [];
    const { dashboard, get } = setup(async (url, options) => {
        calls.push({ url, options });
        if (url.endsWith('/books')) return response({}, 500);
        return routeStatistics(url);
    });

    await dashboard.refreshAllStatistics();

    assert.equal(calls.length, 4);
    assert.deepEqual(calls.map(call => call.url), [
        '/api/admin/dashboard/clubs', '/api/admin/dashboard/books', '/api/admin/dashboard/members',
        '/api/admin/dashboard/ai-providers'
    ]);
    assert.ok(calls.every(call => call.options.headers['X-Admin-Token'] === 'test-admin'
        && call.options.cache === 'no-store'));
    assert.equal(get('clubs-content').hidden, false);
    assert.equal(get('books-content').hidden, true);
    assert.equal(get('members-content').hidden, false);
    assert.equal(get('ai-providers-content').hidden, false);
    assert.match(get('books-status').textContent, /조회에 실패/);
});

test('영역 새로고침은 다른 영역 API를 호출하지 않고 모임 수와 상태를 표시한다', async () => {
    const calls = [];
    const { dashboard, get } = setup(async url => {
        calls.push(url);
        return response({ clubs: [{ clubId: 1, name: '여백', bookId: 7, bookTitle: '책',
            bookStatus: 'DELETED', memberCount: 0, commentCount: 3 }] });
    });
    await get('refresh-clubs').listeners.click();
    assert.deepEqual(calls, ['/api/admin/dashboard/clubs']);
    assert.equal(get('club-total').textContent, '1');
    assert.equal(get('clubs-body').children[0].children[4].textContent, '삭제됨');
    assert.equal(get('clubs-body').children[0].children[5].textContent, '0');
    assert.equal(get('clubs-body').children[0].children[6].textContent, '3');
});

test('평균은 소수 둘째 자리까지 표시하고 0개 참여 분포도 렌더링한다', async () => {
    const { dashboard, get } = setup(async () => response({
        members: [{ memberId: 1, nickname: '둘', clubCount: 2 }, { memberId: 2, nickname: '영', clubCount: 0 }],
        averageClubCount: 1,
        distribution: [{ clubCount: 0, memberCount: 1 }, { clubCount: 2, memberCount: 1 }]
    }));
    await dashboard.refreshStatisticsSection('members');
    assert.equal(get('member-average').textContent, '1.00');
    assert.equal(get('member-total').textContent, '2');
    assert.equal(get('distribution').children[0].textContent, '0개1명');
    assert.equal(get('distribution').children[1].textContent, '2개1명');
});

test('데이터가 없는 경우 각 영역의 빈 상태와 0 평균을 표시한다', async () => {
    const { dashboard, get } = setup(async url => routeStatistics(url));
    await dashboard.refreshAllStatistics();
    assert.match(get('clubs-body').textContent, /모임이 없습니다/);
    assert.match(get('books-body').textContent, /책이 없습니다/);
    assert.match(get('members-body').textContent, /회원이 없습니다/);
    assert.match(get('distribution').textContent, /회원이 없습니다/);
    assert.equal(get('member-average').textContent, '0.00');
});

test('토큰이 비어 있으면 API를 호출하지 않는다', async () => {
    let calls = 0;
    const { dashboard, get } = setup(async () => { calls++; });
    get('admin-token').value = '  ';
    await dashboard.refreshAllStatistics();
    assert.equal(calls, 0);
    assert.match(get('clubs-status').textContent, /토큰을 입력/);
});

test('기존 관리자 화면처럼 토큰 앞뒤 공백을 제거해 전송한다', async () => {
    let sentToken;
    const { dashboard, get } = setup(async (url, options) => {
        sentToken = options.headers['X-Admin-Token'];
        return response({ books: [] });
    });
    get('admin-token').value = '  test-admin  ';
    await dashboard.refreshStatisticsSection('books');
    assert.equal(sentToken, 'test-admin');
    assert.equal(get('books-content').hidden, false);
});

test('인증 오류 후 이전 결과를 숨기고 재조회 성공 시 복구한다', async () => {
    let status = 200;
    const { dashboard, get } = setup(async () => response({ books: [] }, status));
    await dashboard.refreshStatisticsSection('books');
    assert.equal(get('books-content').hidden, false);
    status = 401;
    await dashboard.refreshStatisticsSection('books');
    assert.equal(get('books-content').hidden, true);
    assert.match(get('books-status').textContent, /토큰을 확인/);
    assert.equal(get('refresh-books').disabled, false);
    status = 200;
    await dashboard.refreshStatisticsSection('books');
    assert.equal(get('books-content').hidden, false);
});

test('이전 요청이 늦게 도착해도 최신 조회 결과를 덮어쓰지 않는다', async () => {
    const first = deferred();
    let calls = 0;
    const { dashboard, get } = setup(async () => ++calls === 1 ? first.promise : response({ books: [] }));
    const pending = dashboard.refreshStatisticsSection('books');
    await dashboard.refreshStatisticsSection('books');
    first.resolve(response({ books: [{ bookId: 1, title: '오래된 결과', status: 'ACTIVE', clubCount: 3 }] }));
    await pending;
    assert.equal(get('book-total').textContent, '0');
    assert.doesNotMatch(get('books-body').textContent, /오래된/);
});

test('토큰을 바꾸면 표시된 데이터를 지우고 진행 중 요청의 응답을 무시한다', async () => {
    const pending = deferred();
    const { dashboard, get } = setup(async url => url.endsWith('/books')
        ? pending.promise : response(emptyMembers));
    await dashboard.refreshStatisticsSection('members');
    const request = dashboard.refreshStatisticsSection('books');
    get('admin-token').value = 'different-token';
    get('admin-token').listeners.input();
    pending.resolve(response({ books: [] }));
    await request;
    assert.equal(get('members-content').hidden, true);
    assert.equal(get('books-content').hidden, true);
    assert.equal(get('member-average').textContent, '—');
    assert.equal(get('members-body').children.length, 0);
    assert.equal(get('books-panel').attributes['aria-busy'], 'false');
});

test('책 제목에 HTML이 들어 있어도 텍스트로만 표시한다', async () => {
    const title = '<img src=x onerror=alert(1)>';
    const { dashboard, get } = setup(async () => response({ books: [
        { bookId: 1, title, status: 'ACTIVE', clubCount: 2 }
    ] }));
    await dashboard.refreshStatisticsSection('books');
    const titleCell = get('books-body').children[0].children[1];
    assert.equal(titleCell.textContent, title);
    assert.equal(titleCell.children.length, 0);
});

test('네트워크 오류 후 로딩을 해제하며 다른 영역은 계속 조회할 수 있다', async () => {
    const { dashboard, get } = setup(async url => {
        if (url.endsWith('/clubs')) throw new Error('네트워크 연결 실패');
        return response({ books: [] });
    });
    await dashboard.refreshStatisticsSection('clubs');
    await dashboard.refreshStatisticsSection('books');
    assert.equal(get('clubs-content').hidden, true);
    assert.equal(get('refresh-clubs').disabled, false);
    assert.equal(get('clubs-panel').attributes['aria-busy'], 'false');
    assert.equal(get('books-content').hidden, false);
});

test('AI 제공자 현재 상태와 월별 집계를 제공자·k별 행과 월별 열로 표시한다', async () => {
    const { dashboard, get } = setup(async url => routeStatistics(url));
    await dashboard.refreshStatisticsSection('ai-providers');

    const states = get('ai-providers-body').children;
    assert.equal(states[0].textContent, 'OPENAI막힘2026-12-20 09:30:15SERVER_ERROR2026-12-20 09:31:15');
    assert.equal(states[1].textContent, 'GEMINI정상———');
    assert.equal(get('ai-monthly-head').textContent, '제공자2026-112026-12');
    assert.equal(get('ai-monthly-body').children[0].children[2].textContent, '2회1시간 2분 3초99.6277%');
    assert.equal(get('ai-monthly-body').children[1].children[1].textContent, '0회0초100.0000%');
    const levels = get('ai-concurrent-body').children;
    assert.deepEqual(levels.map(row => row.children[0].textContent), ['1곳 이상', '2곳 이상', '모두 막힘']);
    assert.equal(levels[0].children[2].textContent, '1시간 2분 3초0.0001%');
    assert.deepEqual(get('ai-month').children.map(option => option.value), ['', '2026-12', '2026-11']);
});

test('달을 고르면 그 달의 차단 이력과 동시 차단 구간을 조회해 표시한다', async () => {
    const calls = [];
    const { dashboard, get } = setup(async url => {
        calls.push(url);
        return response({ month: '2026-12', openings: [
            { provider: 'GEMINI', cause: 'SLOW_RESPONSE', openedAt: '2026-12-03T01:02:03', closedAt: null,
                durationMillis: 500 },
            { provider: 'OPENAI', cause: 'SERVER_ERROR', openedAt: '2026-12-01T00:00:00',
                closedAt: '2026-12-01T00:00:02', durationMillis: 2000 }
        ], concurrent: [
            { minimumBlockedProviders: 1, segmentCount: 2, longestMillis: 2000, longestStartedAt: '2026-12-01T00:00:00' },
            { minimumBlockedProviders: 2, segmentCount: 0, longestMillis: null, longestStartedAt: null },
            { minimumBlockedProviders: 3, segmentCount: 0, longestMillis: null, longestStartedAt: null }
        ] });
    });
    get('ai-month').value = '2026-12';
    await get('ai-month').listeners.change();

    assert.deepEqual(calls, ['/api/admin/dashboard/ai-providers/months/2026-12']);
    assert.equal(get('ai-month-content').hidden, false);
    const openings = get('ai-openings-body').children;
    assert.equal(openings[0].textContent, 'GEMINISLOW_RESPONSE2026-12-03 01:02:03막혀 있음1초 미만');
    assert.equal(openings[1].textContent, 'OPENAISERVER_ERROR2026-12-01 00:00:002026-12-01 00:00:022초');
    const segments = get('ai-segments-body').children;
    assert.equal(segments[0].textContent, '1곳 이상22초2026-12-01 00:00:00');
    assert.equal(segments[2].textContent, '모두 막힘0——');
});

test('월별 상세 조회에 실패하면 이전 상세를 숨기고 오류를 표시한다', async () => {
    let status = 200;
    const { dashboard, get } = setup(async () => response({ month: '2026-12', openings: [], concurrent: [] }, status));
    await dashboard.loadMonthDetail('2026-12');
    assert.equal(get('ai-month-content').hidden, false);
    assert.match(get('ai-openings-body').textContent, /차단 이력이 없습니다/);

    status = 401;
    await dashboard.loadMonthDetail('2026-12');
    assert.equal(get('ai-month-content').hidden, true);
    assert.match(get('ai-month-status').textContent, /토큰을 확인/);
});

test('토큰을 바꾸면 AI 제공자 집계와 월별 상세를 지운다', async () => {
    const { dashboard, get } = setup(async url => url.includes('/months/')
        ? response({ month: '2026-12', openings: [], concurrent: [] }) : routeStatistics(url));
    await dashboard.refreshStatisticsSection('ai-providers');
    await dashboard.loadMonthDetail('2026-12');

    get('admin-token').value = 'different-token';
    get('admin-token').listeners.input();

    assert.equal(get('ai-providers-content').hidden, true);
    assert.equal(get('ai-month-content').hidden, true);
    assert.equal(get('ai-monthly-body').children.length, 0);
    assert.equal(get('ai-month').children.length, 0);
});

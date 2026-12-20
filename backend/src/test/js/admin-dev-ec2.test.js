const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const script = fs.readFileSync(path.join(__dirname, '../../main/resources/static/admin-dev-ec2.js'), 'utf8');

function harness(responses, confirm = true) {
    const calls = [];
    let timer;
    const elements = {};
    function get(id) {
        return elements[id] ??= {
            dataset: {}, value: '', disabled: false,
            addEventListener(type, handler) { this[type] = handler; }
        };
    }
    get('admin-token').value = 'admin-test';
    vm.runInNewContext(script, {
        document: { getElementById: get },
        window: { confirm: () => confirm },
        setTimeout(callback, delay) { timer = { callback, delay }; },
        clearTimeout() { timer = undefined; },
        fetch: async (url, options) => {
            calls.push([url, options.method, options.headers['X-Admin-Token']]);
            const data = responses.shift();
            return { ok: !data.message, json: async () => data };
        }
    });
    return { calls, get, timer: () => timer, click: action => get('dev-ec2-' + action).click() };
}

test('시작 직후 이전 상태가 반환돼도 실행 상태까지 제어 버튼을 잠근다', async () => {
    const h = harness(['stopped', 'pending', 'stopped', 'running'].map(state => ({ state })));
    await h.click('refresh');
    assert.equal(h.get('dev-ec2-start').disabled, false);
    assert.equal(h.get('dev-ec2-stop').disabled, true);
    await h.click('start');
    assert.deepEqual(h.calls[1], ['/api/admin/dev-ec2/start', 'POST', 'admin-test']);
    assert.equal(h.timer().delay, 5000);
    await h.timer().callback();
    assert.equal(h.get('dev-ec2-start').disabled, true);
    await h.timer().callback();
    assert.equal(h.get('dev-ec2-state').textContent, '실행 중');
    assert.equal(h.get('dev-ec2-stop').disabled, false);
    assert.equal(h.timer(), undefined);
});

test('중지 확인을 취소하면 요청을 보내지 않는다', async () => {
    const h = harness([{ state: 'running' }], false);
    await h.click('refresh');
    await h.click('stop');
    assert.deepEqual(h.calls, [['/api/admin/dev-ec2', 'GET', 'admin-test']]);
});

test('중지를 확인하면 POST 후 상태 조회만 반복한다', async () => {
    const h = harness([{ state: 'running' }, { state: 'stopping' }, { state: 'stopped' }]);
    await h.click('refresh');
    await h.click('stop');
    assert.equal(h.get('dev-ec2-stop').disabled, true);
    await h.timer().callback();
    assert.deepEqual(h.calls.slice(1), [
        ['/api/admin/dev-ec2/stop', 'POST', 'admin-test'],
        ['/api/admin/dev-ec2', 'GET', 'admin-test']
    ]);
    assert.equal(h.get('dev-ec2-start').disabled, false);
});

test('요청 실패 후 재시도 전에 상태를 다시 확인해야 한다', async () => {
    const h = harness([{ state: 'running' }, { message: '상태를 확인해 주세요.' }]);
    await h.click('refresh');
    await h.click('stop');
    assert.equal(h.get('dev-ec2-info').textContent, '상태를 확인해 주세요.');
    assert.equal(h.get('dev-ec2-stop').disabled, true);
    assert.equal(h.get('dev-ec2-refresh').disabled, false);
    assert.equal(h.timer(), undefined);
});

test('토큰을 지우면 자동 조회를 취소하고 이전 상태를 버린다', async () => {
    const h = harness([{ state: 'pending' }]);
    await h.click('refresh');
    h.get('admin-token').value = '';
    h.get('admin-token').input();
    assert.equal(h.timer(), undefined);
    await h.click('refresh');
    assert.equal(h.calls.length, 1);
    assert.equal(h.get('dev-ec2-state').textContent, '조회 전');
});

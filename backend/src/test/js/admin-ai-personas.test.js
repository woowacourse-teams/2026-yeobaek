const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const PERSONA_ID = 7;
const PROFILE_IMAGE_BYTES = 120;
const MAX_PROFILE_IMAGE_BYTES = 5 * 1024 * 1024;
const IMAGE_KEY = 'prefix/profiles/ai-personas/key';
const UPLOAD_URL = 'https://s3.example/upload';

const script = fs.readFileSync(path.join(__dirname, '../../main/resources/static/admin-ai-personas.js'), 'utf8');

function harness({ uploadFails = false, waitForUpload = Promise.resolve() } = {}) {
    const elements = new Map();
    const calls = [];
    let notifyUploadStarted;
    const uploadStarted = new Promise(resolve => { notifyUploadStarted = resolve; });
    const persona = { personaId: PERSONA_ID, name: '소크라테스', instructions: '질문한다',
        profileImageUrl: 'https://images.example/profile' };
    const document = { getElementById(id) {
        if (!elements.has(id)) {
            elements.set(id, { value: '', files: [], handlers: {},
                addEventListener(type, handler) { this.handlers[type] = handler; },
                replaceChildren() { this.options = []; },
                add(option) { this.options.push(option); },
                removeAttribute(attribute) { delete this[attribute]; }
            });
        }
        return elements.get(id);
    } };
    const sandbox = { document, Option: function(text, value) { this.text = text; this.value = value; },
        fetch: async (url, options) => {
            calls.push({ url, options });
            if (url === UPLOAD_URL) {
                notifyUploadStarted();
                await waitForUpload;
                return { ok: !uploadFails };
            }
            let data = persona;
            if (url.endsWith('upload-url')) {
                data = { profileImageKey: IMAGE_KEY, uploadUrl: UPLOAD_URL,
                    requiredHeaders: { 'Content-Type': 'image/png' } };
            } else if (options.method === 'GET') {
                data = [persona];
            }
            return { ok: true, json: async () => data };
        }
    };
    vm.runInNewContext(script, sandbox);
    return { get: id => document.getElementById(id), calls, uploadStarted };
}

test('이미지 업로드가 끝난 뒤 발급된 키로 페르소나를 저장한다', { timeout: 5000 }, async () => {
    let finishUpload;
    const waitForUpload = new Promise(resolve => { finishUpload = resolve; });
    const h = harness({ waitForUpload });
    h.get('ai-persona-name').value = '소크라테스';
    h.get('ai-persona-instructions').value = '질문한다';
    const file = { type: 'image/png', size: PROFILE_IMAGE_BYTES };
    h.get('ai-persona-image').files = [file];
    const submission = h.get('ai-persona-form').handlers.submit({ preventDefault() {} });

    try {
        await h.uploadStarted;

        assert.equal(h.calls.some(call => call.url === '/api/admin/ai-personas'
            && call.options.method === 'POST'), false);
        const upload = h.calls.find(call => call.url === UPLOAD_URL);
        assert.equal(upload.options.method, 'PUT');
        assert.equal(upload.options.body, file);
        assert.equal(upload.options.headers['Content-Type'], 'image/png');
    } finally {
        finishUpload();
        await submission;
    }

    const registration = h.calls.find(call => call.url === '/api/admin/ai-personas'
        && call.options.method === 'POST');
    assert.deepEqual(JSON.parse(registration.options.body),
        { name: '소크라테스', instructions: '질문한다', profileImageKey: IMAGE_KEY });
});

test('관리자 토큰은 관리자 API에만 보내고 S3 업로드에는 보내지 않는다', async () => {
    const h = harness();
    h.get('admin-token').value = 'secret';
    h.get('ai-persona-image').files = [{ type: 'image/png', size: PROFILE_IMAGE_BYTES }];

    await h.get('ai-persona-form').handlers.submit({ preventDefault() {} });

    const upload = h.calls.find(call => call.url === UPLOAD_URL);
    const adminCalls = h.calls.filter(call => call.url.startsWith('/api/admin/'));
    assert.equal(upload.options.headers['X-Admin-Token'], undefined);
    assert.ok(adminCalls.length > 0);
    for (const call of adminCalls) {
        assert.equal(call.options.headers['X-Admin-Token'], 'secret');
    }
});

test('S3 업로드 실패 시 페르소나를 저장하지 않는다', async () => {
    const h = harness({ uploadFails: true });
    h.get('ai-persona-image').files = [{ type: 'image/png', size: PROFILE_IMAGE_BYTES }];

    await h.get('ai-persona-form').handlers.submit({ preventDefault() {} });

    assert.equal(h.calls.some(call => call.url === '/api/admin/ai-personas'
        && call.options.method === 'POST'), false);
    assert.equal(h.get('ai-persona-result').textContent, '프로필 이미지 업로드에 실패했습니다.');
});

test('새 페르소나에 이미지가 없으면 요청을 보내지 않는다', async () => {
    const h = harness();

    await h.get('ai-persona-form').handlers.submit({ preventDefault() {} });

    assert.deepEqual(h.calls, []);
    assert.equal(h.get('ai-persona-result').textContent, '새 페르소나의 프로필 이미지를 선택하세요.');
});

for (const [description, file] of [
    ['지원하지 않는 형식', { type: 'image/gif', size: PROFILE_IMAGE_BYTES }],
    ['빈 파일', { type: 'image/png', size: 0 }],
    ['용량 한도 초과', { type: 'image/png', size: MAX_PROFILE_IMAGE_BYTES + 1 }]
]) {
    test(description + '의 이미지면 업로드와 저장 요청을 보내지 않는다', async () => {
        const h = harness();
        h.get('ai-persona-image').files = [file];

        await h.get('ai-persona-form').handlers.submit({ preventDefault() {} });

        assert.deepEqual(h.calls, []);
        assert.equal(h.get('ai-persona-result').textContent,
            '프로필 이미지는 5 MiB 이하의 JPEG, PNG, WebP 파일이어야 합니다.');
    });
}

for (const uploadFails of [false, true]) {
    test('이미지 업로드 ' + (uploadFails ? '실패' : '성공') + ' 후 저장 버튼을 다시 활성화한다', async () => {
        const h = harness({ uploadFails });
        h.get('ai-persona-image').files = [{ type: 'image/png', size: PROFILE_IMAGE_BYTES }];

        await h.get('ai-persona-form').handlers.submit({ preventDefault() {} });

        assert.equal(h.get('save-ai-persona').disabled, false);
    });
}

test('기존 페르소나는 파일 교체 없이 이름과 지침을 수정한다', async () => {
    const h = harness();
    await h.get('load-ai-personas').handlers.click();
    h.get('ai-persona-select').value = String(PERSONA_ID);
    h.get('ai-persona-select').handlers.change();
    h.get('ai-persona-name').value = '새 이름';

    await h.get('ai-persona-form').handlers.submit({ preventDefault() {} });

    const update = h.calls.find(call => call.options.method === 'PATCH');
    assert.equal(update.url, '/api/admin/ai-personas/' + PERSONA_ID);
    assert.deepEqual(JSON.parse(update.options.body), { name: '새 이름', instructions: '질문한다' });
    assert.equal(h.calls.some(call => call.url === UPLOAD_URL || call.url.endsWith('upload-url')), false);
});

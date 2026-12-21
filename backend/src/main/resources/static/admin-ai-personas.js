(() => {
    const select = document.getElementById('ai-persona-select');
    const nameInput = document.getElementById('ai-persona-name');
    const instructions = document.getElementById('ai-persona-instructions');
    const imageInput = document.getElementById('ai-persona-image');
    const preview = document.getElementById('ai-persona-preview');
    const result = document.getElementById('ai-persona-result');
    const saveButton = document.getElementById('save-ai-persona');
    const loadButton = document.getElementById('load-ai-personas');
    let personas = [];

    async function api(path, method, body) {
        const response = await fetch(path, {
            method,
            headers: {
                'Content-Type': 'application/json',
                'X-Admin-Token': document.getElementById('admin-token').value.trim()
            },
            body: body === undefined ? undefined : JSON.stringify(body)
        });
        const data = await response.json();
        if (!response.ok) {
            throw new Error(data.code + ': ' + data.message);
        }
        return data;
    }

    function showResult(message, failed) {
        result.textContent = message;
        result.className = 'result ' + (failed ? 'error' : 'ok');
    }

    function displaySelection() {
        const persona = personas.find(item => String(item.personaId) === select.value);
        nameInput.value = persona?.name ?? '';
        instructions.value = persona?.instructions ?? '';
        imageInput.value = '';
        imageInput.required = !persona;
        preview.hidden = !persona?.profileImageUrl;
        if (persona?.profileImageUrl) {
            preview.src = persona.profileImageUrl;
        } else {
            preview.removeAttribute('src');
        }
    }

    async function loadPersonas(selectedId = '') {
        personas = await api('/api/admin/ai-personas', 'GET');
        select.replaceChildren(new Option('새 페르소나', ''));
        personas.forEach(persona => select.add(new Option(persona.name, String(persona.personaId))));
        select.value = String(selectedId);
        displaySelection();
    }

    async function uploadImage(file) {
        if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type)
                || file.size < 1 || file.size > 5 * 1024 * 1024) {
            throw new Error('프로필 이미지는 5 MiB 이하의 JPEG, PNG, WebP 파일이어야 합니다.');
        }
        const target = await api('/api/admin/ai-persona-images/upload-url', 'POST', {
            contentType: file.type, contentLength: file.size
        });
        const uploaded = await fetch(target.uploadUrl, {
            method: 'PUT', headers: target.requiredHeaders, body: file
        });
        if (!uploaded.ok) {
            throw new Error('프로필 이미지 업로드에 실패했습니다.');
        }
        return target.profileImageKey;
    }

    loadButton.addEventListener('click', async () => {
        loadButton.disabled = true;
        try {
            await loadPersonas();
            showResult('페르소나 목록을 불러왔습니다.', false);
        } catch (error) {
            showResult(error.message, true);
        } finally {
            loadButton.disabled = false;
        }
    });

    select.addEventListener('change', displaySelection);
    document.getElementById('ai-persona-form').addEventListener('submit', async event => {
        event.preventDefault();
        const personaId = select.value;
        const file = imageInput.files[0];
        saveButton.disabled = true;
        select.disabled = true;
        loadButton.disabled = true;
        try {
            const body = { name: nameInput.value, instructions: instructions.value };
            if (file) {
                body.profileImageKey = await uploadImage(file);
            } else if (!personaId) {
                throw new Error('새 페르소나의 프로필 이미지를 선택하세요.');
            }
            const path = '/api/admin/ai-personas' + (personaId ? '/' + personaId : '');
            const saved = await api(path, personaId ? 'PATCH' : 'POST', body);
            await loadPersonas(saved.personaId);
            showResult('페르소나를 저장했습니다.', false);
        } catch (error) {
            showResult(error.message, true);
        } finally {
            saveButton.disabled = false;
            select.disabled = false;
            loadButton.disabled = false;
        }
    });
    displaySelection();
})();

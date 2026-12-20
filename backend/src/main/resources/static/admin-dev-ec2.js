(() => {
    const token = document.getElementById('admin-token');
    const badge = document.getElementById('dev-ec2-state');
    const info = document.getElementById('dev-ec2-info');
    const refresh = document.getElementById('dev-ec2-refresh');
    const start = document.getElementById('dev-ec2-start');
    const stop = document.getElementById('dev-ec2-stop');
    const labels = {
        stopped: '중지됨', pending: '시작 중', running: '실행 중',
        stopping: '중지 중', 'shutting-down': '종료 중', terminated: '종료됨'
    };
    let timer;
    let revision = 0;

    function display(state, message, busy = false) {
        badge.textContent = labels[state] ?? state;
        badge.dataset.state = state;
        info.textContent = message;
        refresh.disabled = busy;
        start.disabled = busy || state !== 'stopped';
        stop.disabled = busy || state !== 'running';
    }

    async function request(action = '', remaining = 36, expected = '') {
        clearTimeout(timer);
        const current = ++revision;
        if (!token.value.trim()) {
            display('조회 전', '관리자 토큰을 입력하세요.');
            return;
        }
        display('확인 중', 'AWS에 요청하고 있습니다.', true);
        try {
            const response = await fetch('/api/admin/dev-ec2' + action, {
                method: action ? 'POST' : 'GET',
                headers: { 'X-Admin-Token': token.value.trim() },
                cache: 'no-store'
            });
            const data = await response.json();
            if (current !== revision) return;
            if (!response.ok) {
                display('확인 필요', data.message || '서버 상태를 다시 조회하세요.');
                return;
            }
            const state = data.state;
            const target = expected || (state === 'pending' ? 'running' : state === 'stopping' ? 'stopped' : '');
            if (target && target !== state && ['pending', 'stopping', 'running', 'stopped'].includes(state)) {
                if (!remaining) {
                    display('확인 필요', '자동 조회가 끝났습니다. 잠시 후 상태를 다시 조회하세요.');
                    return;
                }
                display(target === 'running' ? 'pending' : 'stopping', '5초마다 상태를 확인합니다.', true);
                timer = setTimeout(() => request('', remaining - 1, target), 5000);
                return;
            }
            const guidance = {
                running: 'EC2가 켜져 있습니다. 앱 기동과 DNS 갱신에는 시간이 더 걸릴 수 있습니다.',
                stopped: '개발 서버를 시작할 수 있습니다.'
            };
            display(state, guidance[state] ?? '이 상태에서는 서버를 제어할 수 없습니다.');
        } catch {
            if (current === revision) display('확인 필요', '응답을 받지 못했습니다. 상태를 다시 조회하세요.');
        }
    }

    token.addEventListener('input', () => {
        revision++;
        clearTimeout(timer);
        display('조회 전', '관리자 토큰이 변경되었습니다. 상태를 다시 조회하세요.');
    });
    refresh.addEventListener('click', () => request());
    start.addEventListener('click', () => request('/start'));
    stop.addEventListener('click', () => {
        if (window.confirm('개발 서버를 중지하시겠습니까?\n\n다른 팀원이 사용 중이거나 배포 및 모니터링이 진행 중일 수 있습니다.\n중지하기 전에 팀원에게 확인해 주세요.')) {
            return request('/stop');
        }
    });
})();

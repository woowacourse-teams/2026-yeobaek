(() => {
    const token = document.getElementById('admin-token');
    const badge = document.getElementById('dev-ec2-state');
    const info = document.getElementById('dev-ec2-info');
    const refresh = document.getElementById('dev-ec2-refresh');
    const start = document.getElementById('dev-ec2-start');
    const stop = document.getElementById('dev-ec2-stop');
    const minutes = document.getElementById('dev-ec2-minutes');
    const extend = document.getElementById('dev-ec2-extend');
    const schedule = document.getElementById('dev-ec2-schedule');
    const seoul = new Intl.DateTimeFormat('ko-KR', {
        timeZone: 'Asia/Seoul', month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit', hourCycle: 'h23'
    });
    let stopAt;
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
        minutes.disabled = start.disabled;
        extend.disabled = true;
        schedule.hidden = true;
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
                const warning = action.startsWith('/start') ? ' 서버가 켜졌다면 예약을 확인하고 예약이 없으면 직접 중지하세요.' : '';
                display('확인 필요', (data.message || '서버 상태를 다시 조회하세요.') + warning);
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
            if (state === 'running' && data.stopAt) {
                stopAt = data.stopAt;
                const left = Math.max(0, Math.ceil(data.remainingSeconds / 60));
                const hours = Math.floor(left / 60);
                const duration = hours ? hours + '시간 ' + (left % 60) + '분' : left + '분';
                display(state, left ? '팀원과 사용 시간을 공유합니다. 배포와 모니터링 중에도 시간이 만료되면 중지됩니다.'
                    : '중지 예정 시각이 지났습니다. 계속 실행 중이면 개발 서버의 타이머를 확인하세요.');
                schedule.hidden = false;
                schedule.textContent = '자동 중지 예정 ' + seoul.format(new Date(stopAt)) + ' (한국 시간) · '
                    + (left ? '남은 시간 ' + duration : '중지 처리 대기 중');
                extend.disabled = !left;
                timer = setTimeout(() => request(), 30000);
                return;
            }
            if (state === 'running' && target === 'running' && remaining) {
                display(state, '자동 중지 예약을 확인하고 있습니다.');
                timer = setTimeout(() => request('', Math.min(remaining - 1, 2), target), 5000);
                return;
            }
            const guidance = {
                running: '자동 중지 예약이 없습니다. 사용 후 직접 중지하세요.',
                stopped: '선택한 시간이 지나면 서버가 자동으로 중지됩니다. 배포와 모니터링 시간도 고려해 주세요.'
            };
            display(state, guidance[state] ?? '이 상태에서는 서버를 제어할 수 없습니다.');
        } catch {
            if (current === revision) display('확인 필요', '응답을 받지 못했습니다. 상태와 자동 중지 예약을 다시 조회하세요.');
        }
    }

    token.addEventListener('input', () => {
        revision++;
        clearTimeout(timer);
        display('조회 전', '관리자 토큰이 변경되었습니다. 상태를 다시 조회하세요.');
    });
    refresh.addEventListener('click', () => request());
    start.addEventListener('click', () => request('/start?minutes=' + minutes.value));
    extend.addEventListener('click', () => request('/extend?expectedStopAt=' + encodeURIComponent(stopAt)));
    stop.addEventListener('click', () => {
        if (window.confirm('개발 서버를 중지하시겠습니까?\n\n다른 팀원이 사용 중이거나 배포 및 모니터링이 진행 중일 수 있습니다.\n중지하기 전에 팀원에게 확인해 주세요.')) {
            return request('/stop');
        }
    });
})();

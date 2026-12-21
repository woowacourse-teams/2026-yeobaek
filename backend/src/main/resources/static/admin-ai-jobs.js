(() => {
    const rows = document.getElementById('ai-job-rows');
    const detail = document.getElementById('ai-job-detail');
    const title = document.getElementById('ai-job-title');
    const warning = document.getElementById('ai-job-warning');
    const request = document.getElementById('ai-job-request');
    const cancelReason = document.getElementById('ai-job-cancel-reason');
    const requestFields = {
        instructions: document.getElementById('ai-job-instructions'),
        input: document.getElementById('ai-job-input'),
        outputFormat: document.getElementById('ai-job-output-format')
    };
    const requestLabels = { instructions: '지시문', input: '입력', outputFormat: '출력 형식' };
    const unusableOutputs = document.getElementById('ai-job-unusable-outputs');
    const unusableOutputList = document.getElementById('ai-job-unusable-output-list');
    const responseForm = document.getElementById('ai-job-response-form');
    const response = document.getElementById('ai-job-response');
    const result = document.getElementById('ai-job-result');
    const loadButton = document.getElementById('load-ai-jobs');
    const retryButton = document.getElementById('retry-ai-job');
    const submitButton = document.getElementById('submit-ai-job-response');
    const types = {
        reply: { label: '답변', path: '/api/admin/ai-reply-jobs/' },
        autoComment: { label: '자동 댓글', path: '/api/admin/ai-auto-comment-jobs/' }
    };
    let selected = null;

    async function api(path, method, body) {
        const answer = await fetch(path, {
            method,
            headers: {
                'Content-Type': 'application/json',
                'X-Admin-Token': document.getElementById('admin-token').value.trim()
            },
            body: body === undefined ? undefined : JSON.stringify(body)
        });
        const data = answer.status === 204 ? null : await answer.json();
        if (!answer.ok) {
            throw new Error(data.code + ': ' + data.message);
        }
        return data;
    }

    function showResult(message, failed) {
        result.textContent = message;
        result.className = 'result ' + (failed ? 'error' : 'ok');
    }

    function target(type, job) {
        return type === 'reply'
            ? '질문 ' + job.questionCommentId + ' / 참여자 ' + job.aiParticipantId
            : '참여자 ' + job.aiParticipantId + ' / 문단 ' + job.fromPassageSequence + '~' + job.toPassageSequence;
    }

    function addRow(type, job) {
        const row = rows.insertRow();
        [types[type].label, job.jobId, target(type, job), job.firstAttemptedAt ?? '', job.consecutiveFailures,
            job.recoveries + (job.recoveryLimitReached ? ' (상한)' : '')]
            .forEach(value => { row.insertCell().textContent = String(value); });
        const button = document.createElement('button');
        button.type = 'button';
        button.textContent = '열기';
        button.addEventListener('click', () => openJob(type, job.jobId));
        row.insertCell().append(button);
    }

    async function loadJobs() {
        const jobs = await api('/api/admin/ai-jobs/failed', 'GET');
        rows.replaceChildren();
        jobs.replyJobs.forEach(job => addRow('reply', job));
        jobs.autoCommentJobs.forEach(job => addRow('autoComment', job));
        return jobs.replyJobs.length + jobs.autoCommentJobs.length;
    }

    async function openJob(type, jobId) {
        try {
            const found = await api(types[type].path + jobId, 'GET');
            selected = { type, jobId };
            title.textContent = types[type].label + ' 작업 ' + jobId + ' (' + found.job.status + ')';
            warning.hidden = !found.job.recoveryLimitReached;
            const generation = found.generationRequest;
            Object.entries(requestFields).forEach(([key, field]) => { field.value = generation ? generation[key] : ''; });
            request.hidden = !generation;
            cancelReason.hidden = !!generation;
            cancelReason.textContent = generation ? '' : '생성할 대상이 없습니다: ' + found.cancelReason;
            showUnusableOutputs(found.unusableOutputs);
            const failed = found.job.status === 'FAILED';
            retryButton.hidden = !failed;
            responseForm.hidden = !failed;
            response.value = '';
            detail.hidden = false;
            showResult('작업을 불러왔습니다.', false);
        } catch (error) {
            showResult(error.message, true);
        }
    }

    function showUnusableOutputs(outputs) {
        unusableOutputList.replaceChildren(...outputs.map(output => {
            const item = document.createElement('div');
            const heading = document.createElement('p');
            heading.textContent = output.createdAt + ' · ' + output.provider
                + (output.model ? ' (' + output.model + ')' : '') + ' · ' + output.reason;
            const text = document.createElement('textarea');
            text.readOnly = true;
            text.value = output.output;
            item.append(heading, text);
            return item;
        }));
        unusableOutputs.hidden = outputs.length === 0;
    }

    async function run(button, action) {
        button.disabled = true;
        try {
            await action();
        } catch (error) {
            showResult(error.message, true);
        } finally {
            button.disabled = false;
        }
    }

    loadButton.addEventListener('click', () => run(loadButton, async () => {
        const count = await loadJobs();
        detail.hidden = true;
        selected = null;
        showResult('실패 작업 ' + count + '건을 불러왔습니다.', false);
    }));

    retryButton.addEventListener('click', () => run(retryButton, async () => {
        await api(types[selected.type].path + selected.jobId + '/retry', 'POST');
        detail.hidden = true;
        await loadJobs();
        showResult('작업 ' + selected.jobId + '을 재처리 대기열에 넣었습니다.', false);
    }));

    document.getElementById('ai-job-open-form').addEventListener('submit', event => {
        event.preventDefault();
        openJob(document.getElementById('ai-job-open-type').value,
            Number(document.getElementById('ai-job-open-id').value));
    });

    document.getElementById('copy-ai-job-request').addEventListener('click', async () => {
        const prompt = Object.entries(requestFields)
            .map(([key, field]) => '## ' + requestLabels[key] + '\n' + field.value)
            .join('\n\n');
        try {
            await navigator.clipboard.writeText(prompt);
            showResult('프롬프트 전체를 복사했습니다.', false);
        } catch (error) {
            showResult('복사하지 못했습니다: ' + error.message, true);
        }
    });

    responseForm.addEventListener('submit', event => {
        event.preventDefault();
        run(submitButton, async () => {
            const submitted = await api(types[selected.type].path + selected.jobId + '/response', 'POST',
                { responseText: response.value });
            detail.hidden = true;
            await loadJobs();
            showResult(submitted.jobStatus === 'SUCCEEDED'
                ? '댓글 ' + submitted.commentId + '을 게시했습니다.'
                : '작업이 취소되어 게시하지 않았습니다: ' + submitted.cancelReason, false);
        });
    });
})();

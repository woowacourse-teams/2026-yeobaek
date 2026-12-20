(function (root) {
    'use strict';

    function initDashboard(document, fetcher) {
        const areas = ['clubs', 'books', 'members', 'ai-providers'];
        const versions = { clubs: 0, books: 0, members: 0, 'ai-providers': 0 };
        let monthVersion = 0;
        const tokenInput = document.getElementById('admin-token');
        const number = new Intl.NumberFormat('ko-KR');
        const getElementById = (id) => document.getElementById(id);

        function appendTextCell(row, text, numeric) {
            const td = document.createElement('td');
            td.textContent = text;
            if (numeric) td.className = 'number';
            row.appendChild(td);
            return td;
        }

        function appendBookStatusCell(row, status) {
            const td = appendTextCell(row, '');
            const badge = document.createElement('span');
            badge.className = status === 'DELETED' ? 'badge deleted' : 'badge';
            badge.textContent = status === 'DELETED' ? '삭제됨' : '활성';
            td.appendChild(badge);
        }

        function renderTableRows(id, items, columns, emptyMessage, render) {
            const body = getElementById(id);
            body.replaceChildren();
            if (items.length === 0) {
                const row = document.createElement('tr');
                const td = appendTextCell(row, emptyMessage);
                td.colSpan = columns;
                td.className = 'empty';
                body.appendChild(row);
                return;
            }
            for (const item of items) {
                const row = document.createElement('tr');
                render(row, item);
                body.appendChild(row);
            }
        }

        function renderClubActivityStatistics(data) {
            getElementById('club-total').textContent = number.format(data.clubs.length);
            renderTableRows('clubs-body', data.clubs, 7, '아직 만들어진 모임이 없습니다.', (row, club) => {
                appendTextCell(row, club.clubId);
                appendTextCell(row, club.name);
                appendTextCell(row, club.bookId);
                appendTextCell(row, club.bookTitle);
                appendBookStatusCell(row, club.bookStatus);
                appendTextCell(row, number.format(club.memberCount), true);
                appendTextCell(row, number.format(club.commentCount), true);
            });
        }

        function renderBookClubStatistics(data) {
            getElementById('book-total').textContent = number.format(data.books.length);
            renderTableRows('books-body', data.books, 4, '아직 등록된 책이 없습니다.', (row, book) => {
                appendTextCell(row, book.bookId);
                appendTextCell(row, book.title);
                appendBookStatusCell(row, book.status);
                appendTextCell(row, number.format(book.clubCount), true);
            });
        }

        function renderMemberParticipationStatistics(data) {
            getElementById('member-total').textContent = number.format(data.members.length);
            getElementById('member-average').textContent = Number(data.averageClubCount).toFixed(2);
            renderTableRows('members-body', data.members, 3, '아직 등록된 회원이 없습니다.', (row, member) => {
                appendTextCell(row, member.memberId);
                appendTextCell(row, member.nickname);
                appendTextCell(row, number.format(member.clubCount), true);
            });
            const distribution = getElementById('distribution');
            distribution.replaceChildren();
            if (data.distribution.length === 0) {
                const message = document.createElement('p');
                message.className = 'empty';
                message.textContent = '아직 등록된 회원이 없습니다.';
                distribution.appendChild(message);
                return;
            }
            const maximum = data.distribution.reduce((max, bucket) => Math.max(max, bucket.memberCount), 1);
            for (const bucket of data.distribution) {
                const row = document.createElement('div');
                row.className = 'distribution-row';
                const label = document.createElement('span');
                label.textContent = number.format(bucket.clubCount) + '개';
                const track = document.createElement('div');
                track.className = 'bar-track';
                track.setAttribute('aria-hidden', 'true');
                const bar = document.createElement('div');
                bar.className = 'bar';
                bar.style.width = (bucket.memberCount / maximum * 100) + '%';
                track.appendChild(bar);
                const count = document.createElement('span');
                count.className = 'number';
                count.textContent = number.format(bucket.memberCount) + '명';
                row.appendChild(label);
                row.appendChild(track);
                row.appendChild(count);
                distribution.appendChild(row);
            }
        }

        function formatDuration(millis) {
            if (millis === 0) return '0초';
            if (millis < 1000) return '1초 미만';
            let seconds = Math.floor(millis / 1000);
            const parts = [];
            for (const [unit, size] of [['일', 86400], ['시간', 3600], ['분', 60]]) {
                if (seconds >= size) {
                    parts.push(Math.floor(seconds / size) + unit);
                    seconds %= size;
                }
            }
            if (seconds > 0) parts.push(seconds + '초');
            return parts.join(' ');
        }

        function formatDateTime(value) {
            return value ? String(value).slice(0, 19).replace('T', ' ') : '—';
        }

        function formatRatio(ratio) {
            return (Number(ratio) * 100).toFixed(4) + '%';
        }

        function appendLinesCell(row, lines) {
            const td = appendTextCell(row, '', true);
            const box = document.createElement('div');
            box.className = 'cell-lines';
            lines.forEach((line, index) => {
                const element = document.createElement(index === 0 ? 'span' : 'small');
                element.textContent = line;
                box.appendChild(element);
            });
            td.appendChild(box);
        }

        function renderMonthHeader(id, firstLabel, months) {
            const head = getElementById(id);
            head.replaceChildren();
            for (const label of [firstLabel, ...months.map(month => month.month)]) {
                const th = document.createElement('th');
                th.scope = 'col';
                th.textContent = label;
                head.appendChild(th);
            }
        }

        function renderAiProviderStatistics(data) {
            renderTableRows('ai-providers-body', data.providers, 5, '제공자가 없습니다.', (row, provider) => {
                appendTextCell(row, provider.provider);
                const td = appendTextCell(row, '');
                const badge = document.createElement('span');
                badge.className = provider.blocked ? 'badge blocked' : 'badge';
                badge.textContent = provider.blocked ? '막힘' : '정상';
                td.appendChild(badge);
                appendTextCell(row, formatDateTime(provider.openedAt));
                appendTextCell(row, provider.cause || '—');
                appendTextCell(row, formatDateTime(provider.nextProbeAt));
            });
            renderMonthHeader('ai-monthly-head', '제공자', data.months);
            renderTableRows('ai-monthly-body', data.providers, data.months.length + 1, '제공자가 없습니다.',
                (row, provider) => {
                    appendTextCell(row, provider.provider);
                    for (const month of data.months) {
                        const outage = month.providers.find(item => item.provider === provider.provider);
                        appendLinesCell(row, [number.format(outage.openingCount) + '회',
                            formatDuration(outage.blockedMillis), formatRatio(outage.availability)]);
                    }
                });
            renderMonthHeader('ai-concurrent-head', '동시 차단', data.months);
            const levels = data.months.length === 0 ? [] : data.months[0].concurrent
                .map(item => item.minimumBlockedProviders);
            renderTableRows('ai-concurrent-body', levels, data.months.length + 1, '집계할 달이 없습니다.',
                (row, level) => {
                    appendTextCell(row, level === levels.length ? '모두 막힘' : level + '곳 이상');
                    for (const month of data.months) {
                        const outage = month.concurrent.find(item => item.minimumBlockedProviders === level);
                        appendLinesCell(row, [formatDuration(outage.blockedMillis), formatRatio(outage.ratio)]);
                    }
                });
            const select = getElementById('ai-month');
            select.replaceChildren();
            const placeholder = document.createElement('option');
            placeholder.value = '';
            placeholder.textContent = '달을 고르세요';
            select.appendChild(placeholder);
            for (const month of [...data.months].reverse()) {
                const option = document.createElement('option');
                option.value = month.month;
                option.textContent = month.month;
                select.appendChild(option);
            }
            select.value = '';
            resetMonthDetail('달을 고르면 그 달의 차단 이력을 보여 줍니다.', false);
        }

        function resetMonthDetail(message, error) {
            monthVersion++;
            getElementById('ai-month-content').hidden = true;
            getElementById('ai-openings-body').replaceChildren();
            getElementById('ai-segments-body').replaceChildren();
            const status = getElementById('ai-month-status');
            status.className = error ? 'status error' : 'status';
            status.textContent = message;
        }

        function renderMonthDetail(data) {
            const levels = data.concurrent.length;
            renderTableRows('ai-segments-body', data.concurrent, 4, '집계할 구간이 없습니다.', (row, item) => {
                appendTextCell(row, item.minimumBlockedProviders === levels
                    ? '모두 막힘' : item.minimumBlockedProviders + '곳 이상');
                appendTextCell(row, number.format(item.segmentCount), true);
                appendTextCell(row, item.longestMillis === null ? '—' : formatDuration(item.longestMillis), true);
                appendTextCell(row, formatDateTime(item.longestStartedAt));
            });
            renderTableRows('ai-openings-body', data.openings, 5, '이 달에는 차단 이력이 없습니다.', (row, opening) => {
                appendTextCell(row, opening.provider);
                appendTextCell(row, opening.cause);
                appendTextCell(row, formatDateTime(opening.openedAt));
                appendTextCell(row, opening.closedAt ? formatDateTime(opening.closedAt) : '막혀 있음');
                appendTextCell(row, formatDuration(opening.durationMillis), true);
            });
        }

        async function loadMonthDetail(month) {
            const token = tokenInput.value.trim();
            if (!month) {
                resetMonthDetail('달을 고르면 그 달의 차단 이력을 보여 줍니다.', false);
                return;
            }
            if (!token) {
                resetMonthDetail('관리자 토큰을 입력해 주세요.', true);
                return;
            }
            resetMonthDetail(month + ' 차단 이력을 불러오는 중입니다.', false);
            const version = monthVersion;
            const failureMessage = '조회에 실패했습니다. 다시 골라 주세요.';
            try {
                const response = await fetcher('/api/admin/dashboard/ai-providers/months/' + month, {
                    headers: { 'X-Admin-Token': token }, cache: 'no-store'
                });
                if (!response.ok) {
                    throw new Error(response.status === 401 ? '관리자 토큰을 확인해 주세요.' : failureMessage);
                }
                const data = await response.json();
                if (monthVersion !== version || tokenInput.value.trim() !== token) return;
                renderMonthDetail(data);
                getElementById('ai-month-content').hidden = false;
                getElementById('ai-month-status').textContent = month + ' · 갱신 완료 · '
                    + new Date().toLocaleString('ko-KR');
            } catch (error) {
                if (monthVersion !== version || tokenInput.value.trim() !== token) return;
                resetMonthDetail(error.message === '관리자 토큰을 확인해 주세요.' ? error.message : failureMessage, true);
            }
        }

        const statisticRenderers = {
            clubs: renderClubActivityStatistics,
            books: renderBookClubStatistics,
            members: renderMemberParticipationStatistics,
            'ai-providers': renderAiProviderStatistics
        };

        function showSectionStatus(area, text, error) {
            const status = getElementById(area + '-status');
            status.className = error ? 'status error' : 'status';
            status.textContent = text;
        }

        async function refreshStatisticsSection(area) {
            const version = ++versions[area];
            const token = tokenInput.value.trim();
            const button = getElementById('refresh-' + area);
            const panel = getElementById(area + '-panel');
            const content = getElementById(area + '-content');
            content.hidden = true;
            if (!token) {
                showSectionStatus(area, '관리자 토큰을 입력해 주세요.', true);
                button.disabled = false;
                panel.setAttribute('aria-busy', 'false');
                return;
            }
            button.disabled = true;
            panel.setAttribute('aria-busy', 'true');
            showSectionStatus(area, '현재 현황을 불러오는 중입니다.', false);
            let failureMessage = '조회에 실패했습니다. 다시 새로고침해 주세요.';
            try {
                const response = await fetcher('/api/admin/dashboard/' + area, {
                    headers: { 'X-Admin-Token': token }, cache: 'no-store'
                });
                if (!response.ok) {
                    failureMessage = response.status === 401
                        ? '관리자 토큰을 확인해 주세요.'
                        : failureMessage;
                    throw new Error(failureMessage);
                }
                const data = await response.json();
                if (versions[area] !== version || tokenInput.value.trim() !== token) return;
                statisticRenderers[area](data);
                content.hidden = false;
                showSectionStatus(area, '갱신 완료 · ' + new Date().toLocaleString('ko-KR'), false);
            } catch {
                if (versions[area] !== version || tokenInput.value.trim() !== token) return;
                showSectionStatus(area, failureMessage, true);
            } finally {
                if (versions[area] === version) {
                    button.disabled = false;
                    panel.setAttribute('aria-busy', 'false');
                }
            }
        }

        function refreshAllStatistics() {
            return Promise.all(areas.map(refreshStatisticsSection));
        }

        function clearStatisticsForTokenChange() {
            for (const area of areas) {
                versions[area]++;
                getElementById(area + '-content').hidden = true;
                getElementById(area + '-body').replaceChildren();
                getElementById('refresh-' + area).disabled = false;
                getElementById(area + '-panel').setAttribute('aria-busy', 'false');
                showSectionStatus(area, '관리자 토큰을 입력한 뒤 조회해 주세요.', false);
            }
            getElementById('distribution').replaceChildren();
            for (const id of ['ai-monthly-head', 'ai-monthly-body', 'ai-concurrent-head', 'ai-concurrent-body',
                'ai-month']) {
                getElementById(id).replaceChildren();
            }
            resetMonthDetail('달을 고르면 그 달의 차단 이력을 보여 줍니다.', false);
            for (const id of ['club-total', 'book-total', 'member-total', 'member-average']) {
                getElementById(id).textContent = '—';
            }
        }

        getElementById('refresh-all').addEventListener('click', refreshAllStatistics);
        for (const area of areas) {
            getElementById('refresh-' + area)
                .addEventListener('click', () => refreshStatisticsSection(area));
        }
        tokenInput.addEventListener('input', clearStatisticsForTokenChange);
        const monthSelect = getElementById('ai-month');
        monthSelect.addEventListener('change', () => loadMonthDetail(monthSelect.value));
        return { refreshAllStatistics, refreshStatisticsSection, clearStatisticsForTokenChange, loadMonthDetail };
    }

    if (typeof module !== 'undefined' && module.exports) module.exports = { initDashboard };
    if (root.document) initDashboard(root.document, root.fetch.bind(root));
}(typeof window === 'undefined' ? globalThis : window));

/* field-loop PC Web · 原生 JS（无框架、无构建链） */
(function () {
    'use strict';

    var MODE_LABELS = { replay: '离线回放', live: '真实模型' };
    var STATUS_META = {
        PASS: { label: '通过', tone: 'ok', desc: '首轮校验即通过，无需修复。' },
        REPAIRED: { label: '修复通过', tone: 'repaired', desc: '经过定向修复后通过全部阻塞规则。' },
        NEEDS_REVIEW: { label: '待复核', tone: 'warn', desc: '仍有阻塞问题，需要人工复核。' },
        ERROR: { label: '出错', tone: 'danger', desc: '抽取过程出错，未产生可用结果。' }
    };
    var FIELD_LABELS = {
        bankName: '开户行',
        accountName: '户名',
        accountNumber: '账号',
        currency: '币种',
        periodStart: '账期开始',
        periodEnd: '账期结束',
        openingBalance: '期初余额',
        closingBalance: '期末余额',
        date: '日期',
        description: '摘要',
        amount: '发生额',
        balance: '余额'
    };
    var TXN_FIELD_ORDER = ['date', 'description', 'amount', 'balance'];
    var MAX_FILE_BYTES = 512 * 1024;
    var PAGE_SIZE = 10;
    var ESCAPE_MAP = { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' };

    var state = {
        samples: [],
        samplesLoaded: false,
        samplesLoading: false,
        mode: 'replay',
        inputTab: 'paste',
        file: null,
        page: 1,
        total: 0,
        currentView: 'workbench',
        detailId: null,
        detailSeq: 0
    };
    var historySeq = 0;
    var dragDepth = 0;

    function $(selector, root) {
        return (root || document).querySelector(selector);
    }

    function $$(selector, root) {
        return Array.prototype.slice.call((root || document).querySelectorAll(selector));
    }

    function escapeHtml(value) {
        return String(value == null ? '' : value).replace(/[&<>"']/g, function (ch) {
            return ESCAPE_MAP[ch];
        });
    }

    function formatValue(value) {
        if (value === null || value === undefined) {
            return '—';
        }
        if (typeof value === 'object') {
            try {
                return JSON.stringify(value);
            } catch (e) {
                return String(value);
            }
        }
        return String(value);
    }

    function formatCount(value) {
        var n = Number(value == null ? 0 : value);
        return Number.isFinite(n) ? n.toLocaleString('zh-CN') : '0';
    }

    function formatBytes(bytes) {
        if (bytes < 1024) {
            return bytes + ' B';
        }
        return (bytes / 1024).toFixed(1) + ' KB';
    }

    function latencyParts(ms) {
        var n = Number(ms == null ? 0 : ms);
        if (!Number.isFinite(n) || n < 0) {
            n = 0;
        }
        if (n < 1000) {
            return { value: String(Math.round(n)), unit: 'ms' };
        }
        return { value: (n / 1000).toFixed(2), unit: 's' };
    }

    function formatLatency(ms) {
        var parts = latencyParts(ms);
        return parts.value + ' ' + parts.unit;
    }

    function formatDate(iso) {
        if (!iso) {
            return '—';
        }
        var d = new Date(iso);
        if (Number.isNaN(d.getTime())) {
            return String(iso);
        }
        return d.toLocaleString('zh-CN', {
            year: 'numeric',
            month: '2-digit',
            day: '2-digit',
            hour: '2-digit',
            minute: '2-digit',
            second: '2-digit',
            hour12: false
        });
    }

    function formatConfidence(value) {
        if (value === null || value === undefined) {
            return '—';
        }
        var n = Number(value);
        if (!Number.isFinite(n)) {
            return String(value);
        }
        if (n >= 0 && n <= 1) {
            return Math.round(n * 100) + '%';
        }
        return String(n);
    }

    function shortId(id) {
        return String(id == null ? '' : id).slice(0, 8);
    }

    function modeLabel(mode) {
        var raw = String(mode == null ? '' : mode);
        return MODE_LABELS[raw.toLowerCase()] || raw || '—';
    }

    function normalizeStatus(status) {
        return String(status == null ? '' : status).toUpperCase();
    }

    function statusMeta(status) {
        var key = normalizeStatus(status);
        return STATUS_META[key] || { label: key || '未知', tone: 'neutral', desc: '' };
    }

    function statusBadge(status, extraClass) {
        var meta = statusMeta(status);
        return '<span class="badge tone-' + meta.tone + (extraClass ? ' ' + extraClass : '') + '">'
            + escapeHtml(meta.label) + '</span>';
    }

    function valuesEqual(a, b) {
        if (a === b) {
            return true;
        }
        if (a === null || a === undefined || b === null || b === undefined) {
            return false;
        }
        if (typeof a === 'object' || typeof b === 'object') {
            try {
                return JSON.stringify(a) === JSON.stringify(b);
            } catch (e) {
                return false;
            }
        }
        return String(a) === String(b);
    }

    function asObject(value) {
        return value && typeof value === 'object' && !Array.isArray(value) ? value : {};
    }

    function showError(el, message) {
        if (!el) {
            return;
        }
        el.textContent = message;
        el.hidden = false;
    }

    function hideError(el) {
        if (el) {
            el.hidden = true;
        }
    }

    async function requestJson(url, options) {
        var response;
        try {
            response = await fetch(url, options);
        } catch (err) {
            throw new Error('无法连接服务，请确认应用已启动后重试。');
        }
        var text = await response.text();
        var payload = null;
        if (text) {
            try {
                payload = JSON.parse(text);
            } catch (err) {
                payload = null;
            }
        }
        if (!response.ok) {
            var message = payload && (payload.error || payload.message);
            if (!message) {
                message = '请求失败（HTTP ' + response.status + '）';
            }
            var error = new Error(message);
            error.status = response.status;
            throw error;
        }
        if (payload === null) {
            throw new Error('服务返回了无法解析的响应。');
        }
        return payload;
    }

    /* ============================ 工作台交互 ============================ */

    function setMode(mode) {
        if (mode !== 'replay' && mode !== 'live') {
            mode = 'replay';
        }
        state.mode = mode;
        $$('.seg-btn').forEach(function (btn) {
            var active = btn.dataset.mode === mode;
            btn.setAttribute('aria-checked', String(active));
            btn.tabIndex = active ? 0 : -1;
            btn.classList.toggle('is-active', active);
        });
        var hint = $('#mode-hint');
        if (mode === 'live') {
            hint.classList.add('is-live');
            hint.textContent = '真实模型：调用服务端配置的 OpenAI 兼容模型，会产生模型调用费用；服务端未配置 API Key 时将返回错误。';
        } else {
            hint.classList.remove('is-live');
            hint.textContent = '离线回放：使用内置合成样例的回放脚本，不调用模型；输入文本需与内置样例原文完全一致。';
        }
        hideError($('#form-error'));
    }

    function setInputTab(tab) {
        if (tab !== 'paste' && tab !== 'file') {
            tab = 'paste';
        }
        state.inputTab = tab;
        $$('.tab').forEach(function (btn) {
            var active = btn.dataset.tab === tab;
            btn.classList.toggle('is-active', active);
            btn.setAttribute('aria-selected', String(active));
            btn.tabIndex = active ? 0 : -1;
        });
        $('#panel-paste').hidden = tab !== 'paste';
        $('#panel-file').hidden = tab !== 'file';
        hideError($('#form-error'));
    }

    function updateCharCount() {
        var length = $('#doc-text').value.length;
        $('#char-count').textContent = length.toLocaleString('zh-CN') + ' 字符';
    }

    function clearSelectedFile() {
        state.file = null;
        var input = $('#file-input');
        if (input) {
            input.value = '';
        }
        var chip = $('#file-chip');
        if (chip) {
            chip.hidden = true;
            chip.removeAttribute('title');
        }
    }

    function acceptFile(file) {
        var formError = $('#form-error');
        hideError(formError);
        clearSelectedFile();
        if (!file) {
            return;
        }
        var lowerName = String(file.name || '').toLowerCase();
        if (!lowerName.endsWith('.txt') && !lowerName.endsWith('.md')) {
            showError(formError, '仅支持 .txt 或 .md 文本文件。');
            return;
        }
        if (file.size === 0) {
            showError(formError, '所选文件内容为空，请换一个文件。');
            return;
        }
        if (file.size > MAX_FILE_BYTES) {
            showError(formError, '文件过大（' + formatBytes(file.size) + '），最大支持 512 KB。');
            return;
        }
        state.file = file;
        var chip = $('#file-chip');
        $('#file-name').textContent = file.name;
        $('#file-meta').textContent = formatBytes(file.size);
        chip.title = file.name;
        chip.hidden = false;
    }

    async function loadSamples() {
        if (state.samplesLoading) {
            return;
        }
        state.samplesLoading = true;
        var select = $('#sample-select');
        var loadBtn = $('#load-sample');
        var hint = $('#sample-hint');
        loadBtn.disabled = true;
        try {
            var list = await requestJson('/api/samples');
            state.samples = Array.isArray(list) ? list : [];
            state.samplesLoaded = true;
            if (!state.samples.length) {
                select.innerHTML = '<option value="">暂无内置样例</option>';
                select.disabled = true;
                hint.textContent = '服务端未提供内置样例，可直接粘贴文本。';
                return;
            }
            select.innerHTML = state.samples.map(function (sample, index) {
                var category = sample.category || '样例';
                var name = sample.filename || sample.id || ('样例 ' + (index + 1));
                return '<option value="' + index + '">' + escapeHtml(category) + ' · ' + escapeHtml(name) + '</option>';
            }).join('');
            select.disabled = false;
            loadBtn.disabled = false;
            hint.textContent = '样例均为合成数据；回放模式仅支持内置样例原文。';
        } catch (err) {
            state.samplesLoaded = false;
            state.samples = [];
            select.innerHTML = '<option value="">样例加载失败</option>';
            select.disabled = true;
            hint.textContent = '内置样例暂时无法读取：' + err.message;
        } finally {
            state.samplesLoading = false;
        }
    }

    function ensureSamples() {
        if (!state.samplesLoaded && !state.samplesLoading) {
            loadSamples();
        }
    }

    function setSubmitting(loading) {
        var btn = $('#submit-btn');
        var label = $('.btn-label', btn);
        btn.disabled = loading;
        btn.classList.toggle('is-loading', loading);
        btn.setAttribute('aria-busy', String(loading));
        label.textContent = loading ? '抽取中…' : '开始抽取';
    }

    function setLocation(hash) {
        if (window.location.hash === hash) {
            route();
        } else {
            window.location.hash = hash;
        }
    }

    async function handleSubmit(event) {
        event.preventDefault();
        var formError = $('#form-error');
        hideError(formError);
        var body;
        if (state.inputTab === 'paste') {
            var text = $('#doc-text').value;
            if (!text.trim()) {
                showError(formError, '请先粘贴对账单文本，或从下方载入一份内置样例。');
                $('#doc-text').focus();
                return;
            }
            body = new FormData();
            body.append('mode', state.mode);
            body.append('text', text);
        } else {
            if (!state.file) {
                showError(formError, '请先选择要抽取的 .txt 或 .md 文件。');
                return;
            }
            body = new FormData();
            body.append('mode', state.mode);
            body.append('file', state.file, state.file.name);
        }
        setSubmitting(true);
        try {
            var detail = await requestJson('/api/extractions', { method: 'POST', body: body });
            if (!detail || !detail.id) {
                throw new Error('服务未返回运行记录编号。');
            }
            state.page = 1;
            setLocation('#/runs/' + encodeURIComponent(detail.id));
        } catch (err) {
            showError(formError, err.message || '提交失败，请稍后重试。');
        } finally {
            setSubmitting(false);
        }
    }

    /* ============================ 历史记录 ============================ */

    function renderHistory(items) {
        var tablePanel = $('#history-table-panel');
        var emptyPanel = $('#history-empty');
        var tbody = $('#history-body');
        if (!items.length) {
            tbody.innerHTML = '';
            tablePanel.hidden = true;
            emptyPanel.hidden = false;
            return;
        }
        tablePanel.hidden = false;
        emptyPanel.hidden = true;
        tbody.innerHTML = items.map(function (item) {
            var id = item.id == null ? '' : String(item.id);
            var meta = statusMeta(item.status);
            var itemModeLabel = modeLabel(item.mode);
            return '<tr>'
                + '<td><div class="doc-cell"><span class="doc-name">' + escapeHtml(item.filename || '未命名文档') + '</span>'
                + '<span class="doc-id" title="' + escapeHtml(id) + '">' + escapeHtml(shortId(id)) + '</span></div></td>'
                + '<td>' + statusBadge(item.status) + '</td>'
                + '<td><span class="mode-text">' + escapeHtml(itemModeLabel) + '</span></td>'
                + '<td class="mono-cell">' + escapeHtml(formatLatency(item.latencyMs)) + '</td>'
                + '<td class="time-cell">' + escapeHtml(formatDate(item.createdAt)) + '</td>'
                + '<td class="col-action"><a class="view-link" href="#/runs/' + encodeURIComponent(id) + '">查看</a></td>'
                + '</tr>';
        }).join('');

        var totalPages = Math.max(1, Math.ceil(state.total / PAGE_SIZE));
        $('#history-page-info').textContent = '第 ' + state.page + ' / ' + totalPages + ' 页 · 共 ' + formatCount(state.total) + ' 条';
        $('#history-prev').disabled = state.page <= 1;
        $('#history-next').disabled = state.page >= totalPages;
    }

    async function loadHistory(page) {
        var requestedPage = Math.max(1, Number(page) || 1);
        var seq = ++historySeq;
        state.page = requestedPage;
        var errorEl = $('#history-error');
        var tablePanel = $('#history-table-panel');
        var emptyPanel = $('#history-empty');
        var tbody = $('#history-body');
        var refreshBtn = $('#history-refresh');
        var refreshIcon = $('.refresh-icon', refreshBtn);

        hideError(errorEl);
        emptyPanel.hidden = true;
        tablePanel.hidden = false;
        tablePanel.setAttribute('aria-busy', 'true');
        tbody.innerHTML = '<tr><td colspan="6" class="table-state"><span class="spinner" aria-hidden="true"></span> 正在读取历史记录…</td></tr>';
        refreshBtn.disabled = true;
        refreshIcon.classList.add('spin');

        try {
            var data = await requestJson('/api/extractions?page=' + requestedPage + '&size=' + PAGE_SIZE);
            if (seq !== historySeq || state.currentView !== 'history') {
                return;
            }
            state.total = Number(data.total) || 0;
            state.page = Number(data.page) || requestedPage;
            var items = Array.isArray(data.items) ? data.items : [];
            var totalPages = Math.max(1, Math.ceil(state.total / PAGE_SIZE));
            if (!items.length && state.total > 0 && state.page > totalPages) {
                loadHistory(totalPages);
                return;
            }
            renderHistory(items);
        } catch (err) {
            if (seq !== historySeq) {
                return;
            }
            tablePanel.hidden = true;
            tbody.innerHTML = '';
            showError(errorEl, err.message || '历史记录加载失败，请稍后重试。');
        } finally {
            if (seq === historySeq) {
                tablePanel.removeAttribute('aria-busy');
                refreshBtn.disabled = false;
                refreshIcon.classList.remove('spin');
            }
        }
    }

    /* ============================ 查看详情：字段与证据 ============================ */

    function unionPaths(initialFields, finalFields) {
        var seen = {};
        var out = [];
        finalFields.concat(initialFields).forEach(function (field) {
            if (field && field.path != null && !seen[field.path]) {
                seen[field.path] = true;
                out.push(field.path);
            }
        });
        return out;
    }

    function isTransactionPath(path) {
        return path === 'transactions' || /^transactions\[\d+\]\./.test(path);
    }

    function transactionsOf(field) {
        return field && Array.isArray(field.value) ? field.value : [];
    }

    function isAmountPath(path) {
        return /(^|\.)(amount|balance|openingBalance|closingBalance)$/.test(path);
    }

    function renderTopFields(initialMap, finalMap, paths) {
        return paths.map(function (path) {
            var initial = initialMap[path];
            var finalField = finalMap[path];
            var changed = !valuesEqual(initial && initial.value, finalField && finalField.value)
                || Boolean(initial) !== Boolean(finalField);
            var label = FIELD_LABELS[path] || path;
            var pathHtml = FIELD_LABELS[path] ? '<span class="field-path">' + escapeHtml(path) + '</span>' : '';
            var provenance = finalField && finalField.provenance;
            var finalValue = formatValue(finalField && finalField.value);
            var rawNote = '';
            if (finalField && finalField.rawValue !== null && finalField.rawValue !== undefined
                && String(finalField.rawValue) !== String(finalField.value)) {
                rawNote = '<span class="raw-note">原始值：' + escapeHtml(formatValue(finalField.rawValue)) + '</span>';
            }
            return '<tr class="' + (changed ? 'row-changed' : '') + '">'
                + '<td><div class="field-name"><span class="field-label">' + escapeHtml(label)
                + (changed ? '<span class="changed-tag">已修复</span>' : '') + '</span>' + pathHtml + '</div></td>'
                + '<td><span class="field-value' + (changed ? ' is-changed' : '') + (isAmountPath(path) ? ' amount' : '') + '">'
                + escapeHtml(finalValue) + '</span>' + rawNote + '</td>'
                + '<td><span class="field-initial' + (changed ? ' is-changed' : '') + '">'
                + escapeHtml(initial && initial.value !== null && initial.value !== undefined ? formatValue(initial.value) : '缺失') + '</span></td>'
                + '<td>' + (provenance ? '<span class="prov">' + escapeHtml(provenance) + '</span>' : '<span class="muted-dash">—</span>') + '</td>'
                + '<td><span class="conf">' + escapeHtml(formatConfidence(finalField && finalField.confidence)) + '</span></td>'
                + '</tr>';
        }).join('');
    }

    function renderTransactions(initialList, finalList) {
        var count = Math.max(initialList.length, finalList.length);
        if (!count) {
            return '';
        }
        var cards = [];
        for (var i = 0; i < count; i++) {
            var initial = asObject(initialList[i]);
            var finalTxn = asObject(finalList[i]);
            var names = [];
            Object.keys(initial).concat(Object.keys(finalTxn)).forEach(function (name) {
                if (names.indexOf(name) < 0) {
                    names.push(name);
                }
            });
            names.sort(function (a, b) {
                var ai = TXN_FIELD_ORDER.indexOf(a);
                var bi = TXN_FIELD_ORDER.indexOf(b);
                if (ai < 0 && bi < 0) {
                    return a.localeCompare(b);
                }
                if (ai < 0) {
                    return 1;
                }
                if (bi < 0) {
                    return -1;
                }
                return ai - bi;
            });
            var rowChanged = false;
            var fieldsHtml = names.map(function (name) {
                var hasInitial = Object.prototype.hasOwnProperty.call(initial, name);
                var hasFinal = Object.prototype.hasOwnProperty.call(finalTxn, name);
                var changed = !hasInitial || !hasFinal || !valuesEqual(initial[name], finalTxn[name]);
                if (changed) {
                    rowChanged = true;
                }
                var label = FIELD_LABELS[name] || name;
                var finalValue = hasFinal ? formatValue(finalTxn[name]) : '缺失';
                return '<div class="txn-field' + (changed ? ' is-changed' : '') + '">'
                    + '<p class="txn-label">' + escapeHtml(label) + (changed ? ' · 已修复' : '') + '</p>'
                    + '<span class="field-value' + (changed ? ' is-changed' : '') + (isAmountPath(name) ? ' amount' : '') + '">'
                    + escapeHtml(finalValue) + '</span>'
                    + (changed ? '<p class="txn-initial">首轮：' + escapeHtml(hasInitial ? formatValue(initial[name]) : '缺失') + '</p>' : '')
                    + '</div>';
            }).join('');
            cards.push('<div class="txn-card">'
                + '<div class="txn-head"><span class="txn-index">交易 ' + String(i + 1).padStart(2, '0')
                + '<span class="txn-path">transactions[' + i + ']</span></span>'
                + (rowChanged ? '<span class="txn-changed-tag">较首轮已修正</span>' : '')
                + '</div>'
                + '<div class="txn-fields">' + fieldsHtml + '</div>'
                + '</div>');
        }
        return cards.join('');
    }

    /* ============================ 查看详情：校验报告与修复审计 ============================ */

    function renderIssue(issue) {
        var severity = String(issue && issue.severity || '').toUpperCase();
        var isWarning = severity === 'WARNING';
        var sevClass = isWarning ? 'warning' : 'blocking';
        var sevLabel = isWarning ? '提示' : '阻塞';
        var paths = Array.isArray(issue && issue.fieldPaths) ? issue.fieldPaths : [];
        var hasExpected = issue && issue.expected !== null && issue.expected !== undefined;
        var hasActual = issue && issue.actual !== null && issue.actual !== undefined;
        var diffHtml = '';
        if (hasExpected || hasActual) {
            diffHtml = '<div class="issue-diff">'
                + (hasExpected ? '<div class="diff-box"><span class="diff-label">期望</span><span class="diff-val">' + escapeHtml(formatValue(issue.expected)) + '</span></div>' : '')
                + (hasActual ? '<div class="diff-box"><span class="diff-label">实际</span><span class="diff-val">' + escapeHtml(formatValue(issue.actual)) + '</span></div>' : '')
                + '</div>';
        }
        return '<article class="issue issue-' + sevClass + '">'
            + '<div class="issue-head"><span class="issue-sev ' + sevClass + '">' + sevLabel + '</span>'
            + (issue && issue.code ? '<code class="issue-code">' + escapeHtml(issue.code) + '</code>' : '')
            + (issue && issue.ruleId ? '<span class="issue-rule">' + escapeHtml(issue.ruleId) + '</span>' : '')
            + '</div>'
            + '<p class="issue-msg">' + escapeHtml(issue && issue.message || '') + '</p>'
            + (paths.length ? '<div class="issue-paths">' + paths.map(function (p) {
                return '<span class="path-chip">' + escapeHtml(p) + '</span>';
            }).join('') + '</div>' : '')
            + diffHtml
            + '</article>';
    }

    function renderIssueColumn(title, issues, status) {
        var body;
        if (issues.length) {
            body = issues.map(renderIssue).join('');
        } else if (status === 'ERROR') {
            body = '<div class="empty-note">抽取失败，未生成校验问题。</div>';
        } else {
            body = '<div class="issue-empty">没有校验问题</div>';
        }
        return '<div class="issue-col">'
            + '<div class="issue-col-head"><h3 class="issue-col-title">' + escapeHtml(title) + '</h3>'
            + '<span class="issue-count">' + escapeHtml(formatCount(issues.length)) + ' 个问题</span></div>'
            + '<div class="issue-col-body">' + body + '</div>'
            + '</div>';
    }

    function renderAudit(repairLog, status, finalBlocking) {
        if (!repairLog.length) {
            if (status === 'ERROR') {
                return '<div class="empty-note">抽取过程出错，未进入修复阶段。</div>';
            }
            return '<div class="empty-note">首轮校验即通过，未触发定向修复。</div>';
        }
        var html = repairLog.map(function (round, index) {
            round = asObject(round);
            var attempt = round.attempt == null ? index + 1 : round.attempt;
            var before = asObject(round.beforeValues);
            var after = asObject(round.afterValues);
            var keys = [];
            Object.keys(before).concat(Object.keys(after)).forEach(function (key) {
                if (keys.indexOf(key) < 0) {
                    keys.push(key);
                }
            });
            var targets = Array.isArray(round.targetPaths) ? round.targetPaths : [];
            var triggered = Array.isArray(round.triggeredIssues) ? round.triggeredIssues : [];
            var resolved = Array.isArray(round.resolvedIssues) ? round.resolvedIssues : [];
            var remaining = Array.isArray(round.remainingIssues) ? round.remainingIssues : [];
            var usage = asObject(round.usage);
            var progressed = Boolean(round.progressed);

            var targetHtml = targets.length
                ? '<div class="audit-row"><span class="audit-row-label">修复目标</span>' + targets.map(function (t) {
                    return '<span class="path-chip">' + escapeHtml(t) + '</span>';
                }).join('') + '</div>'
                : '';
            var triggerHtml = triggered.length
                ? '<div class="audit-row"><span class="audit-row-label">触发问题</span>' + triggered.map(function (item) {
                    return item && (item.code || item.ruleId)
                        ? '<span class="issue-code">' + escapeHtml(item.code || item.ruleId) + '</span>' : '';
                }).join('') + '</div>'
                : '';
            var mapHtml = keys.length
                ? '<div class="audit-map-wrap"><table class="audit-map"><thead><tr><th>字段路径</th><th>修复前</th><th>修复后</th></tr></thead><tbody>'
                    + keys.map(function (key) {
                        return '<tr><td class="map-key">' + escapeHtml(key) + '</td>'
                            + '<td class="map-before">' + escapeHtml(formatValue(before[key])) + '</td>'
                            + '<td class="map-after">' + escapeHtml(formatValue(after[key])) + '</td></tr>';
                    }).join('')
                    + '</tbody></table></div>'
                : '';
            var resolvedPills = resolved.map(function (item) {
                var code = item && (item.code || item.ruleId);
                return code ? '<span class="audit-result-pill">' + escapeHtml(code) + '</span>' : '';
            }).join('');
            var remainingPills = remaining.map(function (item) {
                var code = item && (item.code || item.ruleId);
                return code ? '<span class="audit-result-pill remaining">' + escapeHtml(code) + '</span>' : '';
            }).join('');
            var resultHtml = '<div class="audit-result"><span>本轮解决 ' + escapeHtml(formatCount(resolved.length)) + ' 个阻塞问题</span>'
                + resolvedPills
                + (remaining.length
                    ? '<span>剩余 ' + escapeHtml(formatCount(remaining.length)) + ' 个：</span>' + remainingPills
                    : '<span class="audit-result-pill">无剩余阻塞</span>')
                + '</div>';

            return '<article class="audit-round">'
                + '<div class="audit-head"><h3 class="audit-title"><span class="audit-round-no">' + escapeHtml(attempt) + '</span>第 ' + escapeHtml(attempt) + ' 轮修复</h3>'
                + '<div class="audit-meta"><span class="audit-progressed ' + (progressed ? 'yes' : 'no') + '">'
                + (progressed ? '有进展' : '无进展，停止修复') + '</span>'
                + '<span>' + escapeHtml(formatLatency(round.latencyMs)) + '</span>'
                + '<span>' + escapeHtml(formatCount(usage.totalTokens || 0)) + ' tokens</span></div></div>'
                + '<div class="audit-body">' + targetHtml + triggerHtml + mapHtml + resultHtml + '</div>'
                + '</article>';
        }).join('');
        if (status === 'REPAIRED') {
            html += '<div class="audit-end">定向修复完成：最终校验无阻塞问题。</div>';
        } else if (status === 'NEEDS_REVIEW') {
            html += '<div class="audit-end warn">修复已停止：仍有 ' + escapeHtml(formatCount(finalBlocking)) + ' 个阻塞问题，需要人工复核。</div>';
        } else if (status === 'ERROR') {
            html += '<div class="audit-end warn">修复过程中出现错误，最终结果不可用。</div>';
        }
        return html;
    }

    /* ============================ 查看详情：整体渲染 ============================ */

    function schemaLabel(detail) {
        var id = detail.schemaId || '—';
        var version = detail.schemaVersion == null ? '' : String(detail.schemaVersion);
        if (!version || version === 'null') {
            return id;
        }
        return id + ' v' + version.replace(/^v/i, '');
    }

    function renderMetric(label, valueHtml, note, extraClass) {
        return '<div class="metric ' + (extraClass || '') + '">'
            + '<p class="metric-label">' + escapeHtml(label) + '</p>'
            + '<p class="metric-value">' + valueHtml + '</p>'
            + '<p class="metric-note">' + escapeHtml(note) + '</p>'
            + '</div>';
    }

    function renderDetail(detail) {
        var outcome = asObject(detail.outcome);
        var initialOutput = asObject(outcome.initialOutput);
        var finalOutput = asObject(outcome.output);
        var initialReport = asObject(outcome.initialReport);
        var finalReport = asObject(detail.report);
        if (!Object.keys(finalReport).length) {
            finalReport = asObject(outcome.finalReport);
        }
        var repairLog = Array.isArray(detail.repairLog) ? detail.repairLog
            : (Array.isArray(outcome.repairLog) ? outcome.repairLog : []);
        var usage = asObject(detail.usage);
        if (!Object.keys(usage).length) {
            usage = asObject(outcome.usage);
        }
        var initialFields = Array.isArray(initialOutput.fields) ? initialOutput.fields : [];
        var finalFields = Array.isArray(finalOutput.fields) ? finalOutput.fields : [];
        var initialIssues = Array.isArray(initialReport.issues) ? initialReport.issues : [];
        var finalIssues = Array.isArray(finalReport.issues) ? finalReport.issues : [];
        var initialMap = {};
        initialFields.forEach(function (field) {
            if (field && field.path != null) {
                initialMap[field.path] = field;
            }
        });
        var finalMap = {};
        finalFields.forEach(function (field) {
            if (field && field.path != null) {
                finalMap[field.path] = field;
            }
        });

        var status = normalizeStatus(detail.status || outcome.status || 'ERROR');
        var meta = statusMeta(status);
        var filename = detail.filename || '未命名文档';
        var runModeLabel = modeLabel(detail.mode);
        var initialBlocking = initialIssues.filter(function (i) {
            return String(i && i.severity || '').toUpperCase() === 'BLOCKING';
        }).length;
        var finalBlocking = finalIssues.filter(function (i) {
            return String(i && i.severity || '').toUpperCase() === 'BLOCKING';
        }).length;
        var totalTokens = Number(usage.totalTokens || 0);
        var latencyMs = detail.latencyMs != null ? detail.latencyMs : outcome.latencyMs;
        var latency = latencyParts(latencyMs);
        var errorMessage = detail.errorMessage || outcome.errorMessage || '';

        var statusDescription = meta.desc;
        if (status === 'REPAIRED') {
            statusDescription = '经过 ' + repairLog.length + ' 轮定向修复后通过全部阻塞规则。';
        } else if (status === 'NEEDS_REVIEW') {
            statusDescription = '仍有 ' + finalBlocking + ' 个阻塞问题，需要人工复核。';
        }

        var html = '';
        html += '<header class="panel detail-head">'
            + '<div class="detail-heading">'
            + '<p class="detail-eyebrow">RUN · ' + escapeHtml(shortId(detail.id)) + '</p>'
            + '<h1 class="detail-title" id="detail-title">' + escapeHtml(filename) + '</h1>'
            + '<div class="meta-row">'
            + '<span class="meta-chip">' + escapeHtml(runModeLabel) + '</span>'
            + '<span class="meta-chip mono">' + escapeHtml(schemaLabel(detail)) + '</span>'
            + '<span class="meta-text">' + escapeHtml(formatDate(detail.createdAt)) + '</span>'
            + '</div></div>'
            + '<div class="verdict"><span class="verdict-label">最终判定</span>'
            + statusBadge(status, 'badge-large')
            + '<p class="verdict-sub">' + escapeHtml(statusDescription) + '</p></div>'
            + '</header>';

        if (status === 'ERROR' && errorMessage) {
            html += '<div class="form-error big-error" role="alert"><p>' + escapeHtml(errorMessage) + '</p></div>';
        }

        var blockValue = escapeHtml(formatCount(initialBlocking))
            + '<span class="metric-arrow">→</span>'
            + escapeHtml(formatCount(finalBlocking))
            + '<span class="metric-unit">个阻塞</span>';
        var repairNote;
        if (status === 'PASS') {
            repairNote = '首轮通过，无需修复';
        } else if (status === 'REPAIRED') {
            repairNote = '定向修复后通过';
        } else if (status === 'NEEDS_REVIEW') {
            repairNote = repairLog.length ? '修复已停止，仍未通过' : '未进入修复，仍需复核';
        } else {
            repairNote = repairLog.length ? '修复阶段后出错' : '抽取出错，未进入修复';
        }
        var repairHtml = escapeHtml(formatCount(repairLog.length)) + '<span class="metric-unit">轮</span>';
        var tokenNote = totalTokens === 0
            ? '本次运行未产生 Token 消耗'
            : '输入 ' + formatCount(usage.inputTokens || 0) + ' · 输出 ' + formatCount(usage.outputTokens || 0);
        var tokenHtml = escapeHtml(formatCount(totalTokens)) + '<span class="metric-unit">tokens</span>';
        var latencyHtml = escapeHtml(latency.value) + '<span class="metric-unit">' + escapeHtml(latency.unit) + '</span>';
        html += '<div class="metrics">'
            + renderMetric('阻塞问题', blockValue, '首轮 → 最终', finalBlocking === 0 ? 'is-good' : 'is-alert')
            + renderMetric('修复轮次', repairHtml, repairNote, repairLog.length > 0 && status === 'REPAIRED' ? 'is-repaired' : '')
            + renderMetric('Token 用量', tokenHtml, tokenNote, '')
            + renderMetric('耗时', latencyHtml, '服务端记录的整次运行耗时', '')
            + '</div>';

        var allPaths = unionPaths(initialFields, finalFields);
        var topPaths = allPaths.filter(function (path) {
            return path !== 'transactions';
        });
        var initialTransactions = transactionsOf(initialMap.transactions);
        var finalTransactions = transactionsOf(finalMap.transactions);
        var hasTransactionFields = initialTransactions.length > 0 || finalTransactions.length > 0;
        var txnHtml = renderTransactions(initialTransactions, finalTransactions);

        html += '<section class="panel section-panel">'
            + '<div class="section-head"><div><h2 class="section-title">字段结果</h2>'
            + '<p class="section-sub">每个字段保留最终值、首轮值、原文出处与置信度；与首轮不一致的字段以琥珀色标出。</p></div>'
            + '<span class="legend"><span class="legend-dot"></span>较首轮已修正</span></div>';
        if (topPaths.length) {
            html += '<div class="table-wrap"><table class="fields-table"><thead><tr>'
                + '<th scope="col">字段</th><th scope="col">最终值</th><th scope="col">首轮值</th>'
                + '<th scope="col">原文出处 / 来源</th><th scope="col">置信度</th>'
                + '</tr></thead><tbody>'
                + renderTopFields(initialMap, finalMap, topPaths)
                + '</tbody></table></div>';
        } else if (!hasTransactionFields) {
            html += '<div class="empty-note">此次运行没有可展示的字段结果。</div>';
        }
        if (hasTransactionFields) {
            html += '<div class="section-head txn-section-head"><div><h2 class="section-title">交易明细</h2>'
                + '<p class="section-sub">共 ' + escapeHtml(formatCount(finalTransactions.length)) + ' 笔交易；较首轮修正的字段标记为琥珀色，并附首轮值。</p></div></div>'
                + '<div class="txn-grid">' + txnHtml + '</div>';
        }
        html += '</section>';

        html += '<section class="panel section-panel">'
            + '<div class="section-head"><div><h2 class="section-title">校验报告</h2>'
            + '<p class="section-sub">首轮与最终两次确定性校验结果对照；只有阻塞问题会阻止通过。</p></div></div>'
            + '<div class="issues-grid">'
            + renderIssueColumn('首轮校验', initialIssues, status)
            + renderIssueColumn('最终校验', finalIssues, status)
            + '</div></section>';

        html += '<section class="panel section-panel">'
            + '<div class="section-head"><div><h2 class="section-title">修复审计</h2>'
            + '<p class="section-sub">每轮只重抽校验失败的目标字段，模型不会修改其他字段；修复前后值与问题变化逐轮留痕。</p></div></div>'
            + renderAudit(repairLog, status, finalBlocking)
            + '</section>';

        html += '<details class="panel raw-panel"><summary><span>文档原文</span>'
            + '<span class="summary-hint">' + escapeHtml(formatCount(String(detail.content || '').length)) + ' 字符</span></summary>'
            + '<pre class="doc-source">' + escapeHtml(detail.content || '（原文为空或未保存）') + '</pre></details>';

        var rawJson;
        try {
            rawJson = JSON.stringify(detail, null, 2);
        } catch (e) {
            rawJson = '无法序列化运行记录';
        }
        html += '<details class="panel raw-panel"><summary><span>原始运行记录 JSON</span>'
            + '<span class="summary-hint">outcome · report · repairLog · usage</span></summary>'
            + '<pre>' + escapeHtml(rawJson) + '</pre></details>';

        var content = $('#detail-content');
        content.innerHTML = html;
        content.hidden = false;
        document.title = filename + ' · field-loop';
    }

    function showDetailError(message) {
        $('#detail-loading').hidden = true;
        $('#detail-content').hidden = true;
        $('#detail-error-text').textContent = message;
        $('#detail-error').hidden = false;
    }

    async function loadDetail(id) {
        var seq = ++state.detailSeq;
        state.detailId = id;
        var loading = $('#detail-loading');
        var errorEl = $('#detail-error');
        var content = $('#detail-content');
        errorEl.hidden = true;
        content.hidden = true;
        content.innerHTML = '';
        loading.hidden = false;
        try {
            var detail = await requestJson('/api/extractions/' + encodeURIComponent(id));
            if (seq !== state.detailSeq || state.currentView !== 'detail' || state.detailId !== id) {
                return;
            }
            loading.hidden = true;
            renderDetail(detail);
        } catch (err) {
            if (seq !== state.detailSeq || state.currentView !== 'detail') {
                return;
            }
            var message = err.status === 404
                ? '未找到这条抽取记录，可能已被清理。'
                : (err.message || '记录加载失败，请稍后重试。');
            showDetailError(message);
        }
    }

    /* ============================ 路由与事件 ============================ */

    function parseRoute() {
        var raw = String(window.location.hash || '').replace(/^#\/?/, '');
        if (!raw || raw === 'workbench') {
            return { view: 'workbench' };
        }
        if (raw === 'history') {
            return { view: 'history' };
        }
        if (raw.indexOf('runs/') === 0) {
            var encodedId = raw.slice('runs/'.length);
            if (encodedId) {
                try {
                    var id = decodeURIComponent(encodedId);
                    if (id) {
                        return { view: 'detail', id: id };
                    }
                } catch (e) {
                    return null;
                }
            }
        }
        return null;
    }

    function showView(view, id) {
        state.currentView = view;
        $('#view-workbench').hidden = view !== 'workbench';
        $('#view-history').hidden = view !== 'history';
        $('#view-detail').hidden = view !== 'detail';
        $$('.nav-link').forEach(function (link) {
            var activeKey = view === 'workbench' ? 'workbench' : 'history';
            var active = link.dataset.nav === activeKey;
            link.classList.toggle('is-active', active);
            if (active) {
                link.setAttribute('aria-current', 'page');
            } else {
                link.removeAttribute('aria-current');
            }
        });
        window.scrollTo({ top: 0, left: 0, behavior: 'auto' });
        if (view === 'workbench') {
            document.title = 'field-loop · 银行对账单结构化抽取';
            ensureSamples();
        } else if (view === 'history') {
            document.title = '历史记录 · field-loop';
            loadHistory(state.page);
        } else {
            document.title = '抽取详情 · field-loop';
            loadDetail(id);
        }
    }

    function route() {
        var parsed = parseRoute();
        if (!parsed) {
            window.history.replaceState(null, '', '#/workbench');
            parsed = { view: 'workbench' };
        }
        showView(parsed.view, parsed.id);
    }

    function bindRovingGroup(container, itemSelector, onActivate) {
        container.addEventListener('click', function (event) {
            var btn = event.target.closest(itemSelector);
            if (btn) {
                onActivate(btn);
            }
        });
        container.addEventListener('keydown', function (event) {
            var keys = ['ArrowLeft', 'ArrowRight', 'ArrowUp', 'ArrowDown', 'Home', 'End'];
            if (keys.indexOf(event.key) < 0) {
                return;
            }
            var items = $$(itemSelector, container);
            var current = items.indexOf(document.activeElement);
            if (current < 0) {
                return;
            }
            event.preventDefault();
            var next;
            if (event.key === 'Home') {
                next = 0;
            } else if (event.key === 'End') {
                next = items.length - 1;
            } else {
                var dir = (event.key === 'ArrowRight' || event.key === 'ArrowDown') ? 1 : -1;
                next = (current + dir + items.length) % items.length;
            }
            items[next].focus();
            onActivate(items[next]);
        });
    }

    function bindEvents() {
        var form = $('#extract-form');
        var textarea = $('#doc-text');
        var fileInput = $('#file-input');
        var dropzone = $('#dropzone');

        bindRovingGroup($('.segmented'), '.seg-btn', function (btn) {
            setMode(btn.dataset.mode);
        });
        bindRovingGroup($('.tabs'), '.tab', function (btn) {
            setInputTab(btn.dataset.tab);
        });

        textarea.addEventListener('input', function () {
            updateCharCount();
            hideError($('#form-error'));
        });
        $('#clear-text').addEventListener('click', function () {
            textarea.value = '';
            updateCharCount();
            hideError($('#form-error'));
            textarea.focus();
        });

        fileInput.addEventListener('change', function () {
            var file = fileInput.files && fileInput.files[0];
            acceptFile(file);
            fileInput.value = '';
        });
        $('#remove-file').addEventListener('click', function () {
            clearSelectedFile();
            hideError($('#form-error'));
        });
        dropzone.addEventListener('click', function () {
            fileInput.click();
        });
        dropzone.addEventListener('keydown', function (event) {
            if (event.key === 'Enter' || event.key === ' ') {
                event.preventDefault();
                fileInput.click();
            }
        });
        ['dragenter', 'dragover', 'dragleave', 'drop'].forEach(function (name) {
            dropzone.addEventListener(name, function (event) {
                event.preventDefault();
                event.stopPropagation();
            });
        });
        dropzone.addEventListener('dragenter', function () {
            dragDepth++;
            dropzone.classList.add('is-dragging');
        });
        dropzone.addEventListener('dragover', function (event) {
            if (event.dataTransfer) {
                event.dataTransfer.dropEffect = 'copy';
            }
        });
        dropzone.addEventListener('dragleave', function () {
            dragDepth = Math.max(0, dragDepth - 1);
            if (dragDepth === 0) {
                dropzone.classList.remove('is-dragging');
            }
        });
        dropzone.addEventListener('drop', function (event) {
            dragDepth = 0;
            dropzone.classList.remove('is-dragging');
            var files = event.dataTransfer && event.dataTransfer.files;
            if (files && files.length) {
                acceptFile(files[0]);
            }
        });

        $('#load-sample').addEventListener('click', function () {
            var index = Number($('#sample-select').value);
            var sample = state.samples[index];
            if (!sample) {
                return;
            }
            clearSelectedFile();
            setMode('replay');
            setInputTab('paste');
            textarea.value = typeof sample.text === 'string' ? sample.text : '';
            updateCharCount();
            hideError($('#form-error'));
            textarea.setSelectionRange(0, 0);
            textarea.scrollTop = 0;
            textarea.focus();
        });

        form.addEventListener('submit', handleSubmit);

        $('.skip-link').addEventListener('click', function (event) {
            event.preventDefault();
            var main = $('#main');
            if (main) {
                main.focus();
                main.scrollIntoView();
            }
        });

        $('#history-refresh').addEventListener('click', function () {
            loadHistory(state.page);
        });
        $('#history-prev').addEventListener('click', function () {
            if (state.page > 1) {
                loadHistory(state.page - 1);
            }
        });
        $('#history-next').addEventListener('click', function () {
            var totalPages = Math.max(1, Math.ceil(state.total / PAGE_SIZE));
            if (state.page < totalPages) {
                loadHistory(state.page + 1);
            }
        });

        $('#detail-retry').addEventListener('click', function () {
            if (state.detailId) {
                loadDetail(state.detailId);
            }
        });

        window.addEventListener('hashchange', route);
    }

    function init() {
        bindEvents();
        setMode('replay');
        setInputTab('paste');
        updateCharCount();
        route();
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', init);
    } else {
        init();
    }
})();

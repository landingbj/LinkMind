let filterConfigData = [];
let filteredConfigData = [];
let filterCurrentPage = 1;
const FILTER_PAGE_SIZE = 10;
const tTextFilter = window.tText || ((s) => s);
const tHtmlFilter = window.tHtml || ((s) => s);

const FILTER_TYPE_META = {
    sensitive_input: {
        label: '输入敏感词',
        summary: '拦截或处理用户问题，命中 block 时会直接阻止请求。',
        ruleHint: '在分组里配置规则和级别：1=拦截请求，2=掩码后继续调用模型，3=删除后继续调用模型。多条规则支持英文逗号、中文逗号、顿号、分号或换行分隔。'
    },
    sensitive: {
        label: '输出敏感词',
        summary: '过滤模型回复内容，支持 block、mask、erase。',
        ruleHint: '在分组里配置规则和级别：1=隐藏命中后的输出内容，2=掩码，3=删除。多条规则支持英文逗号、中文逗号、顿号、分号或换行分隔。'
    },
    priority: {
        label: '优先词',
        summary: '影响候选答案或检索结果排序，不会拦截请求。',
        ruleHint: '在规则中填写优先匹配词，支持英文逗号、中文逗号、顿号、分号或换行分隔。'
    },
    stopping: {
        label: '停止词',
        summary: '用于判断新话题和会话边界，命中后不再强行续接上一轮上下文，不会拦截请求。',
        ruleHint: '在规则中填写表示话题结束或新话题开始的词，支持英文逗号、中文逗号、顿号、分号或换行分隔。'
    },
    continue: {
        label: '继续词',
        summary: '用于判断用户想继续上一轮话题，会影响上下文拼接和检索。',
        ruleHint: '在规则中填写继续追问类词，支持英文逗号、中文逗号、顿号、分号或换行分隔。'
    }
};

function getFilterTypeMeta(name) {
    return FILTER_TYPE_META[name] || {
        label: name || '',
        summary: '',
        ruleHint: ''
    };
}

function escapeHtmlFilter(value) {
    return String(value == null ? '' : value)
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#39;');
}

function escapeJsStringFilter(value) {
    return String(value == null ? '' : value)
        .replace(/\\/g, '\\\\')
        .replace(/'/g, "\\'")
        .replace(/\r/g, '\\r')
        .replace(/\n/g, '\\n');
}

function getFilterConfigErrorMessage(response, fallback) {
    if (!response) {
        return fallback || tTextFilter('未知错误');
    }
    return response.errorMsg || response.msg || (response.message && response.message !== 'failed' ? response.message : null) || fallback || tTextFilter('未知错误');
}

function getFilterSourceMeta(filter) {
    const source = filter && filter.source ? filter.source : 'database';
    if (source === 'database') {
        return {label: '数据库', listLabel: '数据库', color: '#0f766e', background: '#ccfbf1', readOnly: false};
    }
    if (source === 'lagi.yml') {
        return {label: 'lagi.yml 配置', listLabel: '配置', color: '#1d4ed8', background: '#dbeafe', readOnly: true};
    }
    return {label: source + ' 内置配置', listLabel: '配置', color: '#7c3aed', background: '#ede9fe', readOnly: true};
}

function loadFilterConfigPage() {
    $('#queryBox').hide();
    $('#footer-info').hide();
    $('#introduces').hide();
    $('#topTitle').hide();
    $('#item-content').show();
    $('#item-content').css({height: 'calc(100vh - 60px)', overflowX: 'hidden', overflowY: 'auto'});
    hideBallDiv();
    const html = `
        <style>
            #filter-config-container { box-sizing: border-box; min-height: 100%; padding: 24px; background: #f7f8fb; color: #182230; }
            .filter-config-header, .filter-config-toolbar, .filter-config-table-card { width: 100%; max-width: none; margin: 0; }
            .filter-config-header { display: flex; align-items: flex-start; justify-content: space-between; gap: 16px; margin-bottom: 16px; }
            .filter-config-title { margin: 0; font-size: 24px; font-weight: 650; line-height: 1.3; }
            .filter-config-description { margin: 7px 0 0; color: #667085; font-size: 13px; line-height: 1.6; }
            .filter-config-primary { height: 36px; padding: 0 14px; border: 1px solid #175cd3; border-radius: 6px; background: #175cd3; color: #fff; font-size: 13px; cursor: pointer; white-space: nowrap; }
            .filter-config-primary:hover { background: #1849a9; }
            .filter-config-toolbar, .filter-config-table-card { border: 1px solid #e4e7ec; border-radius: 7px; background: #fff; box-shadow: 0 1px 2px rgba(16,24,40,.04); }
            .filter-config-toolbar { display: flex; align-items: flex-end; gap: 12px; margin-bottom: 12px; padding: 14px 16px; box-sizing: border-box; }
            .filter-config-field { display: flex; flex-direction: column; gap: 6px; min-width: 190px; color: #475467; font-size: 12px; font-weight: 600; }
            .filter-config-field-search { min-width: 280px; flex: 1; }
            .filter-config-input { box-sizing: border-box; height: 34px; padding: 0 10px; border: 1px solid #d0d5dd; border-radius: 5px; background: #fff; color: #182230; font-size: 13px; }
            .filter-config-input:focus { outline: 2px solid rgba(46,144,250,.18); border-color: #2e90fa; }
            .filter-config-clear, .filter-config-page-button, .filter-config-action { height: 32px; border-radius: 5px; font-size: 12px; font-weight: 600; cursor: pointer; }
            .filter-config-clear, .filter-config-page-button { padding: 0 11px; border: 1px solid #d0d5dd; background: #fff; color: #344054; }
            .filter-config-clear:hover, .filter-config-page-button:hover:not(:disabled) { background: #f9fafb; }
            .filter-config-page-button:disabled { cursor: not-allowed; background: #f9fafb; color: #98a2b3; }
            .filter-config-table-card { overflow: hidden; }
            .filter-config-table { width: 100%; border-collapse: collapse; table-layout: fixed; font-size: 13px; }
            .filter-config-table th { padding: 11px 10px; border-bottom: 1px solid #e4e7ec; background: #f9fafb; color: #344054; text-align: left; font-weight: 600; white-space: nowrap; }
            .filter-config-table td { padding: 10px; border-bottom: 1px solid #eaecf0; color: #344054; vertical-align: middle; }
            .filter-config-table tbody tr:hover { background: #fcfcfd; }
            .filter-config-table tbody tr:last-child td { border-bottom: 0; }
            .filter-config-table th:nth-child(1) { width: 20%; } .filter-config-table th:nth-child(2) { width: 18%; } .filter-config-table th:nth-child(3) { width: 15%; } .filter-config-table th:nth-child(4) { width: 32%; } .filter-config-table th:nth-child(5) { width: 15%; text-align: right; white-space: nowrap; }
            .filter-config-type { display: block; color: #101828; font-weight: 600; } .filter-config-code { display: block; margin-top: 3px; color: #667085; font-family: Consolas, monospace; font-size: 11px; }
            .filter-config-badge { display: inline-flex; align-items: center; min-height: 23px; padding: 0 7px; border-radius: 4px; background: #eff8ff; color: #175cd3; font-size: 12px; font-weight: 600; white-space: nowrap; }
            .filter-config-badge.readonly { background: #f4f3ff; color: #5925dc; } .filter-config-badge.database { background: #ecfdf3; color: #027a48; }
            .filter-config-preview { max-width: 72ch; overflow: hidden; color: #475467; line-height: 1.45; text-overflow: ellipsis; white-space: nowrap; }
            .filter-config-count { color: #475467; font-variant-numeric: tabular-nums; white-space: nowrap; }
            .filter-config-status { color: #667085; font-size: 12px; line-height: 1.45; } .filter-config-status.warning { color: #b54708; }
            .filter-config-actions { display: flex; align-items: center; justify-content: flex-end; gap: 7px; white-space: nowrap; }
            .filter-config-action { padding: 0 10px; border: 1px solid #d0d5dd; background: #fff; color: #344054; } .filter-config-action:hover { background: #f9fafb; }
            .filter-config-action.edit { border-color: #b2ddff; background: #eff8ff; color: #175cd3; } .filter-config-action.edit:hover { background: #d1e9ff; }
            .filter-config-action.delete { border-color: #fecdca; background: #fef3f2; color: #b42318; } .filter-config-action.delete:hover { background: #fee4e2; }
            .filter-config-empty { padding: 42px !important; color: #667085 !important; text-align: center; }
            .filter-config-pagination { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 12px 16px; border-top: 1px solid #eaecf0; color: #667085; font-size: 13px; }
            .filter-config-page-actions { display: flex; align-items: center; gap: 8px; } .filter-config-page-number { min-width: 80px; text-align: center; color: #475467; font-size: 12px; }
            .filter-config-modal { display: none; position: fixed; inset: 0; z-index: 1200; align-items: center; justify-content: center; background: rgba(16,24,40,.44); }
            .filter-config-dialog { box-sizing: border-box; width: min(780px,94vw); max-height: 86vh; padding: 20px; overflow: auto; border-radius: 8px; background: #fff; box-shadow: 0 20px 44px rgba(16,24,40,.22); }
            .filter-config-dialog-header { display: flex; align-items: flex-start; justify-content: space-between; gap: 12px; padding-bottom: 14px; border-bottom: 1px solid #eaecf0; }
            .filter-config-dialog-title { margin: 0; color: #101828; font-size: 18px; } .filter-config-close { padding: 0; border: 0; background: transparent; color: #667085; font-size: 22px; line-height: 1; cursor: pointer; }
            .filter-config-detail-meta { display: grid; grid-template-columns: repeat(2,minmax(0,1fr)); gap: 12px; margin: 16px 0; } .filter-config-detail-item { color: #667085; font-size: 12px; } .filter-config-detail-item strong { display: block; margin-bottom: 4px; color: #344054; font-size: 13px; }
            .filter-config-detail-rules { margin-top: 12px; padding: 12px; overflow-wrap: anywhere; border: 1px solid #e4e7ec; border-radius: 5px; background: #f9fafb; color: #344054; font-family: Consolas, monospace; font-size: 12px; line-height: 1.55; white-space: pre-wrap; }
            @media (max-width: 920px) { #filter-config-container { padding: 16px; } .filter-config-header { flex-direction: column; } .filter-config-primary { width: 100%; } .filter-config-toolbar { align-items: stretch; flex-wrap: wrap; } .filter-config-field, .filter-config-field-search { min-width: 0; width: 100%; } }
        </style>
        <div id="filter-config-container">
            <div class="filter-config-header">
                <div><h2 class="filter-config-title">安全配置管理</h2><p class="filter-config-description">集中查看所有实际生效的规则来源。配置文件规则只读，数据库规则可在此维护。</p></div>
                <button class="filter-config-primary" onclick="showAddFilterDialog()">新增规则</button>
            </div>
            <div class="filter-config-toolbar">
                <label class="filter-config-field filter-config-field-search">搜索<input type="search" id="searchInput" class="filter-config-input" placeholder="按类型或规则内容搜索" oninput="filterConfigList()" /></label>
                <label class="filter-config-field">规则类型<select id="filterType" class="filter-config-input" onchange="filterConfigList()">
                        <option value="">全部类型</option>
                        <option value="sensitive_input">输入敏感词</option>
                        <option value="sensitive">输出敏感词</option>
                        <option value="priority">优先级</option>
                        <option value="stopping">停止词</option>
                        <option value="continue">继续词</option>
                    </select></label>
                <button class="filter-config-clear" onclick="clearFilterConfigFilters()">清除筛选</button>
            </div>
            <div class="filter-config-table-card"><table class="filter-config-table"><thead><tr><th>规则类型</th><th>来源</th><th>规则数</th><th>规则摘要</th><th>操作</th></tr></thead><tbody id="filterConfigList"></tbody></table><div id="filterConfigPagination"></div></div>
        </div>
        <div id="filterViewModal" class="filter-config-modal" onclick="if(event.target === this) { hideFilterDetails(); }"><div class="filter-config-dialog" onclick="event.stopPropagation();"><div class="filter-config-dialog-header"><h3 id="filterViewTitle" class="filter-config-dialog-title">规则详情</h3><button class="filter-config-close" title="关闭" onclick="hideFilterDetails()">x</button></div><div id="filterViewBody"></div></div></div>
        <div id="filterModal" style="display: none; position: fixed; top: 0; left: 0; right: 0; bottom: 0; background: rgba(0,0,0,0.5); z-index: 1000; align-items: center; justify-content: center;">
            <div style="background: white; border-radius: 8px; padding: 24px; max-width: 600px; width: 90%; max-height: 80vh; overflow-y: auto;">
                <h3 id="modalTitle" style="margin-bottom: 20px;">新增过滤器</h3>
                <div style="margin-bottom: 16px;">
                    <label style="display: block; margin-bottom: 8px;">过滤器类型: <span style="color: red;">*</span></label>
                    <select id="filterName" style="width: 100%; padding: 8px; border: 1px solid #ddd; border-radius: 4px;" onchange="onFilterTypeChange()">
                        <option value="">请选择过滤器类型</option>
                        <option value="sensitive_input">输入敏感词 (sensitive_input)</option>
                        <option value="sensitive">输出敏感词 (sensitive)</option>
                        <option value="priority">优先级 (priority)</option>
                        <option value="stopping">停止词 (stopping)</option>
                        <option value="continue">继续词 (continue)</option>
                    </select>
                    <div id="filterTypeSummary" style="font-size: 12px; color: #666; margin-top: 6px;">注意：只能选择以上系统支持的过滤器类型，自定义名称不会生效</div>
                </div>
                <div id="groupsContainer" style="margin-bottom: 16px;">
                </div>
                <div id="rulesContainer" style="margin-bottom: 16px;">
                    <label style="display: block; margin-bottom: 8px;">规则 (支持逗号、顿号、分号或换行分隔):</label>
                    <textarea id="filterRules" placeholder="例如: car,weather,社*保&#10;支持英文逗号、中文逗号、顿号、分号或换行分隔，支持正则表达式" style="width: 100%; padding: 8px; border: 1px solid #ddd; border-radius: 4px; min-height: 100px;"></textarea>
                    <div id="filterRuleHint" style="font-size: 12px; color: #666; margin-top: 4px;">提示：支持英文逗号、中文逗号、顿号、分号或换行分隔，支持正则表达式。如果是敏感词过滤器，请在“分组”中配置级别和规则。</div>
                </div>
                <div style="display: flex; gap: 10px; justify-content: flex-end;">
                    <button onclick="hideFilterModal()" style="padding: 8px 16px; background: #ccc; color: white; border: none; border-radius: 4px; cursor: pointer;">取消</button>
                    <button onclick="saveFilterConfig()" style="padding: 8px 16px; background: #1296db; color: white; border: none; border-radius: 4px; cursor: pointer;">保存</button>
                </div>
            </div>
        </div>
        <div id="deleteConfirmModal" style="display: none; position: fixed; top: 0; left: 0; right: 0; bottom: 0; background: rgba(0,0,0,0.5); z-index: 1001; align-items: center; justify-content: center;" onclick="if(event.target === this) { $('#deleteConfirmModal').css('display', 'none'); deleteConfirmId = null; deleteConfirmName = null; }">
            <div style="background: white; border-radius: 8px; padding: 24px; max-width: 400px; width: 90%;" onclick="event.stopPropagation();">
                <h3 style="margin-bottom: 16px; color: black;">确认删除</h3>
                <p id="deleteConfirmMessage" style="margin-bottom: 24px; color: #666;">确定要删除这个过滤器吗？此操作不可恢复。</p>
                <div style="display: flex; gap: 10px; justify-content: flex-end;">
                    <button id="deleteConfirmCancel" style="padding: 8px 16px; background: #ccc; color: white; border: none; border-radius: 4px; cursor: pointer;">取消</button>
                    <button id="deleteConfirmOk" style="padding: 8px 16px; background: #dc3545; color: white; border: none; border-radius: 4px; cursor: pointer;">确认删除</button>
                </div>
            </div>
        </div>
    `;
    $('#item-content').html(tHtmlFilter(html));
    loadFilterConfigs();
}

function loadFilterConfigs() {
    $.ajax({
        type: "GET",
        contentType: "application/json;charset=utf-8",
        url: "filterConfig/list",
        success: function(response) {
            if (response.code === 0) {
                filterConfigData = response.data || [];
                filterCurrentPage = 1;
                filteredConfigData = filterConfigData;
                renderFilterConfigList();
            }
        },
        error: function() {
            console.error("获取配置失败");
        }
    });
}

function filterConfigList() {
    const searchText = ($('#searchInput').val() || '').toLowerCase();
    const filterType = $('#filterType').val();

    filteredConfigData = filterConfigData.filter(filter => {
        const searchTarget = [filter.name, filter.rules, ...(filter.groups || []).map(group => group.rules || '')].join(' ').toLowerCase();
        const matchSearch = !searchText || searchTarget.includes(searchText);
        const matchType = !filterType || filter.name === filterType;
        return matchSearch && matchType;
    });

    filterCurrentPage = 1;
    renderFilterConfigList();
}

function renderFilterConfigList() {
    const container = $('#filterConfigList');
    container.empty();

    const totalRows = filteredConfigData.length;
    const pageCount = Math.max(1, Math.ceil(totalRows / FILTER_PAGE_SIZE));
    if (filterCurrentPage > pageCount) filterCurrentPage = pageCount;
    const begin = totalRows ? (filterCurrentPage - 1) * FILTER_PAGE_SIZE : 0;
    const end = Math.min(begin + FILTER_PAGE_SIZE, totalRows);
    const dataToRender = filteredConfigData.slice(begin, end);

    if (!totalRows) {
        const emptyText = filterConfigData.length ? '未找到匹配的规则' : '暂无规则配置';
        container.html(`<tr><td colspan="5" class="filter-config-empty">${escapeHtmlFilter(tTextFilter(emptyText))}</td></tr>`);
    }

    dataToRender.forEach((filter) => {
        const actualIndex = filterConfigData.indexOf(filter);
        const filterName = filter.name || '';
        const typeMeta = getFilterTypeMeta(filterName);
        const typeLabel = typeMeta.label || filterName;
        const sourceMeta = getFilterSourceMeta(filter);
        const readOnly = filter.readOnly === true || sourceMeta.readOnly;
        const sourceBadge = `<span class="filter-config-badge ${readOnly ? 'readonly' : 'database'}">${escapeHtmlFilter(tTextFilter(sourceMeta.listLabel))}</span>`;
        const overriddenCount = Number(filter.overriddenRuleCount || 0);
        const ruleCount = Number(filter.ruleCount || 0);
        const actionHint = overriddenCount > 0
            ? `（${escapeHtmlFilter(tTextFilter(overriddenCount === ruleCount ? '已覆盖' : `覆盖 ${overriddenCount} 条`))}）`
            : '';
        const preview = getFilterRulePreview(filter);
        const safeFilterId = escapeJsStringFilter(filter.id || '');
        const safeDeleteName = escapeJsStringFilter(filterName);
        const actions = readOnly
            ? `<button class="filter-config-action" onclick="showFilterDetails(${actualIndex})">查看${actionHint}</button>`
            : `<button class="filter-config-action" onclick="showFilterDetails(${actualIndex})">查看${actionHint}</button><button class="filter-config-action edit" onclick="editFilterConfig(${actualIndex})">编辑</button><button class="filter-config-action delete" onclick="deleteFilterConfig('${safeFilterId}', '${safeDeleteName}')">删除</button>`;
        container.append(tHtmlFilter(`<tr><td><span class="filter-config-type">${escapeHtmlFilter(tTextFilter(typeLabel))}</span><span class="filter-config-code">${escapeHtmlFilter(filterName)}${filter.id ? ` #${escapeHtmlFilter(filter.id)}` : ''}</span></td><td>${sourceBadge}</td><td class="filter-config-count">${ruleCount} 条</td><td><div class="filter-config-preview" title="${escapeHtmlFilter(preview)}">${escapeHtmlFilter(preview || '-')}</div></td><td><div class="filter-config-actions">${actions}</div></td></tr>`));
    });

    $('#filterConfigPagination').html(renderFilterConfigPagination(totalRows, pageCount, begin, end));
}

function getFilterRulePreview(filter) {
    const entries = [];
    if (filter.rules) entries.push(filter.rules);
    (filter.groups || []).forEach(group => entries.push(group.rules || ''));
    const rules = entries.join('；').replace(/\s+/g, ' ').trim();
    return rules.length > 72 ? rules.slice(0, 72) + '...' : rules;
}

function renderFilterConfigPagination(totalRows, pageCount, begin, end) {
    return `<div class="filter-config-pagination"><span>${totalRows ? `显示 ${begin + 1}-${end}，共 ${totalRows} 条` : '共 0 条'}</span><div class="filter-config-page-actions"><button class="filter-config-page-button" onclick="changeFilterConfigPage(-1)" ${filterCurrentPage <= 1 ? 'disabled' : ''}>上一页</button><span class="filter-config-page-number">第 ${filterCurrentPage} / ${pageCount} 页</span><button class="filter-config-page-button" onclick="changeFilterConfigPage(1)" ${filterCurrentPage >= pageCount ? 'disabled' : ''}>下一页</button></div></div>`;
}

function changeFilterConfigPage(delta) {
    const pageCount = Math.max(1, Math.ceil(filteredConfigData.length / FILTER_PAGE_SIZE));
    const nextPage = filterCurrentPage + delta;
    if (nextPage >= 1 && nextPage <= pageCount) {
        filterCurrentPage = nextPage;
        renderFilterConfigList();
    }
}

function clearFilterConfigFilters() {
    $('#searchInput').val('');
    $('#filterType').val('');
    filterConfigList();
}

function showFilterDetails(index) {
    const filter = filterConfigData[index];
    if (!filter) return;
    const typeMeta = getFilterTypeMeta(filter.name || '');
    const sourceMeta = getFilterSourceMeta(filter);
    const readOnly = filter.readOnly === true || sourceMeta.readOnly;
    const groups = filter.groups || [];
    const body = [
        `<div class="filter-config-detail-meta"><div class="filter-config-detail-item"><strong>规则类型</strong>${escapeHtmlFilter(tTextFilter(typeMeta.label || filter.name || '-'))} (${escapeHtmlFilter(filter.name || '-')})</div><div class="filter-config-detail-item"><strong>来源</strong>${escapeHtmlFilter(tTextFilter(sourceMeta.label))}${readOnly ? ' · 只读' : ' · 可编辑'}</div><div class="filter-config-detail-item"><strong>规则数量</strong>${Number(filter.ruleCount || 0)} 条</div><div class="filter-config-detail-item"><strong>运行状态</strong>${Number(filter.overriddenRuleCount || 0) ? '部分或全部被配置文件覆盖' : '正常生效'}</div></div>`
    ];
    if (filter.rules) body.push(`<div class="filter-config-detail-item"><strong>规则</strong><div class="filter-config-detail-rules">${escapeHtmlFilter(filter.rules)}</div></div>`);
    groups.forEach((group, groupIndex) => body.push(`<div class="filter-config-detail-item" style="margin-top:16px;"><strong>分组 ${groupIndex + 1}${group.type ? ` · ${escapeHtmlFilter(group.type)}` : ''}${group.level ? ` · 级别 ${escapeHtmlFilter(group.level)}` : ''}</strong><div class="filter-config-detail-rules">${escapeHtmlFilter(group.rules || '')}</div></div>`));
    $('#filterViewTitle').text(tTextFilter(typeMeta.label || filter.name || '规则详情'));
    $('#filterViewBody').html(tHtmlFilter(body.join('')));
    $('#filterViewModal').css('display', 'flex');
}

function hideFilterDetails() {
    $('#filterViewModal').hide();
}

let currentEditIndex = -1;
let currentEditId = null;

function showAddFilterDialog() {
    currentEditIndex = -1;
    currentEditId = null;
    $('#modalTitle').text(tTextFilter('新增过滤器'));
    $('#filterName').val('');
    $('#filterName').prop('disabled', false);
    $('#filterRules').val('');
    $('#groupsContainer').empty();
    onFilterTypeChange();
    $('#filterModal').css('display', 'flex');
}

function onFilterTypeChange() {
    const filterType = $('#filterName').val();
    const groupsContainer = $('#groupsContainer');
    const rulesContainer = $('#rulesContainer');
    const typeMeta = getFilterTypeMeta(filterType);

    $('#filterTypeSummary').text(typeMeta.summary ? tTextFilter(typeMeta.summary) : tTextFilter('注意：只能选择以上系统支持的过滤器类型，自定义名称不会生效'));
    $('#filterRuleHint').text(typeMeta.ruleHint ? tTextFilter(typeMeta.ruleHint) : tTextFilter('提示：支持英文逗号、中文逗号、顿号、分号或换行分隔，支持正则表达式。如果是敏感词过滤器，请在“分组”中配置级别和规则。'));

    if (currentEditIndex < 0 && isSensitiveFilter(filterType)) {
        if (groupsContainer.find('.group-container').length === 0) {
            groupsContainer.html(tHtmlFilter(`
                <label style="display: block; margin-bottom: 8px;">分组配置 (敏感词需要配置级别和规则):</label>
                <div class="group-container" style="border: 1px solid #ddd; border-radius: 4px; padding: 12px; margin-bottom: 12px;">
                    <div style="margin-bottom: 8px;">
                        <label style="display: block; margin-bottom: 4px;">处理级别 (1=block, 2=mask, 3=erase):</label>
                        <input type="number" class="group-level" min="1" max="3" value="2" style="width: 100%; padding: 6px; border: 1px solid #ddd; border-radius: 4px;" placeholder="1, 2, 或 3" />
                    </div>
                    <div>
                        <label style="display: block; margin-bottom: 4px;">规则 (支持逗号、顿号、分号或换行分隔):</label>
                        <textarea class="group-rules" style="width: 100%; padding: 6px; border: 1px solid #ddd; border-radius: 4px; min-height: 60px;" placeholder="例如: 维尼熊,敏感词,规则*"></textarea>
                    </div>
                </div>
                <button type="button" onclick="addGroup()" style="padding: 6px 12px; background: #28a745; color: white; border: none; border-radius: 4px; cursor: pointer; margin-bottom: 8px;">添加分组</button>
            `));
        }
        rulesContainer.hide();
    } else if (isSensitiveFilter(filterType)) {
        rulesContainer.hide();
    } else {
        groupsContainer.empty();
        rulesContainer.show();
    }
}

function addGroup() {
    const groupsContainer = $('#groupsContainer');
    const newGroup = $(tHtmlFilter(`
        <div class="group-container" style="border: 1px solid #ddd; border-radius: 4px; padding: 12px; margin-bottom: 12px;">
            <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px;">
                <label style="display: block; margin-bottom: 4px;">处理级别 (1=block, 2=mask, 3=erase):</label>
                <button type="button" onclick="$(this).closest('.group-container').remove()" style="padding: 4px 8px; background: #dc3545; color: white; border: none; border-radius: 4px; cursor: pointer; font-size: 12px;">删除</button>
            </div>
            <div style="margin-bottom: 8px;">
                <input type="number" class="group-level" min="1" max="3" value="2" style="width: 100%; padding: 6px; border: 1px solid #ddd; border-radius: 4px;" placeholder="1, 2, 或 3" />
            </div>
            <div>
                <label style="display: block; margin-bottom: 4px;">规则 (支持逗号、顿号、分号或换行分隔):</label>
                <textarea class="group-rules" style="width: 100%; padding: 6px; border: 1px solid #ddd; border-radius: 4px; min-height: 60px;" placeholder="例如: 维尼熊,敏感词,规则*"></textarea>
            </div>
        </div>
    `));
    groupsContainer.find('button[onclick="addGroup()"]').before(newGroup);
}

function editFilterConfig(index) {
    if (index < 0 || index >= filterConfigData.length) {
        alert(tTextFilter('过滤器不存在'));
        return;
    }
    currentEditIndex = index;
    const filter = filterConfigData[index];
    if (filter.readOnly === true) {
        alert(tTextFilter('配置文件来源的规则不可在页面修改'));
        return;
    }
    currentEditId = filter.id || null;
    $('#modalTitle').text(tTextFilter('编辑过滤器'));
    $('#filterName').val(filter.name || '');
    $('#filterName').prop('disabled', true);
    $('#filterRules').val(filter.rules || '');

    const groupsContainer = $('#groupsContainer');
    groupsContainer.empty();
    if (filter.groups && filter.groups.length > 0) {
        groupsContainer.append(tHtmlFilter('<label style="display: block; margin-bottom: 8px;">分组配置:</label>'));
        filter.groups.forEach(group => {
            const groupDiv = `
                <div class="group-container" style="border: 1px solid #ddd; border-radius: 4px; padding: 12px; margin-bottom: 12px;">
                    <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px;">
                        <label style="display: block; margin-bottom: 4px;">处理级别 (1=block, 2=mask, 3=erase):</label>
                        <button type="button" onclick="$(this).closest('.group-container').remove()" style="padding: 4px 8px; background: #dc3545; color: white; border: none; border-radius: 4px; cursor: pointer; font-size: 12px;">删除</button>
                    </div>
                    <div style="margin-bottom: 8px;">
                        <input type="number" class="group-level" min="1" max="3" value="${escapeHtmlFilter(group.level || '2')}" style="width: 100%; padding: 6px; border: 1px solid #ddd; border-radius: 4px;" />
                    </div>
                    <div>
                        <label style="display: block; margin-bottom: 4px;">规则 (支持逗号、顿号、分号或换行分隔):</label>
                        <textarea class="group-rules" style="width: 100%; padding: 6px; border: 1px solid #ddd; border-radius: 4px; min-height: 60px;">${escapeHtmlFilter(group.rules || '')}</textarea>
                    </div>
                </div>
            `;
            groupsContainer.append(tHtmlFilter(groupDiv));
        });
        if (isSensitiveFilter(filter.name)) {
            groupsContainer.append(tHtmlFilter('<button type="button" onclick="addGroup()" style="padding: 6px 12px; background: #28a745; color: white; border: none; border-radius: 4px; cursor: pointer; margin-bottom: 8px;">添加分组</button>'));
        }
    } else if (isSensitiveFilter(filter.name)) {
        groupsContainer.append(tHtmlFilter('<label style="display: block; margin-bottom: 8px;">分组配置:</label>'));
        const groupDiv = `
            <div class="group-container" style="border: 1px solid #ddd; border-radius: 4px; padding: 12px; margin-bottom: 12px;">
                <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px;">
                    <label style="display: block; margin-bottom: 4px;">处理级别 (1=block, 2=mask, 3=erase):</label>
                    <button type="button" onclick="$(this).closest('.group-container').remove()" style="padding: 4px 8px; background: #dc3545; color: white; border: none; border-radius: 4px; cursor: pointer; font-size: 12px;">删除</button>
                </div>
                <div style="margin-bottom: 8px;">
                    <input type="number" class="group-level" min="1" max="3" value="2" style="width: 100%; padding: 6px; border: 1px solid #ddd; border-radius: 4px;" />
                </div>
                <div>
                    <label style="display: block; margin-bottom: 4px;">规则 (支持逗号、顿号、分号或换行分隔):</label>
                    <textarea class="group-rules" style="width: 100%; padding: 6px; border: 1px solid #ddd; border-radius: 4px; min-height: 60px;" placeholder="例如: 维尼熊,敏感词,规则*"></textarea>
                </div>
            </div>
        `;
        groupsContainer.append(tHtmlFilter(groupDiv));
        groupsContainer.append(tHtmlFilter('<button type="button" onclick="addGroup()" style="padding: 6px 12px; background: #28a745; color: white; border: none; border-radius: 4px; cursor: pointer; margin-bottom: 8px;">添加分组</button>'));
    }

    if (isSensitiveFilter(filter.name)) {
        $('#rulesContainer').hide();
    } else {
        $('#rulesContainer').show();
    }

    onFilterTypeChange();
    $('#filterModal').css('display', 'flex');
}

function hideFilterModal() {
    $('#filterModal').css('display', 'none');
}

function isSensitiveFilter(name) {
    return name === 'sensitive' || name === 'sensitive_input';
}

function saveFilterConfig() {
    const name = $('#filterName').val().trim();
    const rules = $('#filterRules').val().trim();

    if (!name) {
        alert(tTextFilter('请选择过滤器类型'));
        return;
    }

    const validTypes = ['sensitive', 'sensitive_input', 'priority', 'stopping', 'continue'];
    if (!validTypes.includes(name)) {
        alert(tTextFilter('过滤器类型只能是: sensitive_input(输入敏感词)、sensitive(输出敏感词)、priority(优先级)、stopping(停止词)、continue(继续词)'));
        return;
    }

    const filter = {
        name: name,
        rules: rules || null
    };
    if (currentEditId) {
        filter.id = currentEditId;
    }

    const groups = [];
    let invalidGroupLevel = false;
    $('.group-level').each(function() {
        const level = $(this).val().trim();
        const rulesText = $(this).closest('.group-container').find('.group-rules').val().trim();
        if (level && rulesText) {
            if (!['1', '2', '3'].includes(level)) {
                invalidGroupLevel = true;
                return false;
            }
            groups.push({
                level: level,
                rules: rulesText
            });
        }
    });

    if (invalidGroupLevel) {
        alert(tTextFilter('敏感词分组级别只能是 1、2 或 3'));
        return;
    }

    if (groups.length > 0) {
        filter.groups = groups;
    }

    const url = currentEditIndex >= 0 ? 'filterConfig/update' : 'filterConfig/add';
    const method = 'POST';
    const isEdit = currentEditIndex >= 0;
    const effectSummary = getFilterEffectSummary(name, groups);

    $.ajax({
        type: method,
        contentType: "application/json;charset=utf-8",
        url: url,
        data: JSON.stringify(filter),
        success: function(response) {
            if (response && response.code === 0) {
                hideFilterModal();
                loadFilterConfigs();
                const prefix = isEdit ? tTextFilter('编辑成功') : tTextFilter('保存成功');
                alert(effectSummary ? `${prefix}。${effectSummary}` : prefix);
            } else {
                alert(tTextFilter('保存失败') + ': ' + getFilterConfigErrorMessage(response));
            }
        },
        error: function(xhr, status, error) {
            let errorMsg = tTextFilter('保存失败');
            if (xhr.responseJSON) {
                errorMsg += ': ' + getFilterConfigErrorMessage(xhr.responseJSON);
            } else if (xhr.responseText) {
                try {
                    const errorJson = JSON.parse(xhr.responseText);
                    errorMsg += ': ' + getFilterConfigErrorMessage(errorJson);
                } catch (e) {
                    errorMsg += ': ' + xhr.responseText.substring(0, 200);
                }
            }
            alert(errorMsg);
            console.error('保存过滤器配置失败:', xhr, status, error);
        }
    });
}

function getFilterEffectSummary(name, groups) {
    if (name !== 'sensitive_input' && name !== 'sensitive') {
        return '';
    }
    const counts = {block: 0, mask: 0, erase: 0};
    groups.forEach(group => {
        const ruleCount = (group.rules || '').split(/[，,、;；\n]+/).filter(Boolean).length;
        if (group.level === '1') counts.block += ruleCount;
        if (group.level === '2') counts.mask += ruleCount;
        if (group.level === '3') counts.erase += ruleCount;
    });
    const target = name === 'sensitive_input' ? '用户提问' : '模型回复';
    const parts = [];
    if (counts.block) parts.push(name === 'sensitive_input' ? `拦截 ${counts.block} 条` : `隐藏 ${counts.block} 条`);
    if (counts.mask) parts.push(`掩码 ${counts.mask} 条`);
    if (counts.erase) parts.push(`删除 ${counts.erase} 条`);
    return parts.length ? `${target}将即时生效：${parts.join('、')}。` : '';
}

let deleteConfirmId = null;
let deleteConfirmName = null;

function deleteFilterConfig(id, name) {
    if (!id) {
        alert(tTextFilter('过滤器不存在'));
        return;
    }
    deleteConfirmId = id;
    deleteConfirmName = name;
    $('#deleteConfirmMessage').text(tTextFilter('确定要删除过滤器 "') + name + tTextFilter('" 吗？此操作不可恢复。'));
    $('#deleteConfirmModal').css('display', 'flex');

    $('#deleteConfirmCancel').off('click');
    $('#deleteConfirmOk').off('click');

    $('#deleteConfirmCancel').on('click', function() {
        $('#deleteConfirmModal').css('display', 'none');
        deleteConfirmId = null;
        deleteConfirmName = null;
    });

    $('#deleteConfirmOk').on('click', function() {
        const idToDelete = deleteConfirmId;
        $('#deleteConfirmModal').css('display', 'none');
        deleteConfirmId = null;
        deleteConfirmName = null;

        if (idToDelete) {
            performDelete(idToDelete);
        }
    });
}

function performDelete(id) {
    $.ajax({
        type: "POST",
        contentType: "application/json;charset=utf-8",
        url: "filterConfig/delete",
        data: JSON.stringify({id: id}),
        success: function(response) {
            if (response.code === 0) {
                loadFilterConfigs();
                alert(tTextFilter('删除成功'));
            } else {
                alert(tTextFilter('删除失败') + ': ' + getFilterConfigErrorMessage(response));
            }
        },
        error: function(xhr, status, error) {
            let errorMsg = tTextFilter('删除失败');
            if (xhr.responseJSON) {
                errorMsg += ': ' + getFilterConfigErrorMessage(xhr.responseJSON);
            } else if (xhr.responseText) {
                try {
                    const errorJson = JSON.parse(xhr.responseText);
                    errorMsg += ': ' + getFilterConfigErrorMessage(errorJson);
                } catch (e) {
                    errorMsg += ': ' + xhr.responseText.substring(0, 200);
                }
            }
            alert(errorMsg);
            console.error('删除过滤器配置失败:', xhr, status, error);
        }
    });
}

(function() {
    var pricingRows = [];
    var availableModels = [];
    var currentPage = 1;
    var pageSize = 10;
    var totalRows = 0;
    var searchTimer = null;

    function escapeHtml(value) {
        return String(value == null ? '' : value).replace(/[&<>'"]/g, function(ch) {
            return {'&':'&amp;', '<':'&lt;', '>':'&gt;', "'":'&#39;', '"':'&quot;'}[ch];
        });
    }

    function money(value) {
        if (value == null || value === '') return '-';
        var number = Number(value);
        return isNaN(number) ? escapeHtml(value) : number.toFixed(6).replace(/\.?(0+)$/, '');
    }

    function tokenRange(min, max) {
        if (Number(min) <= -1 && Number(max) >= 2147483647) return '全部';
        return '(' + escapeHtml(min) + ', ' + escapeHtml(max) + ']';
    }

    function hideChatParts() {
        $('#queryBox,#footer-info,#introduces,#topTitle').hide();
        $('#item-content').show().css({height: 'auto', overflow: 'visible'});
        if (typeof hideBallDiv === 'function') hideBallDiv();
    }

    function errorMessage(xhr, fallback) {
        if (xhr && xhr.responseJSON && xhr.responseJSON.error) return xhr.responseJSON.error;
        if (xhr && xhr.responseText) {
            try {
                var data = JSON.parse(xhr.responseText);
                if (data && data.error) return data.error;
            } catch (ignore) {
            }
        }
        return fallback;
    }

    function field(label, id, placeholder, type, extra) {
        return '<label class="pricing-field-label">' + label
            + '<input id="' + id + '" type="' + (type || 'text') + '" placeholder="' + placeholder + '" '
            + (extra || '') + ' class="pricing-field-input"></label>';
    }

    function selectModelHtml() {
        var options = ['<option value="">请选择已启用模型</option>'];
        availableModels.forEach(function(model) {
            options.push('<option value="' + Number(model.id) + '">' + escapeHtml(model.provider) + ' / '
                + escapeHtml(model.modelName) + '</option>');
        });
        return '<label class="pricing-field-label">模型'
            + '<select id="pricingModelId" class="pricing-field-input">' + options.join('') + '</select></label>';
    }

    function providerOptions() {
        var names = {};
        availableModels.forEach(function(model) { if (model.provider) names[model.provider] = true; });
        return Object.keys(names).sort().map(function(name) {
            return '<option value="' + escapeHtml(name) + '">' + escapeHtml(name) + '</option>';
        }).join('');
    }

    function renderRows() {
        if (!pricingRows.length) {
            return '<tr><td colspan="13" class="pricing-empty">没有符合筛选条件的价格阶梯。</td></tr>';
        }
        return pricingRows.map(function(row) {
            return '<tr>'
                + '<td><span class="pricing-provider">' + escapeHtml(row.provider) + '</span></td>'
                + '<td class="pricing-model-name">' + escapeHtml(row.modelName) + '</td>'
                + '<td>' + tokenRange(row.minTokens, row.maxTokens) + '</td>'
                + '<td>' + tokenRange(row.minOutputTokens, row.maxOutputTokens) + '</td>'
                + '<td>' + escapeHtml(row.billingMode || 'standard') + '</td>'
                + '<td>' + money(row.inputPrice) + '</td>'
                + '<td>' + money(row.cachedInputPrice) + '</td>'
                + '<td>' + money(row.outputPrice) + '</td>'
                + '<td>' + money(row.peakInputPrice) + '</td>'
                + '<td>' + money(row.peakCachedInputPrice) + '</td>'
                + '<td>' + money(row.peakOutputPrice) + '</td>'
                + '<td>' + (row.free ? '<span class="pricing-free">免费</span>' : '-') + '</td>'
                + '<td><div class="pricing-actions">'
                + '<button class="pricing-action pricing-edit" data-id="' + Number(row.id) + '" title="编辑价格阶梯">编辑</button>'
                + '<button class="pricing-action pricing-delete" data-id="' + Number(row.id) + '" title="删除价格阶梯">删除</button>'
                + '</div></td></tr>';
        }).join('');
    }

    function renderPagination() {
        var pages = Math.max(1, Math.ceil(totalRows / pageSize));
        var begin = totalRows ? ((currentPage - 1) * pageSize + 1) : 0;
        var end = Math.min(currentPage * pageSize, totalRows);
        return '<div class="pricing-pagination"><span class="pricing-result-count">显示 ' + begin + '-' + end + '，共 ' + totalRows + ' 条</span>'
            + '<div class="pricing-page-actions"><button class="pricing-page-button" id="pricingPrevious" ' + (currentPage <= 1 ? 'disabled' : '') + '>上一页</button>'
            + '<span class="pricing-page-number">第 ' + currentPage + ' / ' + pages + ' 页</span>'
            + '<button class="pricing-page-button" id="pricingNext" ' + (currentPage >= pages ? 'disabled' : '') + '>下一页</button></div></div>';
    }

    function renderPage() {
        var headers = ['供应商', '模型', '输入 Token 区间', '输出 Token 区间', '计费模式', '标准输入', '标准缓存输入', '标准输出', '高峰输入', '高峰缓存输入', '高峰输出', '官方免费', '操作'];
        $('#item-content').html(
            '<style>'
            + '#model-pricing-container{min-height:100%;padding:24px;background:#f7f8fb;color:#182230;box-sizing:border-box}'
            + '.pricing-header{display:flex;justify-content:space-between;gap:16px;align-items:flex-start;margin:0 auto 16px;max-width:1680px}.pricing-title{margin:0;font-size:24px;line-height:1.3;font-weight:650}.pricing-description{margin:7px 0 0;color:#667085;font-size:13px;line-height:1.6}'
            + '.pricing-primary-button{padding:9px 14px;border:1px solid #175cd3;border-radius:6px;background:#175cd3;color:#fff;font-size:13px;cursor:pointer;white-space:nowrap}.pricing-primary-button:hover{background:#1849a9}'
            + '.pricing-toolbar,.pricing-table-card{max-width:1680px;margin:0 auto;background:#fff;border:1px solid #e4e7ec;border-radius:7px;box-shadow:0 1px 2px rgba(16,24,40,.04)}.pricing-toolbar{display:flex;align-items:flex-end;gap:12px;padding:14px 16px;margin-bottom:12px;flex-wrap:wrap}.pricing-filter{display:flex;flex-direction:column;gap:6px;min-width:180px;font-size:12px;font-weight:600;color:#475467}.pricing-filter-input{height:34px;padding:0 10px;border:1px solid #d0d5dd;border-radius:5px;background:#fff;color:#182230;font-size:13px;box-sizing:border-box}.pricing-filter-input:focus,.pricing-field-input:focus{outline:2px solid rgba(46,144,250,.18);border-color:#2e90fa}.pricing-filter-model{min-width:240px}.pricing-clear-button{height:34px;padding:0 11px;border:1px solid #d0d5dd;border-radius:5px;background:#fff;color:#344054;font-size:13px;cursor:pointer}.pricing-clear-button:hover{background:#f9fafb}'
            + '.pricing-table-card{overflow:auto}.pricing-table-wrap{min-width:1460px}.pricing-table{width:100%;border-collapse:collapse;font-size:13px;table-layout:fixed}.pricing-table th{padding:11px 10px;background:#f9fafb;color:#344054;border-bottom:1px solid #e4e7ec;text-align:left;font-weight:600;white-space:nowrap}.pricing-table td{padding:10px;border-bottom:1px solid #eaecf0;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;color:#344054}.pricing-table th:nth-child(1){width:7%}.pricing-table th:nth-child(2){width:15%}.pricing-table th:nth-child(3),.pricing-table th:nth-child(4){width:10%}.pricing-table th:nth-child(5){width:8%}.pricing-table th:nth-child(n+6):nth-child(-n+11){width:7%}.pricing-table th:nth-child(12){width:6%}.pricing-table th:nth-child(13){width:9%}.pricing-table tbody tr:hover{background:#fcfcfd}.pricing-table tbody tr:last-child td{border-bottom:0}.pricing-provider{display:inline-flex;padding:3px 7px;border-radius:4px;background:#eff8ff;color:#175cd3;font-size:12px;font-weight:600}.pricing-free{display:inline-flex;padding:3px 7px;border-radius:4px;background:#ecfdf3;color:#027a48;font-size:12px;font-weight:600}.pricing-model-name{color:#101828!important;font-weight:500}.pricing-empty{padding:38px!important;text-align:center;color:#667085!important}.pricing-actions{display:flex;align-items:center;gap:7px}.pricing-action{height:28px;padding:0 10px;border-radius:5px;font-size:12px;font-weight:600;cursor:pointer}.pricing-edit{color:#175cd3;background:#eff8ff;border:1px solid #b2ddff}.pricing-edit:hover{background:#d1e9ff}.pricing-delete{color:#b42318;background:#fef3f2;border:1px solid #fecdca}.pricing-delete:hover{background:#fee4e2}'
            + '.pricing-pagination{display:flex;justify-content:space-between;align-items:center;gap:12px;padding:12px 16px;border-top:1px solid #eaecf0;color:#667085;font-size:13px}.pricing-page-actions{display:flex;align-items:center;gap:8px}.pricing-page-button{height:30px;padding:0 10px;border:1px solid #d0d5dd;border-radius:5px;background:#fff;color:#344054;font-size:12px;cursor:pointer}.pricing-page-button:hover:not(:disabled){background:#f9fafb}.pricing-page-button:disabled{cursor:not-allowed;color:#98a2b3;background:#f9fafb}.pricing-page-number{min-width:80px;text-align:center;color:#475467;font-size:12px}'
            + '.pricing-dialog-mask{display:none;position:fixed;inset:0;background:rgba(16,24,40,.44);z-index:1200;align-items:center;justify-content:center}.pricing-dialog{width:min(760px,94vw);background:#fff;border-radius:8px;padding:20px;box-shadow:0 20px 44px rgba(16,24,40,.22);max-height:88vh;overflow:auto}.pricing-dialog-title-row{display:flex;justify-content:space-between;align-items:center}.pricing-dialog-title{margin:0;font-size:18px}.pricing-close{border:0;background:transparent;color:#667085;font-size:22px;line-height:1;cursor:pointer}.pricing-field-grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:12px;margin-top:16px}.pricing-field-label{font-size:13px;color:#344054;font-weight:600}.pricing-field-input{display:block;box-sizing:border-box;width:100%;height:36px;margin-top:6px;padding:0 9px;border:1px solid #d0d5dd;border-radius:5px;background:#fff;font-size:13px}.pricing-dialog-actions{display:flex;justify-content:flex-end;gap:8px;margin-top:20px}.pricing-secondary-button{padding:8px 14px;border:1px solid #d0d5dd;background:#fff;border-radius:5px;color:#344054;cursor:pointer}.pricing-save-button{padding:8px 14px;border:1px solid #175cd3;background:#175cd3;color:#fff;border-radius:5px;cursor:pointer}'
            + '@media(max-width:1200px){.pricing-table{font-size:12px}.pricing-table th,.pricing-table td{padding-left:6px;padding-right:6px}.pricing-table th:nth-child(5),.pricing-table td:nth-child(5),.pricing-table th:nth-child(7),.pricing-table td:nth-child(7),.pricing-table th:nth-child(8),.pricing-table td:nth-child(8){display:none}}@media(max-width:720px){#model-pricing-container{padding:16px}.pricing-header{flex-direction:column}.pricing-primary-button{width:100%}.pricing-toolbar{align-items:stretch}.pricing-filter,.pricing-filter-model{min-width:0;width:100%}.pricing-pagination{align-items:flex-start;flex-direction:column}.pricing-field-grid{grid-template-columns:1fr}.pricing-table th:nth-child(9),.pricing-table td:nth-child(9){display:none}}</style>'
            + '<div id="model-pricing-container"><div class="pricing-header"><div><h2 class="pricing-title">模型价格管理</h2><p class="pricing-description">维护 SaaS 对客户的实际计费价格。价格单位为 CNY / 百万 Token；输入、输出区间和计费模式共同决定命中的价格规则。</p></div><button id="pricingCreate" class="pricing-primary-button">新增价格阶梯</button></div>'
            + '<div class="pricing-toolbar"><label class="pricing-filter">供应商<select id="pricingProvider" class="pricing-filter-input"><option value="">全部供应商</option>' + providerOptions() + '</select></label><label class="pricing-filter pricing-filter-model">模型名称<input id="pricingModelSearch" class="pricing-filter-input" type="search" placeholder="输入模型名称筛选"></label><button id="pricingClearFilters" class="pricing-clear-button">清除筛选</button></div>'
            + '<div class="pricing-table-card"><div class="pricing-table-wrap"><table class="pricing-table"><thead><tr>' + headers.map(function(header) { return '<th>' + header + '</th>'; }).join('') + '</tr></thead><tbody id="pricingRows">' + renderRows() + '</tbody></table></div><div id="pricingPagination">' + renderPagination() + '</div></div></div>'
            + '<div id="pricingMask" class="pricing-dialog-mask"><div class="pricing-dialog"><div class="pricing-dialog-title-row"><h3 id="pricingDialogTitle" class="pricing-dialog-title">新增价格阶梯</h3><button id="pricingClose" class="pricing-close" title="关闭">x</button></div><input id="pricingId" type="hidden"><div class="pricing-field-grid">' + selectModelHtml() + field('输入下限（不含）', 'pricingMinTokens', '例如 0', 'number', 'min="0" step="1"') + field('输入上限（包含）', 'pricingMaxTokens', '例如 32768', 'number', 'min="1" step="1"') + field('输出下限（不含）', 'pricingMinOutputTokens', '全部输出填 -1', 'number', 'min="-1" step="1"') + field('输出上限（包含）', 'pricingMaxOutputTokens', '全部输出填 2147483647', 'number', 'min="0" step="1"') + '<label class="pricing-field-label">计费模式<select id="pricingBillingMode" class="pricing-field-input"><option value="standard">标准</option><option value="reasoning">推理</option></select></label>' + field('标准输入价格', 'pricingInput', 'CNY / 百万 Token', 'number', 'min="0" step="any"') + field('标准缓存输入价格', 'pricingCachedInput', '可留空', 'number', 'min="0" step="any"') + field('标准输出价格', 'pricingOutput', 'CNY / 百万 Token', 'number', 'min="0" step="any"') + field('高峰输入价格', 'pricingPeakInput', '可留空', 'number', 'min="0" step="any"') + field('高峰缓存输入价格', 'pricingPeakCachedInput', '可留空', 'number', 'min="0" step="any"') + field('高峰输出价格', 'pricingPeakOutput', '可留空', 'number', 'min="0" step="any"') + '<label class="pricing-field-label"><input id="pricingFree" type="checkbox"> 官方免费（输入和输出价格必须为 0）</label>' + '</div><div class="pricing-dialog-actions"><button id="pricingCancel" class="pricing-secondary-button">取消</button><button id="pricingSave" class="pricing-save-button">保存</button></div></div></div>'
        );
        bindEvents();
    }

    function currentFilters() { return {provider: $('#pricingProvider').val() || '', modelName: $('#pricingModelSearch').val() || ''}; }
    function renderList() { $('#pricingRows').html(renderRows()); $('#pricingPagination').html(renderPagination()); }

    function loadRows() {
        var filters = currentFilters();
        $.ajax({url: '/modelPricing/list', data: {provider: filters.provider, modelName: filters.modelName, page: currentPage, pageSize: pageSize}, cache: false,
            success: function(data) {
                pricingRows = data && Array.isArray(data.items) ? data.items : [];
                totalRows = data && Number(data.total) >= 0 ? Number(data.total) : 0;
                var lastPage = Math.max(1, Math.ceil(totalRows / pageSize));
                if (totalRows && currentPage > lastPage) { currentPage = lastPage; loadRows(); return; }
                renderList();
            },
            error: function(xhr) { $('#model-pricing-container').html('<div class="pricing-empty">' + escapeHtml(errorMessage(xhr, '读取模型价格失败')) + '</div>'); }
        });
    }

    function loadModels(done) {
        $.ajax({url: '/modelPricing/models', cache: false, success: function(data) { availableModels = Array.isArray(data) ? data : []; if (typeof done === 'function') done(); }, error: function(xhr) { availableModels = []; if (typeof done === 'function') done(errorMessage(xhr, '读取可计价模型失败')); }});
    }

    function nullableNumber(id) { var value = $(id).val(); return value === '' ? null : Number(value); }
    function openDialog(row) {
        $('#pricingDialogTitle').text(row ? '编辑价格阶梯' : '新增价格阶梯'); $('#pricingId').val(row ? row.id : ''); $('#pricingModelId').val(row ? String(row.modelId) : '').prop('disabled', !!row); $('#pricingMinTokens').val(row ? row.minTokens : '0'); $('#pricingMaxTokens').val(row ? row.maxTokens : ''); $('#pricingMinOutputTokens').val(row && row.minOutputTokens != null ? row.minOutputTokens : '-1'); $('#pricingMaxOutputTokens').val(row && row.maxOutputTokens != null ? row.maxOutputTokens : '2147483647'); $('#pricingBillingMode').val(row && row.billingMode ? row.billingMode : 'standard'); $('#pricingInput').val(row ? row.inputPrice : ''); $('#pricingCachedInput').val(row && row.cachedInputPrice != null ? row.cachedInputPrice : ''); $('#pricingOutput').val(row ? row.outputPrice : ''); $('#pricingPeakInput').val(row && row.peakInputPrice != null ? row.peakInputPrice : ''); $('#pricingPeakCachedInput').val(row && row.peakCachedInputPrice != null ? row.peakCachedInputPrice : ''); $('#pricingPeakOutput').val(row && row.peakOutputPrice != null ? row.peakOutputPrice : ''); $('#pricingFree').prop('checked', !!(row && row.free)); $('#pricingMask').css('display', 'flex');
    }
    function closeDialog() { $('#pricingMask').hide(); }
    function readPricing() { return {id: $('#pricingId').val() ? Number($('#pricingId').val()) : null, modelId: Number($('#pricingModelId').val()), minTokens: nullableNumber('#pricingMinTokens'), maxTokens: nullableNumber('#pricingMaxTokens'), minOutputTokens: nullableNumber('#pricingMinOutputTokens'), maxOutputTokens: nullableNumber('#pricingMaxOutputTokens'), billingMode: $('#pricingBillingMode').val(), inputPrice: nullableNumber('#pricingInput'), cachedInputPrice: nullableNumber('#pricingCachedInput'), outputPrice: nullableNumber('#pricingOutput'), peakInputPrice: nullableNumber('#pricingPeakInput'), peakCachedInputPrice: nullableNumber('#pricingPeakCachedInput'), peakOutputPrice: nullableNumber('#pricingPeakOutput'), free: $('#pricingFree').is(':checked')}; }
    function validPricing(pricing) {
        if (!pricing.id && (!pricing.modelId || pricing.modelId <= 0)) return '请选择模型';
        if (!Number.isInteger(pricing.minTokens) || !Number.isInteger(pricing.maxTokens) || pricing.minTokens < 0 || pricing.maxTokens <= pricing.minTokens) return 'Token 区间必须满足 0 <= 下限 < 上限';
        if (!Number.isInteger(pricing.minOutputTokens) || !Number.isInteger(pricing.maxOutputTokens) || pricing.minOutputTokens < -1 || pricing.maxOutputTokens <= pricing.minOutputTokens) return '输出 Token 区间必须满足 -1 <= 下限 < 上限';
        if (pricing.inputPrice == null || pricing.outputPrice == null || pricing.inputPrice < 0 || pricing.outputPrice < 0) return '请填写非负的标准输入价格和标准输出价格';
        if (pricing.free && (pricing.inputPrice !== 0 || pricing.outputPrice !== 0)) return '官方免费模型的标准输入和标准输出价格必须为 0';
        if (!pricing.free && pricing.inputPrice === 0 && pricing.outputPrice === 0) return '0 价格阶梯必须勾选官方免费';
        var numbers = ['cachedInputPrice', 'peakInputPrice', 'peakCachedInputPrice', 'peakOutputPrice'];
        for (var i = 0; i < numbers.length; i++) if (pricing[numbers[i]] != null && (isNaN(pricing[numbers[i]]) || pricing[numbers[i]] < 0)) return '价格必须为非负数';
        for (var j = 0; pricing.free && j < numbers.length; j++) if (pricing[numbers[j]] != null && pricing[numbers[j]] !== 0) return '官方免费模型的缓存和高峰价格必须为 0 或留空';
        return null;
    }
    function resetAndLoad() { currentPage = 1; loadRows(); }

    function bindEvents() {
        $('#pricingCreate').on('click', function() { openDialog(null); }); $('#pricingClose,#pricingCancel').on('click', closeDialog); $('#pricingMask').on('click', function(event) { if (event.target.id === 'pricingMask') closeDialog(); });
        $('#pricingProvider').on('change', resetAndLoad); $('#pricingModelSearch').on('input', function() { window.clearTimeout(searchTimer); searchTimer = window.setTimeout(resetAndLoad, 260); }); $('#pricingClearFilters').on('click', function() { $('#pricingProvider').val(''); $('#pricingModelSearch').val(''); resetAndLoad(); });
        $('#model-pricing-container').on('click', '#pricingPrevious', function() { if (currentPage > 1) { currentPage--; loadRows(); } }).on('click', '#pricingNext', function() { if (currentPage < Math.ceil(totalRows / pageSize)) { currentPage++; loadRows(); } }).on('click', '.pricing-edit', function() { var id = Number($(this).data('id')); var row = pricingRows.filter(function(item) { return Number(item.id) === id; })[0]; if (row) openDialog(row); }).on('click', '.pricing-delete', function() { var id = Number($(this).data('id')); if (!window.confirm('删除此价格阶梯？删除后该输入 Token 区间将无法计费。')) return; $.ajax({type: 'POST', url: '/modelPricing/delete', contentType: 'application/json', data: JSON.stringify({pricingId: id}), success: loadRows, error: function(xhr) { alert(errorMessage(xhr, '删除价格阶梯失败')); }}); });
        $('#pricingSave').on('click', function() { var pricing = readPricing(); var message = validPricing(pricing); if (message) { alert(message); return; } $.ajax({type: 'POST', url: '/modelPricing/save', contentType: 'application/json', data: JSON.stringify(pricing), success: function() { closeDialog(); loadRows(); }, error: function(xhr) { alert(errorMessage(xhr, '保存模型价格失败')); }}); });
    }

    window.loadModelPricingPage = function() {
        hideChatParts(); currentPage = 1; pageSize = 10; totalRows = 0;
        loadModels(function(error) { if (error) { $('#item-content').html('<div class="pricing-empty">' + escapeHtml(error) + '</div>'); return; } renderPage(); loadRows(); });
    };
})();

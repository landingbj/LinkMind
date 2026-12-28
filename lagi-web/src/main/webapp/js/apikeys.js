(function() {
    const t = window.tText || function(s) { return s; };
    const th = "padding:14px 16px;border-bottom:1px solid #e2e8f0;text-align:left;color:#64748b;font-size:12px;font-weight:700;letter-spacing:.02em;white-space:nowrap;background:#f8fafc;";
    const td = "padding:14px 16px;border-bottom:1px solid #eef2f7;vertical-align:middle;color:#1e293b;";
    const LANDING = "Landing";
    const LOCAL_KEY = "LocalKey";
    const OPENAI_COMPATIBLE = "OpenAICompatible";

    function state() {
        if (!window.__apiKeysPageState) {
            window.__apiKeysPageState = {
                localApiKeyEditable: true,
                localKeyEnabled: false,
                localKeyManagementRemote: false,
                types: [], localRows: [], configRows: [], localError: "", issuedKeys: {},
                page: 1, pageSize: 15
            };
        }
        return window.__apiKeysPageState;
    }

    function loggedIn() {
        return !!((typeof getCookie === "function" ? getCookie("userId") : "") || "");
    }

    function userId() {
        var cookie = (typeof getCookie === "function" ? getCookie("userId") : "") || "";
        if (cookie) return cookie;
        try { return localStorage.getItem("userId") || ""; } catch (e) { return ""; }
    }

    function escapeHtml(value) {
        return String(value == null ? "" : value).replace(/[&<>'"]/g, function(c) {
            return ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", "'": "&#39;", '"': "&quot;" })[c];
        });
    }

    function mask(value) {
        var key = String(value || "");
        if (!key) return "—";
        return key.length <= 10 ? key : key.slice(0, 6) + "..." + key.slice(-4);
    }

    function adminHeaders() {
        var value = ($("#localKeyAdminInput").val() || "").trim();
        return value ? { "X-LinkMind-Admin-Key": value } : {};
    }

    function localRequest(options) {
        options = options || {};
        options.headers = $.extend({}, adminHeaders(), options.headers || {});
        return $.ajax(options);
    }

    function localRow(item) {
        return {
            localKey: true, id: item.id, name: item.displayName || item.subjectId || t("未命名本地 Key"),
            subjectId: item.subjectId || "", remark: item.remark || "", provider: LOCAL_KEY,
            api_key: item.keyHint || item.apiKey || "", status: String(item.status || "").toLowerCase() === "active" ? 1 : 0
        };
    }

    function configRow(item) {
        var provider = item.provider || "";
        return {
            localKey: false, id: item.id, name: item.name || "", subjectId: item.api_address || item.apiAddress || "",
            remark: "", provider: provider, api_key: item.api_key || item.apiKey || "",
            // Landing keys are validated and charged by SaaS.  The local
            // status flag is only meaningful for a locally configured
            // provider key, so do not present it as an enable/disable state.
            cloudManaged: String(provider).toLowerCase() === "landing",
            status: item.status == null ? 0 : Number(item.status)
        };
    }

    function combinedRows() { return state().localRows.concat(state().configRows); }

    function action(css, index, label, color) {
        var destructive = color === "#ef4444";
        var style = destructive
            ? "border:1px solid #fecdd3;background:#fff1f2;color:#e11d48;"
            : "border:1px solid #dbeafe;background:#eff6ff;color:#2563eb;";
        return '<button type="button" class="' + css + '" data-row-index="' + index
            + '" style="margin-right:7px;padding:5px 9px;border-radius:6px;font-size:12px;line-height:1.1;cursor:pointer;' + style + '">'
            + escapeHtml(label) + "</button>";
    }

    function statusView(row) {
        if (row.localKey) {
            return Number(row.status) === 1
                ? { text: t("有效"), color: "#059669" }
                : { text: t("已吊销"), color: "#6b7280" };
        }
        if (row.cloudManaged) {
            return { text: t("云端管理"), color: "#2563eb", title: t("由 SaaS 账户、余额和云端 Key 状态决定") };
        }
        return Number(row.status) === 1
            ? { text: t("已启用"), color: "#059669" }
            : { text: t("未启用"), color: "#6b7280" };
    }

    function providerPill(row) {
        var provider = row.localKey ? t("本地 Key") : (row.provider || "—");
        if (row.cloudManaged) provider = "LinkMind SaaS";
        var color = row.cloudManaged ? "#4338ca" : (row.localKey ? "#047857" : "#475569");
        var background = row.cloudManaged ? "#eef2ff" : (row.localKey ? "#ecfdf5" : "#f1f5f9");
        return '<span style="display:inline-flex;align-items:center;padding:4px 8px;border-radius:999px;background:' + background
            + ';color:' + color + ';font-size:12px;font-weight:600;white-space:nowrap;">' + escapeHtml(provider) + "</span>";
    }

    function statusPill(view) {
        var background = view.text === t("云端管理") ? "#eff6ff" : (view.color === "#059669" ? "#ecfdf5" : "#f8fafc");
        return '<span title="' + escapeHtml(view.title || "") + '" style="display:inline-flex;align-items:center;padding:4px 8px;border-radius:999px;background:'
            + background + ';color:' + view.color + ';font-size:12px;font-weight:600;white-space:nowrap;">' + escapeHtml(view.text) + "</span>";
    }

    function maskedKeyPill(apiKey) {
        return '<span style="display:inline-block;padding:5px 8px;border:1px solid #e2e8f0;border-radius:6px;background:#f8fafc;color:#334155;font-family:ui-monospace,Consolas,monospace;font-size:12px;letter-spacing:.01em;">'
            + escapeHtml(mask(apiKey)) + "</span>";
    }

    function refreshSummary(rows) {
        var total = rows.length;
        var cloud = rows.filter(function(row) { return row.cloudManaged; }).length;
        var local = rows.filter(function(row) { return row.localKey; }).length;
        var configured = total - cloud - local;
        var parts = [
            '<span style="font-weight:700;color:#0f172a;">' + escapeHtml(String(total)) + "</span> " + escapeHtml(t("个密钥")),
            '<span style="font-weight:700;color:#4338ca;">' + escapeHtml(String(cloud)) + "</span> " + escapeHtml(t("个云端"))
        ];
        if (configured > 0) parts.push('<span style="font-weight:700;color:#475569;">' + escapeHtml(String(configured)) + "</span> " + escapeHtml(t("个本机渠道")));
        if (local > 0) parts.push('<span style="font-weight:700;color:#047857;">' + escapeHtml(String(local)) + "</span> lmk_");
        $("#apiKeysSummary").html(parts.join('<span style="color:#cbd5e1;padding:0 8px;">|</span>'));
    }

    function paginationHtml(total, page, pageCount) {
        var st = state();
        var from = total === 0 ? 0 : (page - 1) * st.pageSize + 1;
        var to = Math.min(total, page * st.pageSize);
        var button = "min-width:76px;padding:7px 10px;border:1px solid #d7dee9;border-radius:7px;background:#fff;color:#334155;cursor:pointer;font-size:12px;font-weight:600;";
        var disabled = "opacity:.42;cursor:not-allowed;background:#f8fafc;";
        var options = [10, 15, 20, 30].map(function(size) {
            return '<option value="' + size + '" ' + (st.pageSize === size ? "selected" : "") + ">" + size + "</option>";
        }).join("");
        return '<div id="apiKeysPagination" style="display:flex;align-items:center;justify-content:space-between;gap:14px;flex-wrap:wrap;padding:12px 16px;background:#fbfdff;border-top:1px solid #e8eef6;font-size:12px;color:#64748b;">'
            + '<div style="display:flex;align-items:center;gap:10px;"><span>' + escapeHtml(t("显示 " + from + "–" + to + "，共 " + total + " 条")) + "</span>"
            + '<label style="display:flex;align-items:center;gap:5px;white-space:nowrap;">' + escapeHtml(t("每页")) + '<select id="apiKeyPageSize" style="height:28px;padding:0 22px 0 8px;border:1px solid #d7dee9;border-radius:6px;background:#fff;color:#334155;outline:none;">' + options + "</select></label></div>"
            + '<div style="display:flex;align-items:center;gap:8px;"><span style="color:#94a3b8;white-space:nowrap;">' + escapeHtml(t("第 " + page + " / " + pageCount + " 页")) + "</span>"
            + '<button type="button" class="api-key-page-link" data-page="' + (page - 1) + '" ' + (page <= 1 ? "disabled" : "") + ' style="' + button + (page <= 1 ? disabled : "") + '">‹ ' + escapeHtml(t("上一页")) + "</button>"
            + '<button type="button" class="api-key-page-link" data-page="' + (page + 1) + '" ' + (page >= pageCount ? "disabled" : "") + ' style="' + button + (page >= pageCount ? disabled : "") + '">' + escapeHtml(t("下一页")) + " ›</button></div>"
            + "</div>";
    }

    function renderRows() {
        var rows = combinedRows();
        if (!rows.length) {
            $("#apiKeysPagination").remove();
            return '<tr><td colspan="6" style="padding:24px;text-align:center;color:#9ca3af;">'
                + escapeHtml(state().localError || t("暂无数据")) + "</td></tr>";
        }
        var st = state();
        var pageCount = Math.max(1, Math.ceil(rows.length / st.pageSize));
        st.page = Math.min(Math.max(1, st.page), pageCount);
        var offset = (st.page - 1) * st.pageSize;
        var pageRows = rows.slice(offset, offset + st.pageSize);
        $("#apiKeysPagination").remove();
        $("#apiKeysTableWrap").append(paginationHtml(rows.length, st.page, pageCount));
        return pageRows.map(function(row, index) {
            var local = !!row.localKey;
            var active = Number(row.status) === 1;
            var status = statusView(row);
            var actions = [];
            if (local && active) {
                actions.push(action("api-key-copy-link", offset + index, t("复制")));
                actions.push(action("local-key-remark-link", offset + index, t("改备注")));
                actions.push(action("local-key-revoke-link", offset + index, t("吊销"), "#ef4444"));
            } else if (!local) {
                if (String(row.provider).toLowerCase() !== "landing") {
                    actions.push(action("api-key-toggle-link", offset + index, active ? t("禁用") : t("启用"), active ? "#f59e0b" : "#10b981"));
                }
                actions.push(action("api-key-copy-link", offset + index, t("复制")));
                actions.push(action("api-key-delete-link", offset + index, t("删除"), "#ef4444"));
            }
            var note = row.remark ? '<div style="margin-top:4px;color:#9ca3af;font-size:12px;">'
                + escapeHtml(row.remark) + "</div>" : "";
            return "<tr>"
                + '<td style="' + td + 'font-weight:600;">' + escapeHtml(row.name || "—") + note + "</td>"
                + '<td style="' + td + 'color:' + (row.subjectId ? "#475569" : "#94a3b8") + ';">' + escapeHtml(row.subjectId || "—") + "</td>"
                + '<td style="' + td + '">' + providerPill(row) + "</td>"
                + '<td style="' + td + '">' + maskedKeyPill(row.api_key) + "</td>"
                + '<td style="' + td + '">' + statusPill(status) + "</td>"
                + '<td style="' + td + 'white-space:nowrap;">' + (actions.join("") || "—") + "</td></tr>";
        }).join("");
    }

    function refreshTable() {
        var rows = combinedRows();
        $("#apiKeysTbody").html(renderRows());
        refreshSummary(rows);
        var st = state(), messages = [];
        if (st.localKeyEnabled) messages.push(t("本地 lmk_ Key 仅在当前节点有效，不会透传至云端。"));
        if (!loggedIn()) messages.push(t("未登录：仅展示本机配置和本地 Key；云端 SaaS Key 登录后合并展示。"));
        if (st.localError) messages.push(st.localError);
        $("#apiKeysModeHint").text(messages.join(" ")).toggle(!!messages.length);
    }

    function syncMode(res) {
        var st = state();
        if (res && typeof res.localApiKeyEditable === "boolean") st.localApiKeyEditable = res.localApiKeyEditable;
        if (res && typeof res.localKeyEnabled === "boolean") st.localKeyEnabled = res.localKeyEnabled;
        if (res && typeof res.localKeyManagementRemote === "boolean") st.localKeyManagementRemote = res.localKeyManagementRemote;
    }

    function loadProviders(done) {
        $.ajax({ type: "GET", url: "/apiKey/providers", contentType: "application/json;charset=utf-8",
            success: function(res) {
                syncMode(res);
                state().types = res && res.status === "success" && Array.isArray(res.data) ? res.data : [];
                updateProviderOptions(); refreshTable(); if (done) done();
            }, error: function() { if (done) done(); }
        });
    }

    function loadLocalKeys() {
        var st = state();
        if (!st.localKeyEnabled) { st.localRows = []; refreshTable(); return; }
        localRequest({ type: "GET", url: "/v1/local-keys", contentType: "application/json;charset=utf-8",
            success: function(data) { st.localError = ""; st.localRows = Array.isArray(data) ? data.map(localRow) : []; st.page = 1; refreshTable(); },
            error: function(xhr) {
                st.localRows = [];
                st.localError = xhr && xhr.status === 403
                    ? t("本地 Key 管理仅限本机回环地址；远程管理请填写 general.local_key.admin_key。") : t("本地 Key 列表不可用。");
                st.page = 1; refreshTable();
            }
        });
    }

    function loadConfigKeys() {
        $.ajax({ type: "GET", url: "/apiKey/list", data: { userId: loggedIn() ? userId() : "" }, contentType: "application/json;charset=utf-8",
            success: function(res) {
                syncMode(res);
                state().configRows = res && res.status === "success" && Array.isArray(res.data) ? res.data.map(configRow) : [];
                state().page = 1;
                refreshTable();
            }, error: function() { state().configRows = []; refreshTable(); }
        });
    }

    function updateProviderOptions() {
        var st = state();
        var types = (st.types || []).filter(function(provider) { return provider && provider !== LOCAL_KEY; });
        if (st.localKeyEnabled) types.unshift(LOCAL_KEY);
        $("#apiKeyAddProviderSelect").html('<option value="">' + escapeHtml(t("请选择 provider")) + "</option>"
            + types.map(function(provider) {
                return '<option value="' + escapeHtml(provider) + '">' + escapeHtml(provider === LOCAL_KEY ? t("本地 Key（LocalKey）") : provider) + "</option>";
            }).join(""));
        toggleAddFields();
    }

    function toggleAddFields() {
        var provider = ($("#apiKeyAddProviderSelect").val() || "").trim();
        var local = provider === LOCAL_KEY, landing = provider === LANDING, compatible = provider === OPENAI_COMPATIBLE;
        $("#apiKeyAddStandardKeyBlock").toggle(!local && !landing);
        $("#apiKeyLandingHint").toggle(landing); $("#apiKeyLocalHint,#apiKeyLocalSubjectWrap").toggle(local);
        $("#apiKeyAddOpenAIFields,#apiKeyAddApiAddressWrap").toggle(compatible);
    }

    function openCreate() {
        $("#apiKeyIssuedWrap").hide(); $("#apiKeyIssuedValue").val("");
        $("#apiKeyAddProviderSelect").val("");
        $("#apiKeyAddApiKeyInput,#apiKeyAddNameInput,#apiKeyAddModelInput,#apiKeyAddApiAddressInput,#apiKeyAddLocalSubjectInput").val("");
        toggleAddFields(); $("#apiKeysCreateMask").css("display", "flex");
    }

    function addKey() {
        var provider = ($("#apiKeyAddProviderSelect").val() || "").trim();
        var name = ($("#apiKeyAddNameInput").val() || "").trim();
        if (!provider || !name) { alert(t("请选择 provider 并填写名称")); return; }
        if (provider === LOCAL_KEY) { createLocalKey(name); return; }
        if (provider === LANDING && !loggedIn()) { alert(t("云端 Landing Key 需要先登录")); return; }
        if (provider !== LANDING && !state().localApiKeyEditable) { alert(t("本机上游 Key 管理已关闭")); return; }
        var apiKey = ($("#apiKeyAddApiKeyInput").val() || "").trim();
        if (provider !== LANDING && !apiKey) { alert(t("请输入 API Key")); return; }
        var payload = { provider: provider, apiKey: apiKey, name: name };
        if (provider === LANDING) payload.userId = userId();
        if (provider === OPENAI_COMPATIBLE) {
            payload.model = ($("#apiKeyAddModelInput").val() || "").trim();
            payload.apiAddress = ($("#apiKeyAddApiAddressInput").val() || "").trim();
            if (!payload.model) { alert(t("OpenAICompatible 类型需要 model")); return; }
        }
        $.ajax({ type: "POST", url: "/apiKey/add", contentType: "application/json;charset=utf-8", data: JSON.stringify(payload),
            success: function(res) { if (res && res.status === "success") { $("#apiKeysCreateMask").hide(); loadConfigKeys(); } else alert((res && res.msg) || t("新增失败")); },
            error: function() { alert(t("新增失败")); }
        });
    }

    function createLocalKey(name) {
        var subject = ($("#apiKeyAddLocalSubjectInput").val() || "").trim();
        if (!subject) { alert(t("本地 Key 标识为必填项")); return; }
        localRequest({ type: "POST", url: "/v1/local-keys/create", contentType: "application/json;charset=utf-8",
            data: JSON.stringify({ subjectId: subject, displayName: name, remark: "" }),
            success: function(created) {
                if (!created || !created.apiKey) { alert(t("本地 Key 创建失败")); return; }
                state().issuedKeys[created.id] = created.apiKey;
                $("#apiKeyIssuedValue").val(created.apiKey); $("#apiKeyIssuedWrap").show(); loadLocalKeys();
            }, error: function(xhr) { alert((xhr.responseJSON && xhr.responseJSON.error) || t("本地 Key 创建失败")); }
        });
    }

    function rowAt(element) { return combinedRows()[Number($(element).data("row-index"))]; }

    function copyText(value) {
        if (!value) { alert(t("暂无可复制的密钥")); return; }
        if (navigator.clipboard && navigator.clipboard.writeText) {
            navigator.clipboard.writeText(value).then(function() { alert(t("已复制")); }, function() { fallbackCopy(value); });
        } else fallbackCopy(value);
    }

    function fallbackCopy(value) {
        var area = document.createElement("textarea"); area.value = value; document.body.appendChild(area); area.select();
        var ok = false; try { ok = document.execCommand("copy"); } catch (e) { }
        document.body.removeChild(area); alert(ok ? t("已复制") : t("复制失败"));
    }

    function copyRow(row) {
        if (!row) return;
        if (!row.localKey) { copyText(row.api_key); return; }
        var cached = state().issuedKeys[row.id];
        if (cached) { copyText(cached); return; }
        localRequest({ type: "GET", url: "/v1/local-keys/secret", data: { id: row.id },
            success: function(key) { if (key && key.apiKey) { state().issuedKeys[row.id] = key.apiKey; copyText(key.apiKey); } else alert(t("无法读取该本地 Key")); },
            error: function(xhr) { alert((xhr.responseJSON && xhr.responseJSON.error) || t("复制本地 Key 失败")); }
        });
    }

    function ask(message, done) {
        var answer = window.confirm(message);
        if (answer && typeof answer.then === "function") answer.then(done); else done(!!answer);
    }

    function revokeLocal(row) {
        ask(t("吊销后无法恢复，确认继续吗？"), function(ok) {
            if (!ok) return;
            localRequest({ type: "POST", url: "/v1/local-keys/revoke", contentType: "application/json;charset=utf-8", data: JSON.stringify({ id: row.id }),
                success: function() { delete state().issuedKeys[row.id]; loadLocalKeys(); },
                error: function(xhr) { alert((xhr.responseJSON && xhr.responseJSON.error) || t("吊销失败")); }
            });
        });
    }

    function updateRemark(row) {
        var remark = window.prompt(t("本地 Key 备注"), row.remark || "");
        if (remark === null) return;
        localRequest({ type: "POST", url: "/v1/local-keys/remark", contentType: "application/json;charset=utf-8", data: JSON.stringify({ id: row.id, remark: remark }),
            success: loadLocalKeys, error: function(xhr) { alert((xhr.responseJSON && xhr.responseJSON.error) || t("保存备注失败")); }
        });
    }

    function deleteConfig(row) {
        if (!row) return;
        if (String(row.provider).toLowerCase() === "landing" && !loggedIn()) { alert(t("请先登录")); return; }
        ask(t("确认删除该模型的 API Key 吗？"), function(ok) {
            if (!ok) return;
            $.ajax({ type: "POST", url: "/apiKey/delete", contentType: "application/json;charset=utf-8",
                data: JSON.stringify({ id: row.id, apiKey: row.api_key, provider: row.provider, userId: userId() }),
                success: function(res) { if (res && res.status === "success") loadConfigKeys(); else alert((res && res.msg) || t("删除失败")); },
                error: function() { alert(t("删除失败")); }
            });
        });
    }

    function toggleConfig(row) {
        if (!row) return;
        $.ajax({ type: "POST", url: "/apiKey/toggle", contentType: "application/json;charset=utf-8",
            data: JSON.stringify({ id: row.id, provider: row.provider, enabled: Number(row.status) !== 1, userId: userId() }),
            success: function(res) { if (res && res.status === "success") loadConfigKeys(); else alert((res && res.msg) || t("保存失败")); },
            error: function() { alert(t("保存失败")); }
        });
    }

    function bind() {
        $("#apiKeysCreateBtn").on("click", openCreate);
        $("#apiKeysCloseBtn").on("click", function() { $("#apiKeysCreateMask").hide(); });
        $("#apiKeysCreateMask").on("click", function(e) { if (e.target.id === "apiKeysCreateMask") $(this).hide(); });
        $("#apiKeyAddProviderSelect").on("change", toggleAddFields); $("#apiKeyCreateConfirmBtn").on("click", addKey);
        $("#localKeyRefreshBtn").on("click", loadLocalKeys); $("#apiKeyIssuedCopyBtn").on("click", function() { copyText($("#apiKeyIssuedValue").val()); });
        $("#api-keys-container").on("click", ".api-key-copy-link", function() { copyRow(rowAt(this)); });
        $("#api-keys-container").on("click", ".local-key-revoke-link", function() { revokeLocal(rowAt(this)); });
        $("#api-keys-container").on("click", ".local-key-remark-link", function() { updateRemark(rowAt(this)); });
        $("#api-keys-container").on("click", ".api-key-delete-link", function() { deleteConfig(rowAt(this)); });
        $("#api-keys-container").on("click", ".api-key-toggle-link", function() { toggleConfig(rowAt(this)); });
        $("#api-keys-container").on("click", ".api-key-page-link", function() {
            if (this.disabled) return;
            var page = Number($(this).data("page"));
            if (page > 0) { state().page = page; refreshTable(); }
        });
        $("#api-keys-container").on("change", "#apiKeyPageSize", function() {
            var pageSize = Number($(this).val());
            if ([10, 15, 20, 30].indexOf(pageSize) !== -1) {
                state().pageSize = pageSize;
                state().page = 1;
                refreshTable();
            }
        });
    }

    function renderPage() {
        if (typeof hideBallDiv === "function") hideBallDiv();
        $("#queryBox,#footer-info,#introduces,#topTitle").hide();
        $("#item-content").show().css({ height: "auto", "overflow-y": "visible" });
        var html = '<div id="api-keys-container" style="max-width:1440px;margin:0 auto;padding:24px 28px 30px;min-height:100%;background:#fff;">'
            + '<div style="display:flex;justify-content:space-between;align-items:center;gap:18px;flex-wrap:wrap;margin-bottom:16px;padding:20px 22px;border:1px solid #e0e7ff;border-radius:14px;background:linear-gradient(115deg,#f8faff 0%,#f5f3ff 100%);"><div><div style="display:inline-flex;align-items:center;padding:4px 9px;border-radius:999px;background:#e0e7ff;color:#4338ca;font-size:12px;font-weight:700;letter-spacing:.03em;">' + escapeHtml(t("密钥管理")) + '</div><h2 style="margin:9px 0 0;font-size:26px;line-height:1.2;color:#0f172a;">API 密钥</h2><div style="margin-top:7px;color:#64748b;font-size:13px;">'
            + escapeHtml(t("统一查看本机渠道、本地 lmk_ Key 与云端 SaaS Key")) + '</div><div id="apiKeysSummary" style="margin-top:12px;color:#64748b;font-size:13px;"></div><div id="apiKeysModeHint" style="margin-top:8px;color:#64748b;font-size:12px;line-height:1.5;"></div></div><button type="button" id="apiKeysCreateBtn" style="padding:10px 16px;border:1px solid #4f46e5;border-radius:8px;background:#4f46e5;color:#fff;font-size:13px;font-weight:700;box-shadow:0 3px 8px rgba(79,70,229,.18);cursor:pointer;">'
            + escapeHtml(t("新增配置")) + '</button></div>'
            + '<div id="localKeyAdminBar" style="display:none;margin:0 0 12px;padding:10px 12px;background:#f8fafc;border:1px solid #e2e8f0;border-radius:8px;font-size:12px;color:#475569;">'
            + escapeHtml(t("远程管理本地 Key 时填写管理员密钥：")) + '<input id="localKeyAdminInput" type="password" autocomplete="off" style="margin-left:8px;min-width:240px;padding:6px 8px;border:1px solid #cbd5e1;border-radius:5px;" placeholder="general.local_key.admin_key" /><button id="localKeyRefreshBtn" type="button" style="margin-left:8px;padding:6px 10px;border:0;border-radius:5px;background:#e2e8f0;cursor:pointer;">'
            + escapeHtml(t("刷新本地 Key")) + '</button></div>'
            + '<div id="apiKeysTableWrap" style="border:1px solid #e2e8f0;border-radius:12px;background:#fff;box-shadow:0 5px 16px rgba(15,23,42,.04);overflow:hidden;"><table style="width:100%;border-collapse:collapse;font-size:13px;table-layout:fixed;"><thead><tr><th style="width:17%;' + th + '">' + escapeHtml(t("名称")) + '</th><th style="width:17%;' + th + '">' + escapeHtml(t("Key 标识 / 接口地址")) + '</th><th style="width:16%;' + th + '">' + escapeHtml(t("提供商")) + '</th><th style="width:18%;' + th + '">API 密钥</th><th style="width:16%;' + th + '">' + escapeHtml(t("状态")) + '</th><th style="width:16%;' + th + '">' + escapeHtml(t("操作")) + '</th></tr></thead><tbody id="apiKeysTbody"><tr><td colspan="6" style="padding:32px;text-align:center;color:#94a3b8;">' + escapeHtml(t("加载中...")) + '</td></tr></tbody></table></div>'
            + '<div id="apiKeysCreateMask" style="display:none;position:fixed;inset:0;background:rgba(0,0,0,.32);z-index:1200;align-items:center;justify-content:center;"><div style="width:min(560px,92vw);background:#fff;border:1px solid #e5e7eb;border-radius:12px;padding:16px;box-shadow:0 10px 30px rgba(15,23,42,.18);"><div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:12px;"><div style="font-size:20px;font-weight:600;">API Key 配置</div><button type="button" id="apiKeysCloseBtn" style="border:0;background:transparent;font-size:20px;cursor:pointer;">×</button></div><div style="display:grid;gap:10px;">'
            + '<label style="font-size:13px;color:#374151;">provider<select id="apiKeyAddProviderSelect" style="margin-top:6px;width:100%;padding:8px;border:1px solid #d1d5db;border-radius:6px;"><option value="">' + escapeHtml(t("请选择 provider")) + '</option></select></label>'
            + '<label style="font-size:13px;color:#374151;">' + escapeHtml(t("名称")) + '<span style="color:#dc2626;">*</span><input id="apiKeyAddNameInput" type="text" placeholder="' + escapeHtml(t("例如：工作用 Key")) + '" style="margin-top:6px;width:100%;padding:8px;border:1px solid #d1d5db;border-radius:6px;" /></label>'
            + '<label id="apiKeyLocalSubjectWrap" style="display:none;font-size:13px;color:#374151;">' + escapeHtml(t("本地 Key 标识")) + '<span style="color:#dc2626;">*</span><input id="apiKeyAddLocalSubjectInput" type="text" placeholder="' + escapeHtml(t("例如：team-a 或 user-001")) + '" style="margin-top:6px;width:100%;padding:8px;border:1px solid #d1d5db;border-radius:6px;" /></label>'
            + '<div id="apiKeyAddOpenAIFields" style="display:none;"><label style="font-size:13px;color:#374151;">model<input id="apiKeyAddModelInput" type="text" style="margin-top:6px;width:100%;padding:8px;border:1px solid #d1d5db;border-radius:6px;" /></label></div><label id="apiKeyAddApiAddressWrap" style="display:none;font-size:13px;color:#374151;">api_address（可选）<input id="apiKeyAddApiAddressInput" type="text" style="margin-top:6px;width:100%;padding:8px;border:1px solid #d1d5db;border-radius:6px;" /></label>'
            + '<div id="apiKeyLandingHint" style="display:none;padding:10px 12px;border-radius:8px;background:#f0f9ff;color:#0369a1;font-size:13px;">' + escapeHtml(t("云端 Landing Key 由服务端创建并关联当前登录账号。")) + '</div><div id="apiKeyLocalHint" style="display:none;padding:10px 12px;border-radius:8px;background:#ecfdf5;color:#047857;font-size:13px;">' + escapeHtml(t("将生成仅在当前 LinkMind 节点有效的 lmk_ Key；本机私钥不会暴露给调用方。")) + '</div>'
            + '<div id="apiKeyAddStandardKeyBlock"><label style="font-size:13px;color:#374151;">API Key<input id="apiKeyAddApiKeyInput" type="text" style="margin-top:6px;width:100%;padding:8px;border:1px solid #d1d5db;border-radius:6px;" /></label></div><div id="apiKeyIssuedWrap" style="display:none;padding:10px;border:1px solid #86efac;background:#f0fdf4;border-radius:8px;"><div style="font-size:12px;color:#166534;margin-bottom:6px;">' + escapeHtml(t("请立即复制并保存，之后仍可在受保护的本地管理页复制。")) + '</div><input id="apiKeyIssuedValue" readonly style="width:calc(100% - 70px);padding:7px;border:1px solid #bbf7d0;border-radius:5px;font-family:ui-monospace,Consolas,monospace;" /><button id="apiKeyIssuedCopyBtn" type="button" style="margin-left:6px;padding:7px;border:0;border-radius:5px;background:#059669;color:#fff;cursor:pointer;">' + escapeHtml(t("复制")) + '</button></div></div><button id="apiKeyCreateConfirmBtn" type="button" style="margin-top:14px;width:100%;padding:10px;border:0;border-radius:8px;background:#6366f1;color:#fff;cursor:pointer;">' + escapeHtml(t("新增")) + '</button></div></div>';
        $("#item-content").html((window.tHtml || function(s) { return s; })(html));
        bind();
        loadProviders(function() {
            $("#localKeyAdminBar").toggle(state().localKeyEnabled && state().localKeyManagementRemote);
            loadLocalKeys(); loadConfigKeys();
        });
    }

    window.loadApiKeysPage = renderPage;

    /** Used by the chat UI; only SaaS credentials are selected from this mixed list. */
    window.fetchLandingApiKeyForChat = function() {
        return new Promise(function(resolve) {
            if (!loggedIn()) { resolve(null); return; }
            $.ajax({ type: "GET", url: "/apiKey/list", data: { userId: userId() }, contentType: "application/json;charset=utf-8",
                success: function(res) {
                    var keys = res && res.status === "success" && Array.isArray(res.data) ? res.data : [];
                    var landing = keys.filter(function(item) { return String(item.provider || "").toLowerCase() === "landing"; });
                    var selected = landing.filter(function(item) { return Number(item.status) === 1; })[0] || landing[0];
                    resolve(selected ? String(selected.api_key || selected.apiKey || "").trim() || null : null);
                }, error: function() { resolve(null); }
            });
        });
    };
})();

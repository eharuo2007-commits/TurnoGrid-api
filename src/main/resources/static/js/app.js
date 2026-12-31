(() => {
    const MONTHS = ["Janeiro","Fevereiro","Março","Abril","Maio","Junho","Julho","Agosto","Setembro","Outubro","Novembro","Dezembro"];
    const DOW = ["D","S","T","Q","Q","S","S"];

    let currentUser = null;
    let departments = [];
    let templates = [];
    let employees = [];
    let currentMatrix = null;
    let viewMode = "month";

    const $ = (id) => document.getElementById(id);

    // Tema claro/escuro
    const initTheme = () => {
        const saved = localStorage.getItem("tg-theme") || "light";
        document.documentElement.setAttribute("data-theme", saved);
        $("theme-toggle").textContent = saved === "dark" ? "☀️" : "🌙";
    };
    $("theme-toggle").addEventListener("click", () => {
        const next = document.documentElement.getAttribute("data-theme") === "dark" ? "light" : "dark";
        document.documentElement.setAttribute("data-theme", next);
        localStorage.setItem("tg-theme", next);
        $("theme-toggle").textContent = next === "dark" ? "☀️" : "🌙";
    });

    const toast = (msg, type = "info") => {
        const el = $("toast");
        el.textContent = msg;
        el.className = "toast " + (type === "error" ? "error" : type === "success" ? "success" : "");
        el.hidden = false;
        clearTimeout(el._t);
        el._t = setTimeout(() => { el.hidden = true; }, 3800);
    };

    const api = async (url, options = {}) => {
        const res = await fetch(url, {
            credentials: "same-origin",
            headers: { "Content-Type": "application/json", ...(options.headers || {}) },
            ...options
        });
        if (res.status === 401) {
            showLogin();
            throw new Error("Sessão expirada.");
        }
        if (res.status === 204) return null;
        const data = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(data.message || "Erro na requisição.");
        return data;
    };

    const showLogin = () => {
        currentUser = null;
        $("login-view").hidden = false;
        $("app-view").hidden = true;
    };

    const showApp = async () => {
        $("login-view").hidden = true;
        $("app-view").hidden = false;
        $("user-badge").textContent = `${currentUser.nome} · ${currentUser.role}`;

        const isAdmin = currentUser.role === "ADMIN";
        const isManagerOrAdmin = isAdmin || currentUser.role === "GESTOR";
        document.querySelectorAll(".admin-only").forEach(el => el.hidden = !isAdmin);
        document.querySelectorAll(".manager-or-admin").forEach(el => el.hidden = !isManagerOrAdmin);

        initDateControls();
        await loadReferenceData();
        await loadDashboardAndSchedule();
        if (isAdmin) loadAudit();
    };

    const initDateControls = () => {
        const monthSel = $("filter-month");
        if (monthSel.options.length === 0) {
            MONTHS.forEach((m, idx) => {
                const opt = new Option(m, idx + 1);
                monthSel.add(opt);
            });
        }
        const now = new Date();
        $("filter-month").value = now.getMonth() + 1;
        $("filter-year").value = now.getFullYear();
        const importYearEl = $("hol-import-year");
        if (importYearEl) importYearEl.value = Math.max(2027, now.getFullYear() + 1);
        const weekSel = $("filter-week");
        weekSel.innerHTML = "";
        for (let w = 1; w <= 5; w++) {
            weekSel.add(new Option(`Semana ${w}`, w));
        }
    };

    const loadReferenceData = async () => {
        const [depts, tpls, emps] = await Promise.all([
            api("/api/departments"),
            api("/api/shift-templates"),
            api("/api/employees")
        ]);
        departments = depts;
        templates = tpls;
        employees = emps;

        const filterDept = $("filter-dept");
        const prevDept = filterDept.value;
        filterDept.innerHTML = '<option value="">Todos</option>';
        depts.forEach(d => filterDept.add(new Option(d.nome, d.id)));
        if (currentUser.role === "GESTOR" && currentUser.departmentId) {
            filterDept.value = currentUser.departmentId;
            filterDept.disabled = true;
        } else {
            filterDept.disabled = false;
            filterDept.value = prevDept;
        }

        const fillSelect = (id, items, labelFn, allowEmpty = false) => {
            const sel = $(id);
            if (!sel) return;
            sel.innerHTML = allowEmpty ? '<option value="">(Nenhum)</option>' : "";
            items.forEach(i => sel.add(new Option(labelFn(i), i.id)));
        };
        fillSelect("shift-employee", emps, e => `${e.nome} (${e.matricula})`);
        fillSelect("emp-dept", depts, d => d.nome);
        fillSelect("emp-template", tpls, t => t.nome, true);
    };

    const loadDashboardAndSchedule = async () => {
        const year = Number($("filter-year").value);
        const month = Number($("filter-month").value);
        const deptId = $("filter-dept").value;
        const qs = `year=${year}&month=${month}${deptId ? `&departmentId=${deptId}` : ""}`;

        const [kpis, matrix] = await Promise.all([
            api(`/api/dashboard/kpis?${qs}`),
            api(`/api/schedules?${qs}`)
        ]);
        currentMatrix = matrix;

        $("kpi-hours").textContent = `${kpis.totalPlannedHours}h`;
        $("kpi-gaps").textContent = kpis.uncoveredDays;
        $("kpi-swaps").textContent = kpis.pendingSwaps;
        $("kpi-absences").textContent = kpis.absenteeismCount;

        renderAlerts(matrix.coverageGaps, matrix.restWarnings);
        renderMatrix(matrix);
        renderSummary(matrix.hoursSummary);
    };

    const renderAlerts = (gaps, warnings) => {
        const box = $("alerts-box");
        const items = [];
        if (gaps && gaps.length) {
            const sample = gaps.slice(0, 6).map(g => `<li><strong>Descobertura:</strong> ${g.departmentName} em ${g.date} (${g.scheduledCount}/${g.minimumRequired})</li>`);
            if (gaps.length > 6) sample.push(`<li>… e mais ${gaps.length - 6} dia(s) com descobertura.</li>`);
            items.push(...sample);
        }
        if (warnings && warnings.length) {
            warnings.slice(0, 5).forEach(w => items.push(`<li><strong>Interjornada:</strong> ${w.message}</li>`));
        }
        if (!items.length) {
            box.hidden = true;
            return;
        }
        box.hidden = false;
        box.innerHTML = `<strong>Alertas automáticos do motor de regras:</strong><ul>${items.join("")}</ul>`;
    };

    const shiftVisual = (s) => {
        if (s.status === "FOLGA") return { cls: "shift-off", label: "FOL" };
        if (s.status === "FERIAS") return { cls: "shift-vacation", label: "FÉR" };
        if (s.status === "ATESTADO") return { cls: "shift-sick", label: "ATE" };
        if (s.status === "FERIADO") return { cls: "shift-holiday", label: "FER" };
        if (s.noturno) return { cls: "shift-night", label: `${s.horaInicio.slice(0,2)}hN` };
        if (s.horaInicio.startsWith("07") && s.horaFim.startsWith("19")) return { cls: "shift-day", label: "12hD" };
        return { cls: "shift-normal", label: `${s.horaInicio.slice(0,5)}` };
    };

    const renderMatrix = (matrix) => {
        const daysInMonth = new Date(matrix.year, matrix.month, 0).getDate();
        let startDay = 1, endDay = daysInMonth;
        if (viewMode === "week") {
            const w = Number($("filter-week").value) || 1;
            startDay = (w - 1) * 7 + 1;
            endDay = Math.min(startDay + 6, daysInMonth);
        }

        const gapDates = new Set((matrix.coverageGaps || []).map(g => g.date));
        const head = $("matrix-head");
        const body = $("matrix-body");

        let headHtml = `<tr><th class="sticky-col">Colaborador</th>`;
        for (let d = startDay; d <= endDay; d++) {
            const dt = new Date(matrix.year, matrix.month - 1, d);
            const iso = `${matrix.year}-${String(matrix.month).padStart(2, "0")}-${String(d).padStart(2, "0")}`;
            const gapCls = gapDates.has(iso) ? "col-gap" : "";
            headHtml += `<th class="${gapCls}">${String(d).padStart(2, "0")}<br><small>${DOW[dt.getDay()]}</small></th>`;
        }
        headHtml += `</tr>`;
        head.innerHTML = headHtml;

        const byEmp = new Map();
        matrix.shifts.forEach(s => {
            if (!byEmp.has(s.employeeId)) {
                byEmp.set(s.employeeId, { name: s.employeeName, dept: s.departmentName, mat: s.matricula, map: new Map() });
            }
            byEmp.get(s.employeeId).map.set(s.data, s);
        });

        if (byEmp.size === 0) {
            body.innerHTML = `<tr><td colspan="${endDay - startDay + 2}" class="muted" style="padding:20px;">Nenhum turno gerado para este período. Clique em <strong>Gerar Escala</strong> para preencher automaticamente.</td></tr>`;
            return;
        }

        let bodyHtml = "";
        for (const [, emp] of byEmp) {
            bodyHtml += `<tr><td class="sticky-col"><strong>${emp.name}</strong><br><small class="muted">${emp.dept} · ${emp.mat}</small></td>`;
            for (let d = startDay; d <= endDay; d++) {
                const iso = `${matrix.year}-${String(matrix.month).padStart(2, "0")}-${String(d).padStart(2, "0")}`;
                const s = emp.map.get(iso);
                const gapCls = gapDates.has(iso) ? "col-gap" : "";
                if (!s) {
                    bodyHtml += `<td class="${gapCls}">-</td>`;
                } else {
                    const v = shiftVisual(s);
                    const tip = `#${s.id} | ${s.status} ${s.horaInicio}-${s.horaFim}${s.observacao ? " | " + s.observacao : ""}`;
                    bodyHtml += `<td class="${gapCls}"><button type="button" class="cell-btn ${v.cls}" title="${tip}" data-shift-id="${s.id}">${v.label}</button></td>`;
                }
            }
            bodyHtml += `</tr>`;
        }
        body.innerHTML = bodyHtml;

        body.querySelectorAll(".cell-btn").forEach(btn => {
            btn.addEventListener("click", () => {
                const shift = currentMatrix.shifts.find(s => s.id === Number(btn.dataset.shiftId));
                if (!shift) return;
                if (currentUser.role === "COLABORADOR") {
                    $("swap-origin-id").value = shift.id;
                    $("dialog-swap").showModal();
                    return;
                }
                openShiftModal(shift);
            });
        });
    };

    const renderSummary = (rows) => {
        $("summary-body").innerHTML = (rows || []).map(r => `
            <tr>
                <td>${r.departmentName}</td>
                <td>${r.matricula}</td>
                <td><strong>${r.employeeName}</strong></td>
                <td>${r.plannedHours}h</td>
                <td>${r.workedDays}</td>
                <td>${r.offDays}</td>
                <td>${r.absenceDays}</td>
            </tr>`).join("") || `<tr><td colspan="7" class="muted">Sem dados no período.</td></tr>`;
    };

    const openShiftModal = (shift = null) => {
        $("shift-modal-title").textContent = shift ? `Editar Turno #${shift.id}` : "Registrar Turno / Exceção";
        $("shift-id").value = shift ? shift.id : "";
        $("shift-employee").value = shift ? shift.employeeId : (employees[0]?.id || "");
        $("shift-employee").disabled = Boolean(shift);
        $("shift-date").value = shift ? shift.data : `${$("filter-year").value}-${String($("filter-month").value).padStart(2, "0")}-01`;
        $("shift-start").value = shift ? shift.horaInicio.slice(0, 5) : "08:00";
        $("shift-end").value = shift ? shift.horaFim.slice(0, 5) : "17:48";
        $("shift-status").value = shift ? shift.status : "PREVISTO";
        $("shift-night").checked = shift ? shift.noturno : false;
        $("shift-obs").value = shift?.observacao || "";
        $("shift-delete-btn").hidden = !shift;
        $("dialog-shift").showModal();
    };

    const loadSwaps = async () => {
        const list = await api("/api/swaps");
        const canApprove = currentUser.role === "ADMIN" || currentUser.role === "GESTOR";
        $("swaps-body").innerHTML = list.map(r => `
            <tr>
                <td>#${r.id}</td>
                <td>${r.departmentName}</td>
                <td>${r.colaboradorOrigem} (${r.dataOrigem} ${r.horarioOrigem})</td>
                <td>${r.colaboradorDestino} (${r.dataDestino} ${r.horarioDestino})</td>
                <td>${r.motivo}</td>
                <td><span class="badge ${r.status === "APROVADA" ? "shift-day" : r.status === "RECUSADA" ? "shift-sick" : "shift-vacation"}">${r.status}</span></td>
                <td>${r.aprovadoPor || "-"}</td>
                <td>
                    ${canApprove && r.status === "PENDENTE" ? `
                        <button class="btn btn-success btn-sm" data-approve="${r.id}">Aprovar</button>
                        <button class="btn btn-danger btn-sm" data-reject="${r.id}">Recusar</button>
                    ` : "-"}
                </td>
            </tr>`).join("") || `<tr><td colspan="8" class="muted">Nenhuma solicitação de troca.</td></tr>`;

        $("swaps-body").querySelectorAll("[data-approve]").forEach(b => b.addEventListener("click", async () => {
            try {
                await api(`/api/swaps/${b.dataset.approve}/approve`, { method: "POST" });
                toast("Troca aprovada com sucesso!", "success");
                loadSwaps(); loadDashboardAndSchedule();
            } catch (e) { toast(e.message, "error"); }
        }));
        $("swaps-body").querySelectorAll("[data-reject]").forEach(b => b.addEventListener("click", async () => {
            try {
                await api(`/api/swaps/${b.dataset.reject}/reject`, { method: "POST" });
                toast("Troca recusada.", "info");
                loadSwaps(); loadDashboardAndSchedule();
            } catch (e) { toast(e.message, "error"); }
        }));
    };

    const loadTemplates = async () => {
        const list = await api("/api/shift-templates");
        $("templates-body").innerHTML = list.map(t => `
            <tr>
                <td><strong>${t.nome}</strong></td>
                <td>${t.tipo}</td>
                <td>${t.diasTrabalho}x${t.diasFolga}</td>
                <td>${t.horaEntrada.slice(0,5)} – ${t.horaSaida.slice(0,5)}</td>
                <td>${t.intervaloMinutos} min</td>
                <td>${t.noturno ? "Sim" : "Não"}</td>
                <td><button class="btn btn-ghost btn-sm" data-del-tpl="${t.id}">Remover</button></td>
            </tr>`).join("");
        $("templates-body").querySelectorAll("[data-del-tpl]").forEach(b => b.addEventListener("click", async () => {
            await api(`/api/shift-templates/${b.dataset.delTpl}`, { method: "DELETE" });
            toast("Modelo desativado.", "success");
            loadTemplates(); loadReferenceData();
        }));
    };

    const loadEmployees = async () => {
        const list = await api("/api/employees");
        $("employees-body").innerHTML = list.map(e => `
            <tr>
                <td>${e.matricula}</td>
                <td><strong>${e.nome}</strong></td>
                <td>${e.email}</td>
                <td>${e.role}</td>
                <td>${e.departmentName}</td>
                <td>${e.cargo}</td>
                <td>${e.currentTemplateName || "-"}</td>
            </tr>`).join("");
    };

    const loadDepartments = async () => {
        const list = await api("/api/departments");
        $("departments-body").innerHTML = list.map(d => `
            <tr>
                <td>${d.id}</td>
                <td><strong>${d.nome}</strong></td>
                <td>${d.minimoPorTurno}</td>
                <td>${d.operaEmFeriado ? "Sim" : "Não"}</td>
                <td><button class="btn btn-ghost btn-sm" data-del-dept="${d.id}">Remover</button></td>
            </tr>`).join("");
        $("departments-body").querySelectorAll("[data-del-dept]").forEach(b => b.addEventListener("click", async () => {
            await api(`/api/departments/${b.dataset.delDept}`, { method: "DELETE" });
            toast("Departamento desativado.", "success");
            loadDepartments(); loadReferenceData();
        }));
    };

    const loadHolidays = async () => {
        const list = await api("/api/holidays");
        $("holidays-body").innerHTML = list.map(h => `
            <tr>
                <td>${h.data}</td>
                <td><strong>${h.descricao}</strong></td>
                <td>${h.abrangencia}</td>
                <td><button class="btn btn-ghost btn-sm" data-del-hol="${h.id}">Remover</button></td>
            </tr>`).join("");
        $("holidays-body").querySelectorAll("[data-del-hol]").forEach(b => b.addEventListener("click", async () => {
            await api(`/api/holidays/${b.dataset.delHol}`, { method: "DELETE" });
            toast("Feriado removido.", "success");
            loadHolidays();
        }));
    };

    const loadAudit = async () => {
        const list = await api("/api/audit-logs");
        $("audit-body").innerHTML = list.map(a => `
            <tr>
                <td>${a.createdAt.replace("T", " ").slice(0, 19)}</td>
                <td>${a.actorEmail}</td>
                <td>${a.entityName}</td>
                <td>${a.entityId}</td>
                <td><span class="badge shift-normal">${a.action}</span></td>
                <td>${a.oldValue || "-"}</td>
                <td>${a.newValue || "-"}</td>
            </tr>`).join("");
    };

    // Event bindings
    $("login-form").addEventListener("submit", async (e) => {
        e.preventDefault();
        $("login-error").hidden = true;
        try {
            currentUser = await api("/api/auth/login", {
                method: "POST",
                body: JSON.stringify({ email: $("login-email").value, password: $("login-password").value })
            });
            await showApp();
        } catch (err) {
            $("login-error").textContent = err.message;
            $("login-error").hidden = false;
        }
    });

    document.querySelectorAll("[data-demo]").forEach(btn => {
        btn.addEventListener("click", () => {
            $("login-email").value = btn.dataset.demo;
            $("login-password").value = "Demo@1234";
        });
    });

    $("logout-btn").addEventListener("click", async () => {
        await fetch("/api/auth/logout", { method: "POST", credentials: "same-origin" });
        showLogin();
    });

    document.querySelectorAll(".nav-btn").forEach(btn => {
        btn.addEventListener("click", async () => {
            document.querySelectorAll(".nav-btn").forEach(b => b.classList.remove("active"));
            btn.classList.add("active");
            document.querySelectorAll(".tab-panel").forEach(p => p.hidden = true);
            const tab = btn.dataset.tab;
            $(`tab-${tab}`).hidden = false;
            if (tab === "schedule") loadDashboardAndSchedule();
            if (tab === "swaps") loadSwaps();
            if (tab === "templates") loadTemplates();
            if (tab === "employees") loadEmployees();
            if (tab === "departments") loadDepartments();
            if (tab === "holidays") loadHolidays();
            if (tab === "audit") loadAudit();
        });
    });

    ["filter-month", "filter-year", "filter-dept"].forEach(id => {
        $(id).addEventListener("change", () => loadDashboardAndSchedule());
    });
    $("filter-week").addEventListener("change", () => currentMatrix && renderMatrix(currentMatrix));

    $("view-month").addEventListener("click", () => {
        viewMode = "month";
        $("view-month").classList.add("active");
        $("view-week").classList.remove("active");
        $("week-selector-wrap").hidden = true;
        if (currentMatrix) renderMatrix(currentMatrix);
    });
    $("view-week").addEventListener("click", () => {
        viewMode = "week";
        $("view-week").classList.add("active");
        $("view-month").classList.remove("active");
        $("week-selector-wrap").hidden = false;
        if (currentMatrix) renderMatrix(currentMatrix);
    });

    $("btn-generate").addEventListener("click", async () => {
        const year = Number($("filter-year").value);
        const month = Number($("filter-month").value);
        const selectedDept = $("filter-dept").value;
        try {
            const targetDepts = selectedDept ? [Number(selectedDept)] : departments.map(d => d.id);
            let total = 0;
            for (const deptId of targetDepts) {
                const res = await api(`/api/schedules/generate?departmentId=${deptId}&year=${year}&month=${month}`, { method: "POST" });
                total += res.generatedShifts;
            }
            toast(`Escala gerada: ${total} turno(s) criados.`, "success");
            await loadDashboardAndSchedule();
        } catch (e) { toast(e.message, "error"); }
    });

    $("btn-export-csv").addEventListener("click", () => {
        const year = Number($("filter-year").value);
        const month = Number($("filter-month").value);
        const deptId = $("filter-dept").value;
        window.location.href = `/api/schedules/export/csv?year=${year}&month=${month}${deptId ? `&departmentId=${deptId}` : ""}`;
    });

    $("btn-new-shift").addEventListener("click", () => openShiftModal(null));
    $("btn-open-swap").addEventListener("click", () => $("dialog-swap").showModal());
    $("btn-open-template").addEventListener("click", () => $("dialog-template").showModal());
    $("btn-open-employee").addEventListener("click", () => $("dialog-employee").showModal());
    $("btn-open-dept").addEventListener("click", () => $("dialog-dept").showModal());
    $("btn-open-holiday").addEventListener("click", () => $("dialog-holiday").showModal());
    $("btn-import-holidays").addEventListener("click", async () => {
        const year = Number($("hol-import-year").value);
        const btn = $("btn-import-holidays");
        const originalText = btn.textContent;
        btn.disabled = true;
        btn.textContent = "Importando...";
        try {
            const res = await api(`/api/holidays/import?year=${year}`, { method: "POST" });
            const srcLabel = res.source === "BRASIL_API" ? "BrasilAPI" : "cálculo nacional local";
            toast(`Feriados ${res.year}: ${res.importedCount} importado(s), ${res.skippedCount} já existente(s) (${srcLabel}).`, "success");
            await loadHolidays();
        } catch (err) {
            toast(err.message, "error");
        } finally {
            btn.disabled = false;
            btn.textContent = originalText;
        }
    });

    document.querySelectorAll("[data-close]").forEach(b => {
        b.addEventListener("click", () => $(b.dataset.close).close());
    });

    $("form-shift").addEventListener("submit", async (e) => {
        e.preventDefault();
        const id = $("shift-id").value;
        const payload = {
            employeeId: Number($("shift-employee").value),
            data: $("shift-date").value,
            horaInicio: $("shift-start").value + ":00",
            horaFim: $("shift-end").value + ":00",
            noturno: $("shift-night").checked,
            status: $("shift-status").value,
            observacao: $("shift-obs").value || null
        };
        try {
            const res = await api(id ? `/api/schedules/shifts/${id}` : "/api/schedules/shifts", {
                method: id ? "PUT" : "POST",
                body: JSON.stringify(payload)
            });
            $("dialog-shift").close();
            if (res.warnings?.length) toast(`Salvo com alerta: ${res.warnings[0].message}`, "error");
            else toast("Turno salvo com sucesso!", "success");
            loadDashboardAndSchedule();
        } catch (err) { toast(err.message, "error"); }
    });

    $("shift-delete-btn").addEventListener("click", async () => {
        const id = $("shift-id").value;
        if (!id) return;
        try {
            await api(`/api/schedules/shifts/${id}`, { method: "DELETE" });
            $("dialog-shift").close();
            toast("Turno excluído.", "success");
            loadDashboardAndSchedule();
        } catch (err) { toast(err.message, "error"); }
    });

    $("form-swap").addEventListener("submit", async (e) => {
        e.preventDefault();
        try {
            await api("/api/swaps", {
                method: "POST",
                body: JSON.stringify({
                    shiftOrigemId: Number($("swap-origin-id").value),
                    shiftDestinoId: Number($("swap-target-id").value),
                    motivo: $("swap-reason").value
                })
            });
            $("dialog-swap").close();
            toast("Solicitação de troca enviada!", "success");
            loadSwaps(); loadDashboardAndSchedule();
        } catch (err) { toast(err.message, "error"); }
    });

    $("form-template").addEventListener("submit", async (e) => {
        e.preventDefault();
        try {
            await api("/api/shift-templates", {
                method: "POST",
                body: JSON.stringify({
                    nome: $("tpl-name").value,
                    tipo: $("tpl-type").value,
                    diasTrabalho: Number($("tpl-work").value),
                    diasFolga: Number($("tpl-off").value),
                    horaEntrada: $("tpl-start").value + ":00",
                    horaSaida: $("tpl-end").value + ":00",
                    intervaloMinutos: Number($("tpl-break").value),
                    noturno: $("tpl-night").checked
                })
            });
            $("dialog-template").close();
            toast("Modelo criado!", "success");
            loadTemplates(); loadReferenceData();
        } catch (err) { toast(err.message, "error"); }
    });

    $("form-employee").addEventListener("submit", async (e) => {
        e.preventDefault();
        try {
            await api("/api/employees", {
                method: "POST",
                body: JSON.stringify({
                    nome: $("emp-name").value,
                    email: $("emp-email").value,
                    password: $("emp-password").value,
                    role: $("emp-role").value,
                    departmentId: Number($("emp-dept").value),
                    matricula: $("emp-matricula").value,
                    cargo: $("emp-cargo").value,
                    dataAdmissao: $("emp-admissao").value,
                    shiftTemplateId: $("emp-template").value ? Number($("emp-template").value) : null
                })
            });
            $("dialog-employee").close();
            toast("Colaborador cadastrado!", "success");
            loadEmployees(); loadReferenceData();
        } catch (err) { toast(err.message, "error"); }
    });

    $("form-dept").addEventListener("submit", async (e) => {
        e.preventDefault();
        try {
            await api("/api/departments", {
                method: "POST",
                body: JSON.stringify({
                    nome: $("dept-name").value,
                    minimoPorTurno: Number($("dept-min").value),
                    operaEmFeriado: $("dept-holiday").checked,
                    ativo: true
                })
            });
            $("dialog-dept").close();
            toast("Departamento criado!", "success");
            loadDepartments(); loadReferenceData();
        } catch (err) { toast(err.message, "error"); }
    });

    $("form-holiday").addEventListener("submit", async (e) => {
        e.preventDefault();
        try {
            await api("/api/holidays", {
                method: "POST",
                body: JSON.stringify({
                    data: $("hol-date").value,
                    descricao: $("hol-desc").value,
                    abrangencia: $("hol-scope").value
                })
            });
            $("dialog-holiday").close();
            toast("Feriado cadastrado!", "success");
            loadHolidays();
        } catch (err) { toast(err.message, "error"); }
    });

    // Boot
    initTheme();
    fetch("/api/auth/me", { credentials: "same-origin" })
        .then(r => r.ok ? r.json() : null)
        .then(user => user ? (currentUser = user, showApp()) : showLogin())
        .catch(() => showLogin());
})();

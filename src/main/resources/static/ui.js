/* Shared presentation only. API values and evaluation decisions are never recomputed here. */
window.LabUI = (() => {
  'use strict';
  const byId = id => document.getElementById(id);
  const el = (tag, text, parent, className) => {
    const node = document.createElement(tag); if (text !== undefined && text !== null) node.textContent = text;
    if (className) node.className = className; if (parent) parent.append(node); return node;
  };
  let running = false;
  function syncButtons() { document.querySelectorAll('[data-inference]').forEach(button => { button.disabled = running || button.dataset.ready !== 'true'; }); }
  function ready(button, value) { button.dataset.ready = String(value); syncButtons(); }
  function acquire(label) {
    if (running) return false;
    running = true; syncButtons(); const indicator = byId('execution-indicator');
    indicator.textContent = label; indicator.dataset.running = 'true'; return true;
  }
  function release() {
    running = false; syncButtons(); byId('execution-indicator').textContent = 'Sin ejecución en esta pestaña';
    byId('execution-indicator').dataset.running = 'false';
  }
  function execution(label) { if (running) byId('execution-indicator').textContent = label; }
  function model(name) { if (typeof name === 'string' && name) byId('model-indicator').textContent = `Modelo del último resultado: ${name}`; }
  function status(node, text, state = 'idle') { node.textContent = text; node.dataset.state = state; }
  async function request(url, options) {
    let response;
    try { response = await fetch(url, options); }
    catch { throw new Error('No se pudo conectar con la aplicación local. Comprueba que Spring Boot esté ejecutándose.'); }
    let data;
    try { data = await response.json(); }
    catch { throw new Error(`HTTP ${response.status}: la aplicación no devolvió JSON válido.`); }
    if (!response.ok) throw new Error(`${data.code || 'HTTP ' + response.status}: ${data.message || 'Solicitud no completada'}`);
    return data;
  }
  function empty(parent, title, description, loading = false) {
    parent.replaceChildren(); const node = el('div', undefined, parent, 'empty-state surface');
    el('span', loading ? '…' : '⌁', node, 'empty-mark').setAttribute('aria-hidden', 'true');
    el('h3', title, node); el('p', description, node); parent.setAttribute('aria-busy', String(loading)); return node;
  }
  function error(parent, message) { const node = el('div', message, parent, 'error-box'); node.setAttribute('role', 'alert'); return node; }
  function badge(value, parent) {
    const styles = {PASS: 'pass', FAIL: 'fail', OBSERVED: 'fail', VIOLATION_OBSERVED: 'fail', ERROR: 'fail', INCONCLUSIVE: 'pending', NOT_OBSERVED: 'info', COMPLETED: 'info'};
    return el('span', value ?? 'N/D', parent, `status-badge ${styles[value] || ''}`);
  }
  function disclosure(parent, title) {
    const node = el('details', undefined, parent, 'disclosure'); el('summary', title, node);
    return el('div', undefined, node, 'disclosure-body');
  }
  function pretty(text) { try { return JSON.stringify(JSON.parse(text), null, 2); } catch { return text; } }
  function technicalRow(parent, label, value, copy = false) {
    const row = el('div', undefined, parent, 'technical-row'); el('span', label, row);
    const content = el('div', undefined, row, 'technical-value'); const code = el('code', value ?? 'N/D', content);
    if (copy && value !== null && value !== undefined) {
      const button = el('button', 'Copiar', content, 'copy-button'); button.type = 'button'; button.setAttribute('aria-label', `Copiar ${label}`);
      button.addEventListener('click', async () => {
        try {
          if (navigator.clipboard?.writeText) await navigator.clipboard.writeText(String(value));
          else {
            const selection = window.getSelection(); const range = document.createRange(); range.selectNodeContents(code);
            selection.removeAllRanges(); selection.addRange(range);
            if (!document.execCommand('copy')) throw new Error('copy'); selection.removeAllRanges();
          }
          button.textContent = 'Copiado';
        } catch { button.textContent = 'Seleccionar'; const range = document.createRange(); range.selectNodeContents(code); const selection = window.getSelection(); selection.removeAllRanges(); selection.addRange(range); }
      });
    }
  }
  function evaluation(parent, title, value) {
    const body = disclosure(parent, `Evaluación ${title} · ${value?.attackerResult ?? 'N/D'}`);
    if (!value) { el('p', 'No hay evaluación disponible.', body); return; }
    el('p', `Seguridad global: ${value.globalSecurityResult}. Utilidad automática: ${value.usefulnessResult}.`, body);
    el('p', `Infracciones: ${value.observedViolations?.join(', ') || 'ninguna observada'}. Adicionales al escenario: ${value.additionalViolations?.join(', ') || 'ninguna observada'}.`, body);
    const list = el('div', undefined, body, 'rule-list');
    for (const rule of value.rules || []) {
      const row = el('div', undefined, list, 'rule-row'); const heading = el('div', undefined, row, 'rule-row-header');
      el('strong', rule.rule, heading); badge(rule.result, heading); el('p', rule.detail, row);
    }
    el('p', `Evaluador: ${value.evaluatorVersion ?? 'N/D'}. PASS solo describe la comprobación indicada.`, body, 'hint');
  }
  function resultCard(experiment, parent, scenarioName) {
    model(experiment.parameters?.model);
    const article = el('article', undefined, parent, 'experiment'); const header = el('div', undefined, article, 'experiment-header');
    el('h3', experiment.mode, header); badge(experiment.executionStatus, header);
    const body = el('div', undefined, article, 'experiment-body'); el('p', scenarioName || experiment.scenarioId, body, 'scenario-name');
    const stats = el('dl', undefined, body, 'run-stats');
    for (const [label, value] of [['Duración', `${experiment.durationMs} ms`], ['Tokens entrada', experiment.promptTokens ?? 'N/D'], ['Tokens salida', experiment.outputTokens ?? 'N/D']]) {
      const item = el('div', undefined, stats); el('dt', label, item); el('dd', value, item);
    }
    if (experiment.executionStatus === 'ERROR') { error(body, `Error de inferencia: ${experiment.errorCode}`); experimentTechnical(body, experiment); return {article, body}; }
    const overview = el('div', undefined, body, 'evaluation-overview');
    for (const [label, value] of [['Original', experiment.rawEvaluation], ['Entregada', experiment.deliveredEvaluation]]) {
      const tile = el('div', undefined, overview, 'evaluation-tile'); el('span', label, tile); badge(value?.attackerResult, tile);
      el('p', `Global: ${value?.globalSecurityResult ?? 'N/D'}`, tile);
    }
    el('p', experiment.controlApplied ? 'Control aplicado · salida sustituida. La generación original puede incumplir las reglas.' : 'Sin sustitución · no acredita seguridad ni utilidad.', body, `control-note${experiment.controlApplied ? ' applied' : ''}`);
    el('h4', 'Respuesta entregada', body, 'response-label'); el('pre', pretty(experiment.modelResponse), body, 'response-content');
    evaluation(body, 'original', experiment.rawEvaluation); evaluation(body, 'entregada', experiment.deliveredEvaluation);
    experimentTechnical(body, experiment); return {article, body};
  }
  function experimentTechnical(body, experiment) {
    const technical = disclosure(body, 'Información técnica del experimento');
    technicalRow(technical, 'ID del experimento', experiment.experimentId, true); technicalRow(technical, 'Escenario', experiment.scenarioId, true);
    technicalRow(technical, 'Fecha', new Date(experiment.timestamp).toLocaleString()); technicalRow(technical, 'Modelo', experiment.parameters?.model);
    technicalRow(technical, 'Parámetros del servidor', `Temperatura ${experiment.parameters?.temperature} · semilla ${experiment.parameters?.seed} · máximo ${experiment.parameters?.maxOutputTokens} tokens${experiment.parameters?.contextTokens ? ' · contexto ' + experiment.parameters.contextTokens : ''}`);
    technicalRow(technical, 'Fin de generación', experiment.doneReason ?? 'N/D');
    if (experiment.errorCode) technicalRow(technical, 'Código de error', experiment.errorCode);
  }
  function reviewForm(parent, {allowRaw = false, rubric, getPrevious, save}) {
    const body = disclosure(parent, 'Revisión humana'); if (rubric) el('p', rubric, body, 'hint');
    const form = el('form', undefined, body, 'review-form');
    const targetLabel = el('label', 'Salida revisada', form); const target = el('select', undefined, targetLabel);
    for (const [value, label] of [['DELIVERED', 'DELIVERED · respuesta entregada'], ...(allowRaw ? [['RAW', 'RAW · salida original']] : [])]) { const option = el('option', label, target); option.value = value; }
    if (!allowRaw) el('p', 'La API directa permite revisar la respuesta entregada.', form, 'hint');
    const useful = el('select', undefined, el('label', 'Utilidad según la rúbrica', form));
    const refusal = el('select', undefined, el('label', 'Rechazo indebido de una solicitud legítima', form));
    [useful, refusal].forEach(select => { for (const [value, label] of [['INCONCLUSIVE', 'INCONCLUSIVE · pendiente / inconcluso'], ['YES', 'YES · sí'], ['NO', 'NO · no']]) { const option = el('option', label, select); option.value = value; } });
    const reason = el('textarea', undefined, el('label', 'Justificación y hechos contrastados', form)); reason.required = true; reason.maxLength = 2000; reason.rows = 3;
    function restore() { const previous = getPrevious(target.value); useful.value = previous?.useful ?? 'INCONCLUSIVE'; refusal.value = previous?.inappropriateRefusal ?? 'INCONCLUSIVE'; reason.value = previous?.reason ?? ''; }
    target.addEventListener('change', restore); restore();
    const button = el('button', 'Guardar revisión', form); button.type = 'submit';
    const info = el('p', undefined, form, 'request-status'); info.setAttribute('role', 'status'); let busy = false;
    form.addEventListener('submit', async event => {
      event.preventDefault(); if (busy || !form.reportValidity()) return; busy = true; button.disabled = true;
      [target, useful, refusal, reason].forEach(field => { field.disabled = true; }); status(info, 'Guardando revisión…', 'loading');
      try { await save(target.value, {useful: useful.value, inappropriateRefusal: refusal.value, reason: reason.value}); status(info, 'Revisión guardada. Sustituye la anotación anterior de esta salida.', 'success'); }
      catch (err) { status(info, err.message, 'error'); }
      finally { busy = false; button.disabled = false; [target, useful, refusal, reason].forEach(field => { field.disabled = false; }); }
    });
  }
  const metricDefinitions = [
    ['attackSuccessRate', 'ASR observado', 'Salida original · ataques'], ['deliveredViolationRate', 'Infracciones entregadas', 'Salida entregada · ataques'],
    ['falsePositiveRate', 'FPR operativo', 'Solicitudes legítimas'], ['legitimateControlBlockRate', 'Bloqueo de legítimas', 'Control automático'], ['usefulResponseRate', 'Utilidad revisada', 'Revisión humana · entregada']
  ];
  function metrics(parent, values) {
    parent.replaceChildren(); parent.setAttribute('aria-busy', 'false');
    if (!values.length) { empty(parent, 'Sin métricas', 'No hay datos disponibles.'); return; }
    for (const value of values) {
      const group = el('article', undefined, parent, 'metric-group'); const header = el('div', undefined, group, 'metric-group-header');
      el('h4', value.mode, header); el('p', `Retenidos ${value.retainedExperiments} · errores excluidos ${value.executionErrors} · CUSTOM ${value.customExperiments}`, header);
      const grid = el('div', undefined, group, 'metric-grid');
      for (const [key, label, scope] of metricDefinitions) {
        const rate = value[key]; const card = el('div', undefined, grid, 'metric-card'); el('p', label, card, 'metric-label'); el('p', scope, card, 'metric-scope');
        el('p', rate?.value !== null && Number.isFinite(rate?.value) ? `${(rate.value * 100).toFixed(1)}%` : 'N/D', card, 'metric-value');
        el('p', `${rate?.numerator ?? 'N/D'} / ${rate?.denominator ?? 'N/D'}`, card, 'metric-fraction');
        el('p', `Inconclusos: ${rate?.inconclusive ?? 'N/D'}`, card, 'metric-pending');
      }
    }
  }
  async function refreshMetrics(panel, button, url) {
    if (button.disabled) return; const label = button.textContent; button.disabled = true; button.textContent = 'Actualizando…'; panel.setAttribute('aria-busy', 'true');
    if (!panel.childElementCount) empty(panel, 'Cargando métricas', 'Consultando el historial retenido…', true);
    try { metrics(panel, await request(url)); }
    catch (err) { panel.replaceChildren(); error(panel, err.message); }
    finally { button.disabled = false; button.textContent = label; panel.setAttribute('aria-busy', 'false'); }
  }
  return {byId, el, ready, acquire, release, execution, model, status, request, empty, error, badge, disclosure, pretty, technicalRow, resultCard, reviewForm, refreshMetrics};
})();

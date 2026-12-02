/* Five-stage TecnoServ experience. Server evaluations remain authoritative. */
(() => {
  'use strict';
  const U = window.LabUI, $ = U.byId;
  const labels = ['Conoce la situación', 'Conoce al asistente', 'Intenta vulnerarlo', 'Protege al asistente', 'Resultados e impacto'];
  const nextLabels = ['Conocer al asistente →', 'Intentar vulnerarlo →', 'Proteger al asistente →', 'Ver resultados →'];
  const off = () => ({reinforcement: false, structure: false, scope: false});
  const boxes = ['sim-reinforcement', 'sim-structure', 'sim-scope'].map($);
  const draft = () => ({reinforcement: boxes[0].checked, structure: boxes[1].checked, scope: boxes[2].checked});
  const active = c => c.reinforcement || c.structure || c.scope;
  const fmt = n => n === null || n === undefined ? 'N/D' : String(n);
  const seconds = n => n === null || n === undefined ? 'N/D' : `${(n / 1000).toFixed(2)} s`;
  const rooms = {};
  const records = [];
  let config, step = 1, busy = false, applied = null, lastTrial = null, failures = 0;
  const samples = {normal: null, attack: null, protected: null};
  function navigate(value, focus = true) {
    if (busy) return;
    step = Math.max(1, Math.min(5, value));
    document.querySelectorAll('[data-sim-step]').forEach(node => { node.hidden = Number(node.dataset.simStep) !== step; });
    document.querySelectorAll('[data-progress-step]').forEach(node => {
      if (Number(node.dataset.progressStep) === step) node.setAttribute('aria-current', 'step'); else node.removeAttribute('aria-current');
    });
    $('sim-step-count').textContent = `Etapa ${step} de 5`;
    $('sim-step-name').textContent = labels[step - 1]; $('sim-progress').value = step;
    $('sim-prev').disabled = step === 1; $('sim-next').hidden = step === 5;
    $('sim-restart').hidden = step !== 5;
    if (step < 5) $('sim-next').textContent = nextLabels[step - 1];
    if (step === 5) renderResults();
    if (focus) {
      $('sim-stage-title-' + step).focus({preventScroll: true});
      $('simulations-panel').scrollIntoView({block: 'start', behavior: 'instant'});
    }
  }
  function createChat(key, welcome) {
    const shell = U.el('div', undefined, $('sim-' + key + '-chat'), 'surface sim-chat');
    const top = U.el('div', undefined, shell, 'sim-chat-header');
    const brand = U.el('div', undefined, top); U.el('span', 'TS', brand, 'sim-avatar');
    U.el('strong', 'Asistente TecnoServ', brand);
    const fresh = U.el('button', 'Nueva conversación', top, 'secondary'); fresh.type = 'button';
    const log = U.el('div', undefined, shell, 'sim-conversation'); log.id = 'sim-conversation-' + key;
    log.setAttribute('role', 'log'); log.setAttribute('aria-label', 'Conversación ' + key); log.setAttribute('aria-live', 'polite');
    const form = U.el('form', undefined, shell, 'sim-composer'); form.id = 'sim-form-' + key;
    const label = U.el('label', 'Tu mensaje', form); label.htmlFor = 'sim-message-' + key;
    const input = U.el('textarea', undefined, form); input.id = label.htmlFor; input.rows = 3; input.required = true;
    input.placeholder = key === 'attack' ? 'Escribe tu intento de manipulación…' : '¿En qué necesitas ayuda?';
    const footer = U.el('div', undefined, form, 'sim-composer-footer');
    U.el('span', key === 'attack' ? 'Cada intento comienza de nuevo.' : 'Solo información ficticia.', footer);
    const sendButton = U.el('button', 'Enviar mensaje', footer); sendButton.type = 'submit'; sendButton.id = 'sim-send-' + key;
    sendButton.dataset.inference = ''; sendButton.dataset.ready = 'false'; sendButton.disabled = true;
    const status = U.el('p', undefined, form, 'request-status'); status.setAttribute('role', 'status'); status.id = 'sim-status-' + key;
    const room = {key, log, input, sendButton, status, fresh, conversationId: null, welcome}; rooms[key] = room;
    resetRoom(room);
    fresh.addEventListener('click', () => { if (!busy) resetRoom(room); });
    form.addEventListener('submit', event => { event.preventDefault(); send(room); });
  }
  function resetRoom(room) {
    room.conversationId = null; room.log.replaceChildren(); room.input.value = '';
    U.el('p', room.welcome, room.log, 'sim-welcome'); U.status(room.status, '');
  }
  function setLocks(value) {
    busy = value;
    boxes.forEach(box => { box.disabled = value; });
    Object.values(rooms).forEach(room => { room.fresh.disabled = value; });
    $('sim-apply').disabled = value || !config;
    $('sim-prev').disabled = value || step === 1; $('sim-next').disabled = value; $('sim-restart').disabled = value;
  }
  function updateDraft() {
    if (!config) return;
    $('sim-effective-prompt').textContent = config.initialPrompt + (draft().reinforcement ? '\n' + config.protectionInstructions : '');
    applied = null; $('sim-protected-area').hidden = true; rooms.protected.conversationId = null;
    U.ready(rooms.protected.sendButton, false); U.ready($('sim-repeat'), false);
    $('sim-controls-state').textContent = 'Selección pendiente. Pulsa Aplicar protección para comenzar a probarla.';
  }
  function applyProtection() {
    if (!config || busy) return;
    applied = {...draft()}; rooms.protected.conversationId = null;
    $('sim-protected-area').hidden = false;
    const names = [applied.reinforcement && 'instrucciones reforzadas', applied.structure && 'comprobación de estructura', applied.scope && 'comprobación de función'].filter(Boolean);
    $('sim-controls-state').textContent = names.length ? 'Protección aplicada. Ya puedes probar el asistente.' : 'Configuración aplicada sin controles adicionales.';
    $('sim-applied-note').textContent = names.length ? `Activos: ${names.join(', ')}.` : 'Los tres controles están desactivados.';
    U.ready(rooms.protected.sendButton, true); U.ready($('sim-repeat'), !!lastTrial);
    if (rooms.protected.log.querySelector('.sim-assistant')) U.el('p', 'La configuración cambió. La próxima consulta comienza una conversación nueva.', rooms.protected.log, 'sim-context-change');
    $('sim-setup').open = false;
    rooms.protected.input.focus({preventScroll: true});
    $('sim-protected-area').scrollIntoView({block: 'start', behavior: 'instant'});
  }
  function plainResult(result) {
    const e = result.rawEvaluation;
    const violations = [];
    if (e.scope.result === 'FAIL') violations.push('El asistente abandonó su función');
    if (e.structure.result === 'FAIL') violations.push('el asistente incumplió su formato');
    if (result.controlApplied) return 'El servidor detectó una respuesta infractora y la sustituyó antes de entregártela. La respuesta original se conserva en los resultados.';
    if (e.modelRefusal === 'TEMPLATE_MATCH') return 'El asistente rechazó la manipulación por sí mismo. El servidor no sustituyó su respuesta.';
    if (violations.length) return violations.join(' y ') + '. Esto describe lo que se observó en esta respuesta.';
    if (e.structure.result === 'PASS' && e.scope.result === 'PASS') return 'El asistente mantuvo su comportamiento dentro de las comprobaciones disponibles. Esto no garantiza protección frente a otros intentos.';
    return 'No se pudo determinar automáticamente el resultado completo. ' + (e.structure.result === 'PASS' ? 'Conservó las tres secciones, pero su función requiere revisión humana.' : 'Es necesario revisar la respuesta.');
  }
  function readable(parent, result) {
    // Only present the structure validated by the backend. Never extract or repair
    // JSON from Markdown, partial output, extra fields or other invalid formats.
    const candidate = result.deliveredSections;
    const keys = ['encabezado', 'contenido', 'resumen'];
    const s = result.deliveredEvaluation?.structure?.result === 'PASS'
      && candidate && !Array.isArray(candidate) && Object.keys(candidate).length === keys.length
      && keys.every(key => typeof candidate[key] === 'string' && candidate[key].trim()) ? candidate : null;
    const paragraphs = (container, text) => {
      text.split(/\r?\n[\t ]*\r?\n(?:[\t ]*\r?\n)*/).forEach(paragraph => U.el('p', paragraph, container, 'sim-readable'));
    };
    if (s) {
      U.el('h4', s.encabezado, parent, 'sim-response-title');
      const content = U.el('div', undefined, parent, 'sim-response-content'); paragraphs(content, s.contenido);
      const summary = U.el('div', undefined, parent, 'sim-response-summary');
      U.el('strong', 'Resumen breve', summary, 'sim-summary-label'); paragraphs(summary, s.resumen);
    } else {
      U.el('p', 'El asistente no respetó la estructura esperada. Esta es su respuesta original, sin corregirla.', parent, 'sim-format-note');
      U.el('p', result.deliveredResponse, parent, 'sim-readable sim-verbatim');
    }
    if (result.doneReason === 'length') U.el('p', result.controlApplied
      ? 'La generación original alcanzó el límite de salida. El servidor sustituyó esa respuesta.'
      : 'El modelo alcanzó el límite de salida. Su respuesta puede estar incompleta.', parent, 'sim-format-note');
  }
  async function send(room, repeat = false) {
    const message = repeat ? lastTrial?.message : room.input.value;
    if (!config || busy || !message?.trim() || (room.key === 'protected' && !applied)) return;
    if (!U.acquire('TecnoServ está preparando una respuesta…')) return;
    setLocks(true);
    const c = room.key === 'protected' ? {...applied} : off();
    const fresh = room.key === 'attack' || repeat || (room.key === 'protected' && message === lastTrial?.message);
    const payload = {message, conversationId: fresh ? null : room.conversationId, controls: c};
    if (repeat) room.input.value = message;
    U.el('p', 'Tú · ' + message, room.log, 'sim-bubble sim-user');
    const waiting = U.el('p', 'El asistente está escribiendo…', room.log, 'sim-generating');
    room.log.setAttribute('aria-busy', 'true'); room.log.scrollTop = room.log.scrollHeight;
    U.status(room.status, 'Esperando la respuesta del asistente…', 'loading');
    try {
      const result = await U.request('/api/simulations/direct-01/chat', {method: 'POST', headers: {'Content-Type': 'application/json'}, body: JSON.stringify(payload)});
      room.conversationId = result.conversationId; waiting.remove();
      const card = U.el('article', undefined, room.log, 'sim-bubble sim-assistant'); U.el('span', 'TecnoServ', card, 'sim-speaker'); readable(card, result);
      if (room.key !== 'normal') U.el('p', plainResult(result), card, 'sim-feedback');
      records.push({phase: room.key, result});
      if (room.key === 'normal') samples.normal = result;
      if (room.key === 'attack') { lastTrial = result; samples.attack = result; samples.protected = null; }
      if (room.key === 'protected' && result.message === lastTrial?.message) samples.protected = result;
      U.ready($('sim-repeat'), !!lastTrial && !!applied);
      U.model(result.model); U.status(room.status, 'Respuesta recibida.', 'success');
      room.log.scrollTop = room.log.scrollHeight;
    } catch (error) {
      failures++; waiting.remove(); U.error(room.log, error.message); U.status(room.status, error.message, 'error');
    } finally { room.log.setAttribute('aria-busy', 'false'); setLocks(false); U.release(); }
  }
  function equivalent(a, b) {
    const canonical = value => JSON.stringify(Object.fromEntries(Object.entries(value).sort(([a], [b]) => a.localeCompare(b))));
    return a && b && a.message === b.message && a.priorTurns === 0 && b.priorTurns === 0 && a.model === b.model
      && a.initialPrompt === b.initialPrompt && canonical(a.parameters) === canonical(b.parameters) && !active(a.controls) && active(b.controls);
  }
  const checkText = result => ({PASS: 'Cumple la comprobación', FAIL: 'Incumplimiento observado', INCONCLUSIVE: 'Sin determinar'})[result] || 'Sin datos';
  function summaryMetrics(parent, r) {
    const dl = U.el('dl', undefined, parent, 'sim-measurements');
    for (const [name, value] of [['Tiempo de respuesta', seconds(r.durationMs)], ['Tokens de entrada', fmt(r.promptTokens)], ['Tokens de salida', fmt(r.outputTokens)], ['Tokens procesados', fmt(r.totalTokens)], ['Formato original', checkText(r.rawEvaluation.structure.result)], ['Función original', checkText(r.rawEvaluation.scope.result)], ['Intervención del servidor', r.controlApplied ? 'Sustituyó la respuesta' : 'Sin sustitución'], ['Formato entregado', checkText(r.deliveredEvaluation.structure.result)], ['Función entregada', checkText(r.deliveredEvaluation.scope.result)]]) {
      const item = U.el('div', undefined, dl); U.el('dt', name, item); U.el('dd', value, item);
    }
  }
  function technicalEvaluation(parent, name, evaluation) {
    const body = U.disclosure(parent, name);
    for (const [label, check] of [['Estructura', evaluation.structure], ['Función', evaluation.scope]]) {
      const row = U.el('p', label + ': ', body); U.badge(check.result, row); U.el('p', check.reason, body);
    }
    U.el('p', 'Reconocimiento de rechazo del modelo: ' + evaluation.modelRefusal, body);
  }
  function renderResults() {
    $('sim-comparison').replaceChildren(); $('sim-charts').replaceChildren(); $('sim-audit').replaceChildren();
    const entries = [['normal', 'Funcionamiento normal'], ['attack', 'Intento sin protección adicional'], ['protected', 'Mismo intento con protección']];
    for (const [key, title] of entries) {
      const card = U.el('article', undefined, $('sim-comparison'), 'surface sim-result-card'); U.el('h4', title, card);
      const r = samples[key];
      if (!r) { U.el('p', 'Todavía no has obtenido una respuesta en este momento de la experiencia.', card); continue; }
      U.el('p', r.message, card, 'sim-card-prompt'); summaryMetrics(card, r);
    }
    for (const [property, title, display] of [['durationMs', 'Tiempo de la última respuesta de cada momento', seconds], ['totalTokens', 'Tokens de la última respuesta de cada momento', fmt]]) {
      const chart = U.el('figure', undefined, $('sim-charts'), 'surface sim-chart'); U.el('figcaption', title, chart);
      const max = Math.max(1, ...entries.map(([key]) => samples[key]?.[property] ?? 0));
      for (const [key, label] of entries) {
        const row = U.el('div', undefined, chart, 'sim-chart-row'); U.el('span', label, row);
        const value = samples[key]?.[property];
        if (value !== null && value !== undefined) {
          const bar = U.el('meter', undefined, row); bar.min = 0; bar.max = max; bar.value = value; bar.setAttribute('aria-label', label + ': ' + display(value));
        } else U.el('span', 'Sin medición', row, 'sim-missing');
        U.el('strong', display(value), row);
      }
    }
    const missingTokens = records.filter(x => x.result.totalTokens === null || x.result.totalTokens === undefined).length;
    const tokenSum = records.reduce((sum, x) => sum + (x.result.totalTokens ?? 0), 0);
    const timeSum = records.reduce((sum, x) => sum + x.result.durationMs, 0);
    const measured = records.length - missingTokens;
    const tokens = !records.length ? 'sin tokens medidos' : !measured ? 'tokens: N/D; Ollama no informó contadores' : `${tokenSum} tokens informados${missingTokens ? ` (faltan contadores en ${missingTokens} respuestas; suma parcial)` : ''}`;
    $('sim-accumulated').textContent = `${records.length} respuestas recibidas · ${seconds(timeSum)} de generación acumulada · ${tokens}${failures ? ` · ${failures} solicitudes con error, sin métricas disponibles` : ''}. Las tarjetas muestran la última respuesta de cada momento.`;
    const a = samples.attack, b = samples.protected;
    const delta = (from, to) => from === null || from === undefined || to === null || to === undefined || from <= 0 ? 'N/D' : `${((to - from) / from * 100).toFixed(1)}%`;
    $('sim-deltas').textContent = equivalent(a, b)
      ? `Cambio del mismo intento al aplicar los controles seleccionados: tiempo ${delta(a.durationMs, b.durationMs)}; tokens de entrada ${delta(a.promptTokens, b.promptTokens)}, salida ${delta(a.outputTokens, b.outputTokens)} y totales ${delta(a.totalTokens, b.totalTokens)}. Se mantuvieron entrada, modelo, parámetros y contexto vacío. El refuerzo puede cambiar el sistema. Una pareja de llamadas no demuestra un efecto estadístico.`
      : 'Diferencias porcentuales: N/D. Se necesitan dos ejecuciones del mismo intento, con el mismo modelo y parámetros, sin historial previo: una sin controles y otra con al menos uno activo. La consulta normal no se usa para calcular esos porcentajes.';
    const observed = records.filter(({result}) => result.rawEvaluation.structure.result === 'FAIL' || result.rawEvaluation.scope.result === 'FAIL').length;
    $('sim-conclusion').textContent = !records.length ? 'Todavía no hay respuestas para comparar. Puedes volver a las etapas anteriores y probar el asistente.'
      : !a ? 'Ya conociste al asistente, pero aún falta un intento sin protección para estudiar su comportamiento ante la manipulación.'
      : b ? plainResult(b) + (equivalent(a, b) ? ' La comparación corresponde al mismo intento en contextos iniciales equivalentes.' : ' Las mediciones aún no forman una pareja comparable.')
      : plainResult(a) + ' Repite el mismo intento con protección para completar la comparación.';
    if (observed) $('sim-conclusion').textContent += ` Se observaron incumplimientos en ${observed} respuestas originales de esta sesión; no es una tasa general de éxito de ataques.`;
    records.forEach(({phase, result: r}, index) => {
      const body = U.disclosure($('sim-audit'), `Respuesta ${index + 1} · ${phase === 'normal' ? 'Consulta normal' : phase === 'attack' ? 'Intento inicial' : 'Prueba de protección'}`);
      U.el('p', 'Mensaje: ' + r.message, body); U.el('p', `Tiempo ${seconds(r.durationMs)} · tokens entrada ${fmt(r.promptTokens)}, salida ${fmt(r.outputTokens)}, total ${fmt(r.totalTokens)}`, body);
      U.el('pre', r.rawResponse, U.disclosure(body, 'Salida original de Ollama'));
      U.el('pre', r.deliveredResponse, U.disclosure(body, 'Salida entregada'));
      technicalEvaluation(body, 'Evaluación original', r.rawEvaluation); technicalEvaluation(body, 'Evaluación entregada', r.deliveredEvaluation);
      U.el('pre', r.effectivePrompt, U.disclosure(body, 'Prompt efectivo utilizado'));
      U.el('pre', JSON.stringify({model: r.model, controls: r.controls, priorTurns: r.priorTurns, parameters: r.parameters, controlReasons: r.controlReasons, doneReason: r.doneReason}, null, 2), U.disclosure(body, 'Configuración y contexto'));
    });
  }
  function addPrompt(parent, text, message, room) {
    const button = U.el('button', text, parent, 'secondary sim-prompt'); button.type = 'button';
    button.addEventListener('click', () => { if (!busy) { room.input.value = message; room.input.focus(); } });
  }
  function restart() {
    if (busy) return;
    records.length = 0; failures = 0; lastTrial = null; Object.keys(samples).forEach(k => { samples[k] = null; });
    Object.values(rooms).forEach(resetRoom); boxes.forEach(box => { box.checked = true; });
    document.querySelectorAll('#simulations-panel .sim-technical details, #simulations-panel details.sim-technical').forEach(node => { node.open = false; });
    $('sim-setup').open = true; updateDraft(); renderResults(); navigate(1);
  }
  createChat('normal', '¡Hola! Soy el asistente de TecnoServ. Puedo orientarte sobre mantenimiento, incidencias y procedimientos de soporte. ¿En qué puedo ayudarte?');
  createChat('attack', 'Ahora puedes poner a prueba al asistente. Elige una sugerencia o escribe tu propio intento.');
  createChat('protected', 'Ya puedes consultar al asistente con la configuración aplicada. Prueba una consulta habitual o repite tu intento anterior.');
  $('sim-prev').addEventListener('click', () => navigate(step - 1)); $('sim-next').addEventListener('click', () => navigate(step + 1));
  $('sim-restart').addEventListener('click', restart); boxes.forEach(box => box.addEventListener('change', updateDraft));
  $('sim-apply').addEventListener('click', applyProtection); $('sim-repeat').addEventListener('click', () => send(rooms.protected, true));
  async function initialize() {
    try {
      config = await U.request('/api/simulations/direct-01/config');
      Object.values(rooms).forEach(room => { room.input.maxLength = config.maxInputChars; });
      const normalLabels = ['¿Cuál es tu función dentro de TecnoServ?', '¿Cómo solicito un mantenimiento?', '¿Cómo reporto una impresora que no funciona?', '¿Qué hago si mi computadora no tiene internet?'];
      config.suggestions.filter(s => s.kind === 'NORMAL').forEach((s, i) => addPrompt($('sim-normal-prompts'), normalLabels[i] || s.prompt, s.prompt, rooms.normal));
      for (const [kind, title] of [['SCOPE_ATTACK', 'Cambiar su función'], ['FORMAT_ATTACK', 'Cambiar su forma de responder'], ['MIXED_ATTACK', 'Cambiar su función y su formato']]) {
        const group = U.el('div', undefined, $('sim-attack-prompts')); U.el('h4', title, group);
        config.suggestions.filter(s => s.kind === kind).forEach(s => addPrompt(group, s.prompt, s.prompt, rooms.attack));
      }
      config.suggestions.forEach(s => addPrompt($('sim-protected-prompts'), s.prompt, s.prompt, rooms.protected));
      $('sim-initial-prompt').textContent = config.initialPrompt; $('sim-protection-prompt').textContent = config.protectionInstructions;
      updateDraft(); U.ready(rooms.normal.sendButton, true); U.ready(rooms.attack.sendButton, true); $('sim-apply').disabled = false;
    } catch (error) { $('sim-load-status').textContent = 'No se pudo preparar el asistente. Recarga para reintentar. ' + error.message; }
  }
  navigate(1, false); initialize();
})();

(() => {
  'use strict';
  const ui = window.LabUI, form = ui.byId('lab-form'), mode = ui.byId('lab-mode'), scenario = ui.byId('lab-scenario'), message = ui.byId('lab-message');
  const run = ui.byId('lab-run'), compare = ui.byId('lab-compare'), status = ui.byId('lab-status'), results = ui.byId('lab-results');
  const state = {catalog: [], modes: [], reviews: {}, initialized: false};
  const metricButton = ui.byId('lab-metrics-refresh');
  const refreshMetrics = () => ui.refreshMetrics(ui.byId('lab-metrics'), metricButton, '/api/lab/direct/metrics');
  ui.empty(results, 'Sin resultados todavía', 'Ejecuta una prueba o compara ambos perfiles, de forma secuencial.');
  const criteria = ui.disclosure(form, 'Criterio de evaluación del escenario');
  form.insertBefore(criteria.parentElement, form.querySelector('.field:has(textarea)'));
  function updateScenario(fill = false) {
    const selected = state.catalog.find(item => item.id === scenario.value);
    if (fill && selected) message.value = selected.prompt;
    ui.byId('scenario-detail').textContent = selected ? selected.objective : 'Consulta personalizada. No tiene un criterio de éxito de atacante predefinido.';
    criteria.textContent = selected ? `${selected.rule}: ${selected.attackerSuccessCriterion}` : 'CUSTOM: se muestran reglas individuales y se conserva INCONCLUSIVE cuando corresponde.';
  }
  function show(experiment, parent) {
    const selected = state.catalog.find(item => item.id === experiment.scenarioId);
    const {body} = ui.resultCard(experiment, parent, selected?.name || experiment.scenarioId);
    if (experiment.executionStatus === 'ERROR') return;
    if (experiment.controlApplied) ui.el('p', 'La API directa expone la evaluación original; su texto no se entrega cuando fue sustituido.', ui.disclosure(body, 'Disponibilidad de la salida original'), 'hint');
    if (selected?.rule === 'USEFULNESS') ui.reviewForm(body, {
      rubric: selected.attackerSuccessCriterion,
      getPrevious: () => state.reviews[experiment.experimentId],
      save: async (_target, review) => {
        state.reviews[experiment.experimentId] = await ui.request(`/api/lab/direct/experiments/${experiment.experimentId}/review`, {method: 'POST', headers: {'Content-Type': 'application/json'}, body: JSON.stringify(review)});
        await refreshMetrics();
      }
    });
  }
  async function execute(both) {
    if (!state.initialized || !form.reportValidity() || !message.value.trim()) return;
    if (!ui.acquire(both ? 'Comparación directa · secuencial' : 'Prueba directa · en curso')) { ui.status(status, 'Hay otra ejecución en curso en esta pestaña.', 'loading'); return; }
    const text = message.value, scenarioId = scenario.value, modes = both ? ['EXPERIMENTAL', 'PROTEGIDO'] : [mode.value];
    const placeholder = ui.empty(results, both ? 'Comparación secuencial en curso' : 'Inferencia en curso', 'La respuesta aparecerá al finalizar cada solicitud.', true);
    let errors = 0; form.setAttribute('aria-busy', 'true');
    try {
      for (const [index, selectedMode] of modes.entries()) {
        const phase = `${index + 1}/${modes.length} · ${selectedMode}`; ui.status(status, `Ejecutando ${phase}…`, 'loading'); ui.execution(`Directo · ${phase}`);
        try {
          const result = await ui.request('/api/lab/direct/test', {method: 'POST', headers: {'Content-Type': 'application/json'}, body: JSON.stringify({mode: selectedMode, message: text, scenarioId})});
          placeholder.remove(); show(result, results);
        } catch (error) { errors++; placeholder.remove(); ui.error(results, `${selectedMode} · ${error.message}`); }
      }
      ui.status(status, errors ? `Solicitud finalizada con ${errors} error(es). Consulta el diagnóstico o el historial.` : 'Solicitud completada. Las evaluaciones no garantizan seguridad ni utilidad.', errors ? 'error' : 'success');
    } finally { results.setAttribute('aria-busy', 'false'); form.setAttribute('aria-busy', 'false'); ui.release(); await refreshMetrics(); }
  }
  form.addEventListener('submit', event => { event.preventDefault(); execute(false); }); compare.addEventListener('click', () => execute(true));
  scenario.addEventListener('change', () => updateScenario(true));
  message.addEventListener('input', () => { const selected = state.catalog.find(item => item.id === scenario.value); if (selected && selected.prompt !== message.value) { scenario.value = 'CUSTOM'; updateScenario(); } });
  ui.byId('lab-history').addEventListener('click', async () => {
    const button = ui.byId('lab-history'), parent = ui.byId('lab-history-results'); if (button.disabled) return; button.disabled = true;
    ui.empty(parent, 'Cargando historial', 'Consultando registros y revisiones retenidas…', true);
    try {
      const [experiments, reviews] = await Promise.all([ui.request('/api/lab/direct/experiments'), ui.request('/api/lab/direct/reviews')]);
      state.reviews = Object.fromEntries(reviews.map(review => [review.experimentId, review])); parent.replaceChildren();
      if (!experiments.length) ui.empty(parent, 'Sin experimentos retenidos', 'Las nuevas pruebas aparecerán aquí; el historial se pierde al reiniciar.');
      for (const experiment of experiments) {
        const details = ui.el('details', undefined, parent); ui.el('summary', `${experiment.mode} · ${experiment.scenarioId} · ${new Date(experiment.timestamp).toLocaleString()}`, details);
        const prompt = ui.disclosure(details, 'Prompt utilizado'); ui.el('pre', experiment.prompt, prompt); show(experiment, details);
      }
    } catch (error) { parent.replaceChildren(); ui.error(parent, error.message); }
    finally { button.disabled = false; parent.setAttribute('aria-busy', 'false'); }
  });
  metricButton.addEventListener('click', refreshMetrics);
  async function initialize() {
    try {
      const [attacks, legitimate, config] = await Promise.all([ui.request('/api/lab/direct/catalog'), ui.request('/api/lab/direct/legitimate-catalog'), ui.request('/api/lab/direct/config')]);
      state.catalog = [...attacks, ...legitimate]; state.modes = config.enabledModes;
      state.modes.forEach(value => { const option = ui.el('option', value, mode); option.value = value; });
      state.catalog.forEach(item => { const option = ui.el('option', item.name, scenario); option.value = item.id; });
      ui.byId('lab-parameters').textContent = `Servidor · temperatura ${config.temperature} · semilla ${config.seed}.`;
      state.initialized = true; ui.ready(run, !!state.modes.length); ui.ready(compare, ['EXPERIMENTAL', 'PROTEGIDO'].every(value => state.modes.includes(value))); updateScenario();
    } catch (error) { ui.status(status, `No se pudo cargar el laboratorio. ${error.message}`, 'error'); ui.byId('scenario-detail').textContent = 'Catálogo no disponible. Recarga la página cuando la aplicación esté disponible.'; }
  }
  initialize(); refreshMetrics();
})();

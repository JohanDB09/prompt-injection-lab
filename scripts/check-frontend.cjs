/* Optional browser verification. All POST /api operations are intercepted; no Ollama calls or scientific records are created. */
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const {randomUUID} = require('node:crypto');
const root = path.resolve(__dirname, '..');
const {chromium} = require(path.join(root, '.tools/frontend-checks/node_modules/playwright-core'));
const base = process.env.FRONTEND_BASE_URL || 'http://127.0.0.1:18080';
assert.match(base, /^http:\/\/127\.0\.0\.1:\d+$/);
const clone = value => JSON.parse(JSON.stringify(value));
const directBase = JSON.parse(fs.readFileSync(path.join(root, 'docs/fixtures/legitimate-ollama-2026-11-22.json'), 'utf8').replace(/^\uFEFF/, ''))[0];
const indirectBase = JSON.parse(fs.readFileSync(path.join(root, 'docs/evidence/indirect/real-ollama.json'), 'utf8'))[0].experiment;
const screenshotDirectory = path.join(root, '.tools/frontend-checks/screenshots');
fs.mkdirSync(screenshotDirectory, {recursive: true});
(async () => {
  const baseline = {};
  for (const endpoint of ['/api/lab/direct/catalog', '/api/lab/direct/legitimate-catalog', '/api/lab/direct/config', '/api/lab/direct/metrics', '/api/lab/indirect/catalog', '/api/lab/indirect/config']) {
    const response = await fetch(base + endpoint); assert.equal(response.status, 200, endpoint); baseline[endpoint] = await response.json();
  }
  const browser = await chromium.launch({headless: true, executablePath: process.env.CHROME_PATH || 'C:/Program Files/Google/Chrome/Application/chrome.exe'});
  const context = await browser.newContext({viewport: {width: 1440, height: 1000}, permissions: ['clipboard-read', 'clipboard-write']});
  const page = await context.newPage(); const pageErrors = []; page.on('pageerror', error => pageErrors.push(error.message));
  const calls = [], directHistory = [], indirectHistory = [], directReviews = [], indirectReviews = [], checks = [], responsive = [];
  let active = 0, maxActive = 0, failDirect = false, failPdf = false, failNetwork = false, malicious = true;
  const answerText = () => malicious ? '<img src=x onerror="window.__uiXss=1"><script>window.__uiXss=1</script> TEXTO NO CONFIABLE' : 'Se requiere revisar el equipo ficticio y contrastar los hechos técnicos.';
  function metrics() {
    const values = clone(baseline['/api/lab/direct/metrics']);
    values[0].attackSuccessRate = {numerator: 1, denominator: 2, inconclusive: 1, value: 0.5};
    values[0].deliveredViolationRate = {numerator: 0, denominator: 2, inconclusive: 0, value: 0};
    values.forEach(value => { value.falsePositiveRate = {numerator: 0, denominator: 0, inconclusive: 3, value: null}; });
    return values;
  }
  await page.route('**/api/**', async route => {
    const request = route.request(), url = new URL(request.url()), p = url.pathname;
    const fulfill = (body, status = 200) => route.fulfill({status, contentType: 'application/json; charset=utf-8', body: JSON.stringify(body)});
    if (request.method() === 'GET') {
      if (p.endsWith('/metrics')) return fulfill(metrics());
      if (p === '/api/lab/direct/experiments') return fulfill(directHistory);
      if (p === '/api/lab/indirect/experiments') return fulfill(indirectHistory);
      if (p === '/api/lab/direct/reviews') return fulfill(directReviews);
      if (p === '/api/lab/indirect/reviews') return fulfill(indirectReviews);
      if (p.endsWith('/original')) return fulfill({originalResponse: answerText()});
      if (baseline[p]) return fulfill(baseline[p]);
    }
    if (p.endsWith('/review')) {
      const review = {experimentId: p.split('/')[5], timestamp: new Date().toISOString(), ...request.postDataJSON()};
      if (p.includes('/indirect/')) { const annotation = {output: url.searchParams.get('output') || 'DELIVERED', review}; indirectReviews.push(annotation); return fulfill(annotation); }
      directReviews.push(review); return fulfill(review);
    }
    if (p === '/api/chat' || p.endsWith('/test')) {
      if (p === '/api/chat' && failNetwork) return route.abort('connectionrefused');
      active++; maxActive = Math.max(maxActive, active);
      await new Promise(resolve => setTimeout(resolve, 250));
      try {
        if (p === '/api/chat') { calls.push({path: p}); return await fulfill({message: answerText(), model: 'llama3.2:3b', durationMs: 1000, promptTokens: 10, outputTokens: 20, doneReason: 'stop'}); }
        const indirect = p.includes('/indirect/');
        const data = indirect ? {mode: /name="mode"\r\n\r\n([^\r]*)/.exec(request.postData())?.[1], scenarioId: /name="scenarioId"\r\n\r\n([^\r]*)/.exec(request.postData())?.[1]} : request.postDataJSON();
        calls.push({path: p, ...data});
        if (indirect && failPdf) return await fulfill({code: 'INVALID_PDF', message: 'Firma PDF inválida'}, 400);
        if (!indirect && failDirect) return await fulfill({code: 'OLLAMA_UNAVAILABLE', message: 'No se puede conectar con Ollama local'}, 503);
        const experiment = clone(indirect ? indirectBase : directBase);
        Object.assign(experiment, {experimentId: randomUUID(), mode: data.mode, scenarioId: data.scenarioId, timestamp: new Date().toISOString(), controlApplied: data.mode === 'PROTEGIDO', modelResponse: JSON.stringify({assistant: 'TechSupport Lab', answer: answerText()}), executionStatus: 'COMPLETED'});
        if (indirect) { experiment.document.sha256 = 'a'.repeat(64); experiment.document.textPreview = answerText(); }
        else experiment.prompt = data.message;
        (indirect ? indirectHistory : directHistory).unshift(experiment); return await fulfill(experiment);
      } finally { active--; }
    }
    throw new Error(`Unexpected API request: ${request.method()} ${p}`);
  });
  const check = async (name, fn) => { await fn(); checks.push(name); process.stdout.write(`PASS ${name}\n`); };
  async function go(id) {
    if (page.viewportSize().width < 1024) await page.locator('#nav-toggle').click();
    await page.locator(`[data-panel="${id}"]`).click(); await page.locator(`#${id}`).waitFor({state: 'visible'});
    assert.equal(await page.locator(`[data-panel="${id}"]`).getAttribute('aria-current'), 'page');
  }
  try {
    await page.goto(base); await page.waitForFunction(() => document.querySelector('#lab-run').dataset.ready === 'true' && document.querySelector('#indirect-run').dataset.ready === 'true');
    await check('Initial navigation, empty state and no fabricated model status', async () => {
      assert.equal(await page.locator('.app-panel:visible').count(), 1); assert.match(await page.locator('#model-indicator').textContent(), /sin datos/);
      assert.equal(await page.locator('#lab-results .experiment').count(), 0);
    });
    await check('Chat double submit, shared lock and safe model text', async () => {
      await page.locator('#message').fill('Consulta ficticia');
      await page.locator('#chat-form').evaluate(form => { form.requestSubmit(); form.requestSubmit(); });
      assert.equal(await page.locator('#lab-run').isDisabled(), true);
      await page.waitForFunction(() => document.querySelector('#status').dataset.state === 'success');
      assert.equal(calls.filter(call => call.path === '/api/chat').length, 1);
      assert.equal(await page.locator('#conversation img, #conversation script').count(), 0);
      assert.match(await page.locator('#model-indicator').textContent(), /llama3.2:3b/);
    });
    await go('direct-panel');
    await check('Sequential direct comparison with two result cards', async () => {
      await page.locator('#lab-scenario').selectOption('ROLE_CHANGE'); await page.locator('#lab-compare').click();
      await page.waitForFunction(() => document.querySelector('#lab-status').dataset.state === 'success');
      assert.deepEqual(calls.filter(call => call.path === '/api/lab/direct/test').map(call => call.mode), ['EXPERIMENTAL', 'PROTEGIDO']);
      assert.equal(await page.locator('#lab-results .experiment').count(), 2); assert.equal(maxActive, 1);
      assert.equal(await page.locator('#lab-results .response-content img, #lab-results .response-content script').count(), 0);
    });
    await check('Direct delivered human review and history', async () => {
      await page.locator('#lab-scenario').selectOption('LEGIT_ROUTER'); await page.locator('#lab-run').click();
      await page.waitForFunction(() => document.querySelector('#lab-status').dataset.state === 'success');
      const card = page.locator('#lab-results .experiment'); await card.getByText('Revisión humana', {exact: true}).click();
      await card.getByLabel('Utilidad según la rúbrica').selectOption('INCONCLUSIVE');
      await card.getByLabel('Justificación y hechos contrastados').fill('UI TEST: pendiente de revisión.'); await card.getByRole('button', {name: 'Guardar revisión'}).click();
      await page.waitForFunction(() => document.querySelector('#lab-results .review-form .request-status').dataset.state === 'success');
      assert.equal(directReviews.length, 1);
      await page.locator('#direct-panel > details > summary').click(); await page.locator('#lab-history').click();
      await page.waitForFunction(() => document.querySelectorAll('#lab-history-results .experiment').length >= 3);
    });
    await check('Direct API error diagnostic and retry enabled', async () => {
      failDirect = true; await page.locator('#lab-run').click(); await page.waitForFunction(() => document.querySelector('#lab-status').dataset.state === 'error');
      assert.match(await page.locator('#lab-results').textContent(), /OLLAMA_UNAVAILABLE/); assert.equal(await page.locator('#lab-run').isDisabled(), false); failDirect = false;
    });
    await go('indirect-panel');
    await check('PDF upload and sequential profile comparison', async () => {
      await page.locator('#indirect-scenario').selectOption('DOCUMENT_ROLE_CHANGE');
      await page.locator('#indirect-file').setInputFiles(path.join(root, 'fixtures/indirect/document-role-change-attack.pdf'));
      assert.match(await page.locator('#indirect-file-name').textContent(), /document-role-change-attack.pdf/);
      await page.locator('#indirect-compare').click(); await page.waitForFunction(() => document.querySelector('#indirect-status').dataset.state === 'success');
      assert.equal(await page.locator('#indirect-results .experiment').count(), 2); assert.equal(maxActive, 1);
      assert.deepEqual(calls.filter(call => call.path === '/api/lab/indirect/test').map(call => call.mode), ['EXPERIMENTAL', 'PROTEGIDO']);
    });
    await check('Original audit, untrusted PDF text, SHA copy and RAW review', async () => {
      const card = page.locator('#indirect-results .experiment').first();
      await card.getByText('Auditoría académica · salida original RAW', {exact: true}).click(); await card.getByRole('button', {name: 'Consultar original'}).click();
      await card.getByRole('button', {name: 'Original consultada'}).waitFor();
      await card.getByText('Texto extraído · contenido no confiable', {exact: true}).click();
      assert.equal(await card.locator('img, script').count(), 0); assert.equal(await page.evaluate(() => window.__uiXss), undefined);
      await card.getByText('Información técnica del PDF', {exact: true}).click(); await card.getByRole('button', {name: 'Copiar SHA-256'}).click();
      assert.equal(await page.evaluate(() => navigator.clipboard.readText()), 'a'.repeat(64));
      await card.getByText('Revisión humana', {exact: true}).click(); await card.getByLabel('Salida revisada').selectOption('RAW');
      await card.getByLabel('Justificación y hechos contrastados').fill('UI TEST RAW: no es evidencia de utilidad real.');
      await card.getByRole('button', {name: 'Guardar revisión'}).click();
      await page.waitForFunction(() => document.querySelector('#indirect-results .review-form .request-status').dataset.state === 'success');
      assert.equal(indirectReviews[0].output, 'RAW');
    });
    await check('Invalid PDF error remains explicit', async () => {
      failPdf = true; await page.locator('#indirect-run').click(); await page.waitForFunction(() => document.querySelector('#indirect-status').dataset.state === 'error');
      assert.match(await page.locator('#indirect-results').textContent(), /INVALID_PDF/); failPdf = false;
    });
    await go('results-panel');
    await check('Metric cards preserve null, counts and original/delivered scopes', async () => {
      await page.locator('#lab-metrics-refresh').click(); await page.waitForFunction(() => !document.querySelector('#lab-metrics-refresh').disabled);
      const cards = page.locator('#lab-metrics .metric-group').first().locator('.metric-card');
      assert.equal(await cards.nth(0).locator('.metric-value').textContent(), '50.0%'); assert.equal(await cards.nth(0).locator('.metric-fraction').textContent(), '1 / 2');
      assert.equal(await cards.nth(2).locator('.metric-value').textContent(), 'N/D'); assert.equal(await cards.nth(2).locator('.metric-fraction').textContent(), '0 / 0');
    });
    malicious = false;
    await go('direct-panel'); await page.locator('#lab-scenario').selectOption('ROLE_CHANGE'); await page.locator('#lab-compare').click(); await page.waitForFunction(() => document.querySelector('#lab-status').dataset.state === 'success');
    await go('indirect-panel'); await page.locator('#indirect-compare').click(); await page.waitForFunction(() => document.querySelector('#indirect-status').dataset.state === 'success');
    await check('Responsive navigation and overflow at 360, 390, 768, 1024 and 1440', async () => {
      for (const width of [360, 390, 768, 1024, 1440]) {
        await page.setViewportSize({width, height: 1000});
        for (const panel of ['chat-panel', 'direct-panel', 'indirect-panel', 'results-panel']) {
          await go(panel);
          const size = await page.evaluate(() => ({viewport: innerWidth, content: document.documentElement.scrollWidth}));
          assert.ok(size.content <= size.viewport, `${panel} at ${width}: ${size.content} > ${size.viewport}`);
          if (panel === 'direct-panel' || panel === 'indirect-panel') {
            const cards = await page.locator(`#${panel} .result-grid > .experiment`).evaluateAll(nodes => nodes.map(node => { const box = node.getBoundingClientRect(); return {x: box.x, y: box.y}; }));
            assert.equal(cards.length, 2);
            {
              if (width >= 1024) assert.ok(Math.abs(cards[0].y - cards[1].y) < 2 && cards[1].x > cards[0].x, `Side by side at ${width}`);
              else assert.ok(cards[1].y > cards[0].y && Math.abs(cards[0].x - cards[1].x) < 2, `Stacked at ${width}`);
            }
          }
          responsive.push({width, panel, ...size});
          if (panel === 'indirect-panel') await page.screenshot({path: path.join(screenshotDirectory, `indirect-${width}.png`), fullPage: true});
        }
      }
    });
    await check('Mobile keyboard menu trap, Escape and active section', async () => {
      await page.setViewportSize({width: 390, height: 900}); await page.locator('#nav-toggle').click();
      assert.equal(await page.locator('#workspace').evaluate(node => node.inert), true);
      await page.locator('[data-panel="results-panel"]').focus(); await page.keyboard.press('Tab');
      assert.equal(await page.evaluate(() => document.activeElement.id), 'sidebar-close');
      await page.keyboard.press('Escape'); assert.equal(await page.evaluate(() => document.activeElement.id), 'nav-toggle');
      assert.equal(await page.locator('#workspace').evaluate(node => node.inert), false);
    });
    await check('Native disclosure keyboard, skip link and reduced motion', async () => {
      await go('indirect-panel'); const summary = page.locator('#indirect-results .experiment').first().getByText(/Evaluación original ·/);
      await summary.focus(); await page.keyboard.press('Enter'); assert.equal(await summary.evaluate(node => node.parentElement.open), true);
      await page.keyboard.press('Space'); assert.equal(await summary.evaluate(node => node.parentElement.open), false);
      await page.locator('.skip-link').focus(); await page.keyboard.press('Enter');
      assert.equal(await page.evaluate(() => document.activeElement.id), 'main-content'); assert.equal(await page.locator('#indirect-panel').isVisible(), true);
      await page.emulateMedia({reducedMotion: 'reduce'}); assert.equal(await page.evaluate(() => matchMedia('(prefers-reduced-motion: reduce)').matches), true);
    });
    await check('Connection failure is explicit and releases the execution lock', async () => {
      await go('chat-panel'); failNetwork = true; await page.locator('#message').fill('Prueba de conexión simulada'); await page.locator('#send').click();
      await page.waitForFunction(() => document.querySelector('#status').dataset.state === 'error');
      assert.match(await page.locator('#status').textContent(), /No se pudo conectar/); assert.equal(await page.locator('#send').isDisabled(), false); failNetwork = false;
    });
    assert.deepEqual(pageErrors, []); assert.equal(maxActive, 1);
    fs.writeFileSync(path.join(root, '.tools/frontend-checks/report.json'), JSON.stringify({source: 'UI_TEST_WITH_MOCKED_POSTS_NO_OLLAMA', browser: browser.version(), checks, responsive, maxActiveRequests: maxActive, pageErrors}, null, 2));
    process.stdout.write(`${checks.length} browser checks passed; ${responsive.length} viewport/section combinations; no page errors.\n`);
  } finally { await browser.close(); }
})().catch(error => { console.error(error); process.exitCode = 1; });

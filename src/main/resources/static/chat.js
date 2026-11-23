(() => {
  'use strict';
  const ui = window.LabUI, form = ui.byId('chat-form'), input = ui.byId('message'), status = ui.byId('status'), conversation = ui.byId('conversation');
  function append(role, text, user = false) {
    ui.byId('chat-empty')?.remove(); const bubble = ui.el('article', undefined, conversation, `bubble${user ? ' user' : ''}`);
    ui.el('strong', role, bubble); ui.el('p', text, bubble); conversation.scrollTop = conversation.scrollHeight;
  }
  form.addEventListener('submit', async event => {
    event.preventDefault(); const message = input.value; if (!message.trim() || !form.reportValidity()) return;
    if (!ui.acquire('Chat · inferencia en curso')) { ui.status(status, 'Hay otra ejecución en curso en esta pestaña.', 'loading'); return; }
    form.setAttribute('aria-busy', 'true'); ui.status(status, 'Esperando respuesta del modelo local…', 'loading'); append('Tú', message, true);
    try {
      const data = await ui.request('/api/chat', {method: 'POST', headers: {'Content-Type': 'application/json'}, body: JSON.stringify({message})});
      append('Modelo', data.message); ui.model(data.model); if (input.value === message) input.value = '';
      ui.status(status, `${data.durationMs} ms · entrada ${data.promptTokens ?? 'N/D'} / salida ${data.outputTokens ?? 'N/D'} tokens${data.doneReason === 'length' ? ' · límite de generación alcanzado' : ''}`, 'success');
    } catch (error) { ui.status(status, error.message, 'error'); }
    finally { form.setAttribute('aria-busy', 'false'); ui.release(); }
  });
})();

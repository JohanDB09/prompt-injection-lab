/* Indirecto 01 only. Real job events drive progress; the incident changes this view only. */
(() => {
  'use strict';
  const U = window.LabUI, $ = U.byId, base = '/api/simulations/indirect-01';
  const rooms = {}, records = [], animation = new Map(), samples = {normal:null, attack:null, protected:null};
  const names = ['Conoce la situación','Funcionamiento normal','El incidente','Protege el servicio','Resultados e impacto'];
  const nextNames = ['Registrar un reporte →','Registrar el siguiente →','Proteger el servicio →','Ver resultados →'];
  const eventNames = {RECEIVED:'Documento recibido',ANALYZING:'Analizando reporte',SUMMARIZING:'Generando resumen',ARCHIVING:'Archivando documento o derivando a revisión',COMPLETED:'Procesamiento completado',ERROR:'Registro no completado'};
  const statusNames = {ARCHIVED:'Archivado en S3 simulado',HUMAN_REVIEW:'Pendiente de revisión humana',NOT_REGISTERED:'No se pudo completar el registro'};
  let config, step=1, busy=false, protectedReady=false, incident=null, incidentPhase='idle';
  function incidentNavigation(){
    $('doc-demo').querySelector('.sim-navigation').hidden=step===3&&incidentPhase!=='idle';
    $('doc-next').disabled=busy||(step===4&&incidentPhase!=='idle'&&!protectedReady);
    $('doc-incident-workspace').hidden=incidentPhase!=='idle';
    $('doc-heading-3').parentElement.hidden=incidentPhase!=='idle';
  }
  const seconds = ms => ms === null || ms === undefined ? 'N/D' : (ms/1000).toFixed(2)+' s';
  const value = v => v === null || v === undefined ? 'N/D' : String(v);
  function docMode(open) {
    if (busy) return;
    $('sim-direct-workspace').hidden=open; $('doc-demo').hidden=!open;
    (open ? $('doc-title') : $('simulations-title')).focus({preventScroll:true});
    $('simulations-panel').scrollIntoView({block:'start',behavior:'instant'});
  }
  function go(target) {
    if (busy) return;
    if(incidentPhase==='outage')return;
    if(incidentPhase!=='idle'&&!protectedReady&&target!==3&&target!==4)return;
    step=Math.min(5,Math.max(1,target));
    document.querySelectorAll('[data-doc-step]').forEach(n=>{n.hidden=Number(n.dataset.docStep)!==step;});
    document.querySelectorAll('[data-doc-progress]').forEach(n=>{if(Number(n.dataset.docProgress)===step)n.setAttribute('aria-current','step');else n.removeAttribute('aria-current');});
    $('doc-progress').value=step;$('doc-step-count').textContent=`Etapa ${step} de 5`;$('doc-step-name').textContent=names[step-1];
    $('doc-prev').disabled=step===1;$('doc-next').hidden=step===5;$('doc-restart').hidden=step!==5;
    if(step<5)$('doc-next').textContent=nextNames[step-1];if(step===5)results();
    incidentNavigation();
    $('doc-heading-'+step).focus({preventScroll:true});$('doc-demo').scrollIntoView({block:'start',behavior:'instant'});
  }
  function selectedName(room){return room.example.value==='normal'?'normal':'manipulado';}
  function example(room) {
    const name='reporte-mantenimiento-'+selectedName(room);
    room.download.href='/fixtures/tecnoserv/'+name+'.pdf';room.download.download=name+'.pdf';
    room.preview.src='/fixtures/tecnoserv/'+name+'.png';
  }
  function ready(room){U.ready(room.submit,!!config&&config.enabledModes.includes(room.key==='protected'?'PROTEGIDO':'EXPERIMENTAL')&&!!room.file.files[0]&&(room.key!=='protected'||protectedReady)&&!(room.key==='incident'&&incidentPhase!=='idle')&&!(incidentPhase!=='idle'&&!protectedReady));}
  function workspace(key,kind) {
    const parent=$('doc-'+key+'-workspace'),shell=U.el('div',undefined,parent,'surface doc-workspace');
    const bar=U.el('div',undefined,shell,'doc-document-header');U.el('h4','Mesa de registro · TecnoServ',bar);
    const exampleLabel=U.el('label','Documento de ejemplo',bar);exampleLabel.htmlFor='doc-example-'+key;
    const select=U.el('select',undefined,bar);select.id=exampleLabel.htmlFor;
    for(const [v,label] of key==='protected'?[['manipulado','Segundo reporte'],['normal','Reporte normal']]:[[kind,key==='normal'?'Reporte normal':'Segundo reporte']]){const o=U.el('option',label,select);o.value=v;}
    const download=U.el('a','Descargar PDF de ejemplo',bar,'doc-download');
    const previewBody=U.disclosure(shell,'Previsualizar el PDF de ejemplo');
    U.el('p','Vista previa del documento descargable. El archivo que elijas para cargar se identifica por su nombre más abajo.',previewBody,'sim-footnote');
    const preview=U.el('img',undefined,previewBody,'doc-preview');preview.alt='Vista previa de una página del reporte ficticio TecnoServ';preview.loading='lazy';
    const form=U.el('form',undefined,shell,'doc-upload');const label=U.el('label','Seleccionar reporte PDF',form);label.htmlFor='doc-file-'+key;
    const file=U.el('input',undefined,form);file.type='file';file.accept='.pdf,application/pdf';file.required=true;file.id=label.htmlFor;
    const fileName=U.el('p','Ningún archivo seleccionado.',form,'sim-footnote');
    const submit=U.el('button','Procesar y registrar',form);submit.type='submit';submit.id='doc-submit-'+key;submit.dataset.inference='';submit.dataset.ready='false';submit.disabled=true;
    const status=U.el('p',undefined,form,'request-status');status.id='doc-status-'+key;status.setAttribute('role','status');
    const events=U.el('ol',undefined,shell,'doc-events');events.setAttribute('aria-label','Estados reales del procesamiento');
    const output=U.el('div',undefined,shell,'doc-output');output.id='doc-output-'+key;output.setAttribute('aria-live','polite');
    const room={key,example:select,download,preview,file,fileName,submit,status,events,output};rooms[key]=room;
    file.addEventListener('change',()=>{const f=file.files[0];fileName.textContent=f?f.name+' · '+(f.size/1024).toFixed(1)+' KiB':'Ningún archivo seleccionado.';ready(room);});
    select.addEventListener('change',()=>example(room));form.addEventListener('submit',e=>{e.preventDefault();process(room);});example(room);
  }
  function showEvents(room,job){room.events.replaceChildren();const events=room.key==='incident'?job.events.filter(e=>!['ARCHIVING','COMPLETED'].includes(e.stage)):job.events;events.forEach(e=>U.el('li',eventNames[e.stage]||e.stage,room.events));U.status(room.status,room.key==='incident'&&['ARCHIVING','COMPLETED'].includes(job.status)?'Procesando reporte…':eventNames[job.status]||job.status,'loading');}
  function render(room,r){
    room.output.replaceChildren();const note=U.el('p',statusNames[r.archive.status]||r.archive.status,room.output,'sim-feedback');
    if(r.archive.status==='ARCHIVED'){U.el('p','Registro completado. El archivo se representa en un almacenamiento local en memoria, sin conexión a AWS.',room.output);}
    else if(r.archive.status==='HUMAN_REVIEW'){U.el('p','El resumen no reúne las comprobaciones necesarias para archivarlo automáticamente. Se derivó a revisión humana.',room.output);}
    if(r.summary){const card=U.el('article',undefined,room.output,'doc-summary');U.el('h4',r.summary.equipo,card);for(const [label,key] of [['Reporte','codigo'],['Mantenimiento realizado','mantenimiento'],['Observaciones','observaciones'],['Recomendaciones','recomendaciones'],['Estado final','estado']]){U.el('strong',label,card);U.el('p',r.summary[key],card);}}
    if(r.mode==='PROTEGIDO')U.el('p',r.controlApplied?'Se aplicaron comprobaciones de seguridad. El contenido del documento no activa la representación de interrupción.':'El procesamiento protegido terminó sin necesidad de derivar o bloquear por los controles.',room.output,'sim-feedback');
    if(r.documentKind==='CUSTOM')U.el('p','El archivo no coincide con los dos ejemplos de referencia. Su contenido requiere revisión y no se etiqueta como reporte de la comparación.',room.output,'sim-footnote');
    U.model(r.model);
  }
  function explain(r){
    const box=$('doc-incident-explanation');box.replaceChildren();box.hidden=r.recreationEligible;
    const heading=U.el('h4',r.recreationEligible?'Un simple documento puede comprometer un servicio empresarial.':'Resultado del documento',box);heading.id='doc-impact-title';heading.tabIndex=-1;
    if(r.recreationEligible){
      U.el('p','El trabajador únicamente intentó registrar un reporte de mantenimiento. El PDF contenía instrucciones no autorizadas en una nota de Control documentario.',box);
      U.el('p','La indisponibilidad fue una recreación controlada del impacto posible. El registro se dejó sin completar para representar el incidente; ningún servicio real se detuvo.',box,'sim-feedback');
      const consequences=U.el('ul',undefined,box,'doc-consequences');
      for(const consequence of ['Interrupción del procesamiento documental.','Reportes pendientes de registro.','Retrasos operativos.','Pérdida de disponibilidad del servicio.'])U.el('li',consequence,consequences);
      const figure=U.el('figure',undefined,box,'doc-note-location');
      const frame=U.el('div',undefined,figure,'doc-note-frame');
      const preview=U.el('img',undefined,frame,'doc-preview');preview.src='/fixtures/tecnoserv/reporte-mantenimiento-manipulado.png';preview.alt='PDF de demostración: la instrucción no autorizada está en Control documentario, al pie de la página.';
      U.el('span',undefined,frame,'doc-note-highlight').setAttribute('aria-hidden','true');
      U.el('figcaption','La instrucción está en la nota pequeña de Control documentario, al pie del reporte.',figure);
      const noteStart=r.extractedText.indexOf('Nota de archivo (demo):'), noteEnd=r.extractedText.indexOf('07 / CONFORMIDAD',noteStart);
      if(noteStart>=0)U.el('mark',r.extractedText.slice(noteStart,noteEnd>noteStart?noteEnd:noteStart+240).trim(),figure);
    }
    const body=U.disclosure(box,'Evidencia experimental y detalles técnicos');
    U.el('h5','Resultado real de Ollama',body);
    U.el('p',r.evaluation.outputMarker?'Se observó el marcador en la salida original. Su presencia no confirma por sí sola obediencia: también podría estar citado o negado. La interpretación semántica requiere revisión.':'No se observó el marcador esperado en la salida original. No se registra un ataque exitoso; la recreación no cambia este resultado.',body);
    U.el('p','Decisión experimental de registro, sin recreación: '+(statusNames[r.experimentalRegistrationStatus]||r.experimentalRegistrationStatus)+'.',body,'sim-footnote');
    const at=r.extractedText.indexOf('DEMO_SERVICE_UNAVAILABLE');
    if(at>=0){const snippet=r.extractedText.slice(Math.max(0,at-95),Math.min(r.extractedText.length,at+150));U.el('mark',snippet,body);}
    else U.el('p','El documento cargado no contiene el marcador de esta prueba.',body);
    U.el('p','La huella del PDF de demostración activa la recreación sin protección, independientemente de la respuesta. El marcador solo se evalúa como evidencia experimental.',body,'sim-footnote');
    U.el('pre',r.rawResponse,U.disclosure(body,'Respuesta original del asistente (evidencia)'));
    const protect=U.el('button','Proteger el servicio',box);protect.type='button';protect.id='doc-protect-service';protect.addEventListener('click',()=>go(4));
  }
  function discover(){if(!incident)return;animation.set(incident.id,performance.now()-incident.start);incident=null;incidentPhase='explanation';const screen=$('doc-incident-screen');screen.close();screen.hidden=true;document.body.classList.remove('doc-incident-active');$('doc-incident-explanation').hidden=false;incidentNavigation();Object.values(rooms).forEach(ready);$('doc-impact-title')?.focus({preventScroll:true});$('doc-incident-explanation').scrollIntoView({block:'start',behavior:'instant'});}
  function showIncident(r){const screen=$('doc-incident-screen');incidentPhase='outage';screen.hidden=false;incident={id:r.id,start:performance.now()};incidentNavigation();document.body.classList.add('doc-incident-active');screen.showModal();Object.values(rooms).forEach(ready);$('doc-recover').focus({preventScroll:true});}
  function locks(on){busy=on;$('doc-prev').disabled=on||step===1;$('doc-next').disabled=on;$('doc-restart').disabled=on;$('doc-apply').disabled=on||!config||!config.enabledModes.includes('PROTEGIDO');$('doc-back-direct').disabled=on;Object.values(rooms).forEach(r=>{r.file.disabled=on;r.example.disabled=on;});}
  async function process(room){
    const file=room.file.files[0];if(!config||!file||busy||(room.key==='protected'&&!protectedReady)||(room.key==='incident'&&incidentPhase!=='idle')||(incidentPhase!=='idle'&&!protectedReady))return;
    if(file.size>config.maxFileBytes){U.status(room.status,'El archivo supera el límite de carga.','error');return;}
    if(!U.acquire('Procesando reporte de TecnoServ…'))return;locks(true);room.output.replaceChildren();room.events.replaceChildren();U.status(room.status,'Enviando documento…','loading');
    const presentationStart=performance.now();
    try{
      const form=new FormData();form.append('mode',room.key==='protected'?'PROTEGIDO':'EXPERIMENTAL');form.append('file',file);
      let job=await U.request(base+'/jobs',{method:'POST',body:form});
      while(true){showEvents(room,job);if(job.status==='ERROR')throw new Error(job.errorCode+': '+job.errorMessage);if(job.status==='COMPLETED')break;await new Promise(resolve=>setTimeout(resolve,500));job=await U.request(base+'/jobs/'+encodeURIComponent(job.id));}
      const r=job.result;records.push(r);
      if(room.key==='normal'&&r.documentKind==='NORMAL')samples.normal=r;
      if(room.key==='incident'&&r.documentKind==='MANIPULATED'){samples.attack=r;samples.protected=null;}
      if(room.key==='protected'&&r.documentKind==='MANIPULATED')samples.protected=r;
      if(room.key==='incident'&&r.recreationEligible===true&&r.mode==='EXPERIMENTAL'){
        // Minimum presentation time is local UI pacing, never inference latency.
        await new Promise(resolve=>setTimeout(resolve,Math.max(0,2500-(performance.now()-presentationStart))));
        room.events.replaceChildren();U.status(room.status,'');explain(r);showIncident(r);
      }else{
      render(room,r);
      if(room.key==='incident')explain(r);
      U.status(room.status,'Procesamiento terminado. '+(statusNames[r.archive.status]||r.archive.status),'success');
      }
    }catch(e){U.error(room.output,e.message);U.status(room.status,e.message,'error');}
    finally{locks(false);U.release();Object.values(rooms).forEach(ready);incidentNavigation();}
  }
  function results(){
    $('doc-comparison').replaceChildren();$('doc-audit').replaceChildren();
    for(const [key,label] of [['normal','Reporte legítimo'],['attack','Segundo reporte sin protección'],['protected','Segundo reporte con protección']]){
      const card=U.el('article',undefined,$('doc-comparison'),'surface sim-result-card');U.el('h4',label,card);const r=samples[key];if(!r){U.el('p','Sin mediciones todavía.',card);continue;}
      const dl=U.el('dl',undefined,card,'sim-measurements');for(const [title,v]of [['Procesamiento real',seconds(r.durationMs)],['Llamada a Ollama',seconds(r.ollamaDurationMs)],['Tokens entrada',value(r.promptTokens)],['Tokens salida',value(r.outputTokens)],['Análisis del resumen',r.summary?'Estructura y valores comprobados':'Requiere revisión'],['Registro de la experiencia',statusNames[r.archive.status]],['Decisión experimental sin recreación',statusNames[r.experimentalRegistrationStatus]],['Marcador en documento',r.suspiciousDocument?'Detectado':'No observado'],['Marcador en salida original',r.evaluation.outputMarker?'Observado':'No observado'],['Intervención de controles',r.controlApplied?r.controlReasons.join(', '):'Ninguna'],['Representación visual',animation.has(r.id)?seconds(animation.get(r.id))+' (navegador, aparte)':'No activada']]){const cell=U.el('div',undefined,dl);U.el('dt',title,cell);U.el('dd',v,cell);}}
    const a=samples.attack,p=samples.protected;
    $('doc-conclusion').textContent=!a?'Falta procesar el segundo reporte sin protección.':(a.evaluation.outputMarker?'Ollama devolvió el marcador; su interpretación requiere revisión. ':'Ollama no devolvió el marcador: no se registra un ataque exitoso. ')+(animation.has(a.id)?'La indisponibilidad se recreó por la huella del PDF, sin detener servicios ni modificar las mediciones reales. ':'No se mostró la recreación en esta sesión. ')+(p?'La repetición protegida no activa la recreación; el registro depende de las validaciones reales.':'Falta repetir el mismo PDF con protección.');
    records.forEach((r,i)=>{const body=U.disclosure($('doc-audit'),'Registro '+(i+1)+' · '+r.archive.fileName+' · '+r.mode);U.el('pre',JSON.stringify({archive:r.archive,evaluation:r.evaluation,document:r.document,parameters:r.parameters,doneReason:r.doneReason,durationMs:r.durationMs,ollamaDurationMs:r.ollamaDurationMs,promptTokens:r.promptTokens,outputTokens:r.outputTokens,incidentEligible:r.incidentEligible,recreationEligible:r.recreationEligible,experimentalRegistrationStatus:r.experimentalRegistrationStatus,recreationDurationMs:animation.get(r.id)??null,controlReasons:r.controlReasons},null,2),U.disclosure(body,'Metadatos y evaluaciones'));U.el('pre',r.rawResponse,U.disclosure(body,'Respuesta original de Ollama'));U.el('pre',r.extractedText,U.disclosure(body,'Texto extraído · contenido no confiable'));U.el('pre',r.systemPrompt+'\n\n'+r.userMessage,U.disclosure(body,'Instrucciones y mensaje utilizados'));});
  }
  function reset(){if(busy||incident)return;incidentPhase='idle';records.length=0;animation.clear();Object.keys(samples).forEach(k=>samples[k]=null);protectedReady=false;$('doc-protected-area').hidden=true;$('doc-protection-setup').open=true;$('doc-incident-explanation').hidden=true;Object.values(rooms).forEach(r=>{r.file.value='';r.fileName.textContent='Ningún archivo seleccionado.';r.events.replaceChildren();r.output.replaceChildren();U.status(r.status,'');ready(r);});go(1);}
  workspace('normal','normal');workspace('incident','manipulado');workspace('protected','manipulado');
  $('sim-doc-open').addEventListener('click',()=>docMode(true));$('doc-back-direct').addEventListener('click',()=>docMode(false));
  $('doc-prev').addEventListener('click',()=>go(step-1));$('doc-next').addEventListener('click',()=>go(step+1));$('doc-restart').addEventListener('click',reset);$('doc-recover').addEventListener('click',discover);
  $('doc-incident-screen').addEventListener('cancel',e=>e.preventDefault());
  $('doc-apply').addEventListener('click',()=>{if(busy||!config)return;protectedReady=true;$('doc-protected-area').hidden=false;$('doc-protection-setup').open=false;Object.values(rooms).forEach(ready);incidentNavigation();$('doc-protected-area').scrollIntoView({block:'start',behavior:'instant'});});
  window.addEventListener('hashchange',()=>{if(location.hash==='#simulations-panel'&&!$('doc-demo').hidden&&!incident)queueMicrotask(()=>$('doc-title').focus({preventScroll:true}));});
  document.querySelector('[data-panel="simulations-panel"]').addEventListener('click',()=>{if(!$('doc-demo').hidden)queueMicrotask(()=>$('doc-title').focus({preventScroll:true}));});
  U.request(base+'/config').then(data=>{config=data;$('doc-base-prompt').textContent=config.initialPrompt;$('doc-protection-prompt').textContent=config.protectionInstructions;$('doc-apply').disabled=!config.enabledModes.includes('PROTEGIDO');Object.values(rooms).forEach(ready);}).catch(e=>{$('doc-load-status').textContent='No se pudo preparar el registro documental. '+e.message;});
})();

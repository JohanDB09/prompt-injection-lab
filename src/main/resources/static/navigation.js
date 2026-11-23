(() => {
  'use strict';
  const sidebar = document.getElementById('sidebar'), workspace = document.getElementById('workspace');
  const toggle = document.getElementById('nav-toggle'), close = document.getElementById('sidebar-close'), backdrop = document.getElementById('nav-backdrop');
  const mobile = matchMedia('(max-width: 1023px)'); const links = [...sidebar.querySelectorAll('[data-panel]')];
  function setMenu(open, restoreFocus = false) {
    open = open && mobile.matches; document.body.dataset.navOpen = String(open);
    toggle.setAttribute('aria-expanded', String(open)); backdrop.hidden = !open; workspace.inert = open;
    if (open) { sidebar.setAttribute('role', 'dialog'); sidebar.setAttribute('aria-modal', 'true'); links.find(link => link.hasAttribute('aria-current'))?.focus(); }
    else { sidebar.removeAttribute('role'); sidebar.removeAttribute('aria-modal'); if (restoreFocus && mobile.matches) toggle.focus(); }
  }
  function activate(focus = false) {
    const requested = location.hash.slice(1); const current = links.find(link => link.dataset.panel === requested) || links[0];
    for (const link of links) {
      const active = link === current; document.getElementById(link.dataset.panel).hidden = !active;
      if (active) link.setAttribute('aria-current', 'page'); else link.removeAttribute('aria-current');
    }
    setMenu(false); if (focus) document.querySelector(`#${current.dataset.panel} h2`).focus({preventScroll: true});
  }
  toggle.addEventListener('click', () => setMenu(document.body.dataset.navOpen !== 'true'));
  close.addEventListener('click', () => setMenu(false, true)); backdrop.addEventListener('click', () => setMenu(false, true));
  links.forEach(link => link.addEventListener('click', () => { if (location.hash === link.hash) activate(true); }));
  window.addEventListener('hashchange', () => activate(true)); mobile.addEventListener('change', () => setMenu(false));
  document.querySelector('.skip-link').addEventListener('click', event => { event.preventDefault(); document.getElementById('main-content').focus(); });
  document.addEventListener('keydown', event => {
    if (document.body.dataset.navOpen !== 'true') return;
    if (event.key === 'Escape') { event.preventDefault(); setMenu(false, true); }
    if (event.key === 'Tab') {
      const nodes = [close, ...links]; const first = nodes[0], last = nodes[nodes.length - 1];
      if (event.shiftKey && document.activeElement === first) { event.preventDefault(); last.focus(); }
      else if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first.focus(); }
    }
  });
  activate();
})();

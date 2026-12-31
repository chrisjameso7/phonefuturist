/** One native scroll track for the shared category bar. */
export function enhanceNavigation(signal: AbortSignal) {
  const track = document.querySelector<HTMLElement>('.nr-section-track');
  const prev = document.querySelector<HTMLButtonElement>('.nr-section-prev');
  const next = document.querySelector<HTMLButtonElement>('.nr-section-next');
  if (!track || !prev || !next) return;

  enhanceSectionFinder(signal);
  enhanceMenu(signal);

  // Read dimensions on resize, including when an arrow appears.
  let overflow = false, end = 0;
  const update = () => {
    const x = track.scrollLeft;
    const hideBack = !overflow || x <= 1;
    const atEnd = x >= end - 1;
    if (prev.hidden !== hideBack) prev.hidden = hideBack;
    if (next.disabled !== atEnd) next.disabled = atEnd;
  };
  const measure = () => {
    const { clientWidth, scrollWidth } = track;
    end = scrollWidth - clientWidth;
    overflow = end > prev.offsetWidth + next.offsetWidth + 1;
    next.hidden = !overflow;
    update();
  };

  const current = track.querySelector<HTMLElement>('[aria-current]');
  const revealCurrent = () => {
    if (signal.aborted) return;
    measure();
    if (!current || next.hidden) return;
    const row = track.getBoundingClientRect();
    const tab = current.getBoundingClientRect();
    if (tab.left < row.left || tab.right > row.right) {
      track.scrollBy({ left: tab.left - row.left, behavior: 'instant' });
      update();
    }
  };

  prev.addEventListener('click', () => {
    // The first page is wider because its back arrow is hidden. Return to Top
    // in one tap instead of snapping one tab short when the arrow appears.
    if (track.scrollLeft <= track.clientWidth + prev.offsetWidth) track.scrollTo({ left: 0 });
    else track.scrollBy({ left: -track.clientWidth * .8 });
  }, { signal });
  next.addEventListener('click', () => track.scrollBy({ left: track.clientWidth * .8 }), { signal });
  track.addEventListener('scroll', update, { passive: true, signal });
  // Arrow visibility changes the track width. Only recenter on a real bar resize.
  const observer = new ResizeObserver(revealCurrent);
  observer.observe(track.parentElement!);
  const size = new ResizeObserver(measure);
  size.observe(track);
  signal.addEventListener('abort', () => { size.disconnect(); observer.disconnect(); }, { once: true });
  document.fonts.ready.then(revealCurrent);

  // Keep real links and native page loads. Carry only the previous tab index
  // across the navigation so the new page can animate using its own layout.
  const tabs = Array.from(track.querySelectorAll('a'));
  const key = 'pf:section-slide';
  const reduce = matchMedia('(prefers-reduced-motion: reduce)');
  try {
    const pending = sessionStorage.getItem(key);
    sessionStorage.removeItem(key);
    if (pending && current && !reduce.matches) {
      const [from, to, at] = pending.split(':').map(Number);
      const previous = tabs[from];
      if (previous && tabs[to] === current && Date.now() - at < 5000) {
        revealCurrent();
        const start = previous.getBoundingClientRect();
        const end = current.getBoundingClientRect();
        const row = track.getBoundingClientRect();
        if (start.right > row.left && start.left < row.right && end.width) {
          const offset = (start.left + start.right - end.left - end.right) / 2;
          const style = getComputedStyle(current, '::before');
          const inset = parseFloat(style.left) || 0;
          const scale = (start.width - 2 * inset) / (end.width - 2 * inset);
          current.animate([
            { transform: `translateX(${offset}px) scaleX(${scale})` },
            { transform: 'none' },
          ], {
            duration: parseFloat(style.getPropertyValue('--motion-menu')),
            easing: style.getPropertyValue('--nr-spring'),
            pseudoElement: '::before',
          });
        }
      }
    }
  } catch { /* Storage and animations are optional. */ }

  const from = tabs.findIndex(tab => tab === current);
  if (from < 0) return;
  tabs.forEach((tab, to) => tab.addEventListener('click', event => {
    if (event.defaultPrevented || event.button || event.ctrlKey || event.metaKey ||
        event.shiftKey || event.altKey || tab.origin !== location.origin || from === to || reduce.matches) return;
    try {
      sessionStorage.setItem(key, `${from}:${to}:${Date.now()}`);
    } catch { /* Navigation works with storage disabled. */ }
  }, { signal }));
}

function enhanceSectionFinder(signal: AbortSignal) {
  const toggle = document.querySelector<HTMLButtonElement>('.nr-find');
  const panel = document.querySelector<HTMLElement>('#nr-finder');
  const input = panel?.querySelector('input');
  const empty = panel?.querySelector('[role="status"]');
  if (!toggle || !panel || !input || !(empty instanceof HTMLElement)) return;

  const links = Array.from(panel.querySelectorAll('a'));
  const filter = () => {
    const query = input.value.trim().toLowerCase();
    for (const link of links) link.hidden = !link.text.toLowerCase().includes(query);
    empty.hidden = links.some(link => !link.hidden);
  };
  const open = (show: boolean) => {
    panel.hidden = !show;
    toggle.setAttribute('aria-expanded', String(show));
    if (show) {
      input.value = '';
      filter();
      input.focus({ preventScroll: true });
    }
  };

  const close = () => open(false);
  window.addEventListener('pagehide', close, { signal });
  signal.addEventListener('abort', close, { once: true });
  toggle.hidden = false;
  toggle.addEventListener('click', () => open(!!panel.hidden), { signal });
  input.addEventListener('input', filter, { signal });
  input.addEventListener('keydown', event => {
    if (event.key === 'Enter' && !event.isComposing) {
      event.preventDefault();
      links.find(link => !link.hidden)?.click();
    }
  }, { signal });
  document.addEventListener('keydown', event => {
    if (!panel.hidden && event.key === 'Escape') {
      event.preventDefault();
      open(false);
      toggle.focus({ preventScroll: true });
    }
  }, { signal });
  const dismiss = (event: Event) => {
    if (panel.hidden || !(event.target instanceof Node)) return;
    if (!panel.contains(event.target) && !toggle.contains(event.target)) open(false);
  };
  document.addEventListener('pointerdown', dismiss, { signal });
  document.addEventListener('focusin', dismiss, { signal });
  panel.addEventListener('click', event => {
    if (event.target instanceof Element && event.target.closest('a')) open(false);
  }, { signal });
}

function enhanceMenu(signal: AbortSignal) {
  const menu = document.querySelector<HTMLDialogElement>('#mobile-menu');
  const opener = document.querySelector<HTMLButtonElement>('[commandfor="mobile-menu"][command="show-modal"]');
  if (!menu || !opener) return;
  const sync = () => opener.setAttribute('aria-expanded', String(menu.open));
  const close = () => {
    if (menu.open) menu.close();
    sync();
  };
  // showModal owns inertness, Escape and focus restoration. Wrap Tab at
  // the checked appearance radio so focus never leaves for browser chrome.
  menu.addEventListener('toggle', sync, { signal });
  menu.addEventListener('close', () => {
    sync();
    if (!menu.open && document.activeElement === document.body) opener.focus({ preventScroll: true });
  }, { signal });
  menu.addEventListener('keydown', event => {
    if (event.key !== 'Tab') return;
    const first = menu.querySelector('button');
    const last = menu.querySelector<HTMLInputElement>('input:checked');
    if (!first || !last) return;
    if (event.shiftKey ? event.target === first : event.target === last) {
      event.preventDefault();
      (event.shiftKey ? last : first).focus();
    }
  }, { signal });
  if (!('commandForElement' in HTMLButtonElement.prototype)) {
    opener.addEventListener('click', () => {
      if (!menu.open) menu.showModal();
      sync();
    }, { signal });
    menu.querySelector('[command="close"]')?.addEventListener('click', close, { signal });
  }
  menu.addEventListener('click', ({ target }) => {
    if (target === menu || (target instanceof Element && target.closest('a'))) close();
  }, { signal });
  window.addEventListener('pagehide', close, { signal });
  signal.addEventListener('abort', close, { once: true });
  sync();
}

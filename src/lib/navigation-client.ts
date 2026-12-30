/** One native scroll track for the shared category bar. */
export function enhanceNavigation() {
  const track = document.querySelector<HTMLElement>('.nr-section-track');
  const prev = document.querySelector<HTMLButtonElement>('.nr-section-prev');
  const next = document.querySelector<HTMLButtonElement>('.nr-section-next');
  if (!track || !prev || !next) return;

  enhanceSectionFinder();

  const update = () => {
    // Measure the available row with both arrow slots returned to it.
    // Batch layout reads before toggling arrow visibility.
    const { clientWidth, scrollWidth, scrollLeft } = track;
    const available = clientWidth + prev.offsetWidth + next.offsetWidth;
    const overflow = scrollWidth > available + 1;
    prev.hidden = !overflow || scrollLeft <= 1;
    next.hidden = !overflow;
    next.disabled = scrollWidth - clientWidth - scrollLeft <= 1;
  };

  const current = track.querySelector<HTMLElement>('[aria-current]');
  const revealCurrent = () => {
    update();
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
  });
  next.addEventListener('click', () => track.scrollBy({ left: track.clientWidth * .8 }));
  track.addEventListener('scroll', update, { passive: true });
  // Arrow visibility changes the track width. Only recenter on a real bar resize.
  const observer = new ResizeObserver(revealCurrent);
  observer.observe(track.parentElement!);
  new ResizeObserver(update).observe(track);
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
          const inset = parseFloat(getComputedStyle(current, '::before').left) || 0;
          const scale = (start.width - 2 * inset) / (end.width - 2 * inset);
          current.animate([
            { transform: `translateX(${offset}px) scaleX(${scale})` },
            { transform: 'none' },
          ], { duration: 310, easing: 'cubic-bezier(.2,.88,.22,1)', pseudoElement: '::before' });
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
  }));
}

function enhanceSectionFinder() {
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

  toggle.hidden = false;
  toggle.addEventListener('click', () => open(!!panel.hidden));
  input.addEventListener('input', filter);
  input.addEventListener('keydown', event => {
    if (event.key === 'Enter' && !event.isComposing) {
      event.preventDefault();
      links.find(link => !link.hidden)?.click();
    }
  });
  document.addEventListener('keydown', event => {
    if (!panel.hidden && event.key === 'Escape') {
      event.preventDefault();
      open(false);
      toggle.focus({ preventScroll: true });
    }
  });
  const dismiss = (event: Event) => {
    if (panel.hidden || !(event.target instanceof Node)) return;
    if (!panel.contains(event.target) && !toggle.contains(event.target)) open(false);
  };
  document.addEventListener('pointerdown', dismiss);
  document.addEventListener('focusin', dismiss);
  panel.addEventListener('click', event => {
    if (event.target instanceof Element && event.target.closest('a')) open(false);
  });
}

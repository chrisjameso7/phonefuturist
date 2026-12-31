import { matchingStories, type SearchPage } from './article-search';

/** One native scroll track for the shared category bar. */
export function enhanceNavigation(signal: AbortSignal) {
  const track = document.querySelector<HTMLElement>('.nr-section-track');
  const prev = document.querySelector<HTMLButtonElement>('.nr-section-prev');
  const next = document.querySelector<HTMLButtonElement>('.nr-section-next');
  if (!track || !prev || !next) return;

  enhanceFinder(signal);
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

function enhanceFinder(signal: AbortSignal) {
  const toggle = document.querySelector<HTMLButtonElement>('.nr-find');
  const panel = document.querySelector<HTMLElement>('#nr-finder');
  const input = panel?.querySelector('input');
  const status = panel?.querySelector<HTMLElement>('[role="status"]');
  const results = panel?.querySelector<HTMLElement>('.nr-matches');
  const more = panel?.querySelector<HTMLButtonElement>('.nr-more-stories');
  if (!toggle || !panel || !input || !status || !results || !more) return;

  const sections = Array.from(panel.querySelectorAll<HTMLAnchorElement>('.nr-results a'));
  const stories = new Map<string, SearchPage['stories'][number]>();
  const batch = 6;
  let next: number | null = 0, limit = batch, revision = 0, timer = 0;
  let pending: Promise<void> | undefined;
  let request: AbortController | undefined;
  let submitted = false;

  // A single in-flight public page can serve successive keystrokes. Only
  // the latest query may update the panel or follow a submitted result.
  const load = (offset: number) => {
    if (pending) return pending;
    const controller = request = new AbortController();
    pending = fetch('/api/article-index.json?offset=' + offset, {
      signal: controller.signal, credentials: 'omit',
    }).then(async response => {
      if (!response.ok) throw new Error('Article index unavailable');
      const page: SearchPage = await response.json();
      if (controller.signal.aborted) return;
      for (const story of page.stories) stories.set(story.path, story);
      next = page.next;
    }).finally(() => {
      if (request === controller) pending = undefined;
    });
    return pending;
  };

  const follow = () => {
    const section = sections.find(link => !link.hidden);
    const target = section ?? results.querySelector('a');
    if (target) target.click();
    else submitted = true;
  };

  const search = async (query: string, id: number) => {
    let matches = matchingStories(stories.values(), query);
    let failed = false;
    // Bound work for a rare term. Offer explicit continuation when there
    // are older pages, even if the first three have no matches.
    for (let i = 0; i < 3 && next !== null && matches.length < limit; i++) {
      try {
        await load(next);
      } catch {
        failed = true;
      }
      if (id !== revision) return;
      if (failed) break;
      matches = matchingStories(stories.values(), query);
      if (submitted && matches.length) break;
    }
    const visible = matches.slice(0, limit);
    results.replaceChildren(...visible.map(story => {
      const link = document.createElement('a');
      link.href = story.path;
      link.textContent = story.title;
      return link;
    }));
    more.hidden = !failed && matches.length <= limit && next === null;
    more.textContent = failed ? 'Retry search' : matches.length > limit ? 'Show more articles' : 'Search older articles';
    status.textContent = failed ? 'Couldn’t load all articles.'
      : visible.length ? (visible.length === 1 ? '1 article' : visible.length + ' articles')
      : next !== null ? 'No matches in recent articles.'
      : sections.some(link => !link.hidden) ? 'No matching articles.' : 'No matching articles or sections.';
    if (submitted && visible.length && document.activeElement === input) follow();
    submitted = false;
  };

  const filter = (expand = false) => {
    const id = ++revision;
    clearTimeout(timer);
    submitted = false;
    const query = input.value.trim().toLowerCase();
    for (const link of sections) link.hidden = !link.text.toLowerCase().includes(query);
    if (!expand) {
      limit = batch;
      results.replaceChildren();
      panel.scrollTop = 0;
    } else limit += batch;
    more.hidden = true;
    status.textContent = '';
    if (!query) return;
    if (query.length < 2 || !/[\p{L}\p{N}]/u.test(query)) {
      status.textContent = 'Enter at least two letters or numbers to search articles.';
      return;
    }
    status.textContent = 'Searching articles…';
    timer = window.setTimeout(() => void search(query, id), expand ? 0 : 150);
  };

  const open = (show: boolean) => {
    panel.hidden = !show;
    toggle.setAttribute('aria-expanded', String(show));
    if (show) {
      input.value = '';
      filter();
      input.focus({ preventScroll: true });
    } else {
      revision++;
      clearTimeout(timer);
      request?.abort();
      pending = undefined;
    }
  };

  const close = () => open(false);
  window.addEventListener('pagehide', close, { signal });
  signal.addEventListener('abort', close, { once: true });
  toggle.hidden = false;
  toggle.addEventListener('click', () => open(!!panel.hidden), { signal });
  more.addEventListener('click', () => filter(true), { signal });
  input.addEventListener('input', () => filter(), { signal });
  input.addEventListener('keydown', event => {
    if (event.key === 'Enter' && !event.isComposing) {
      event.preventDefault();
      follow();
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

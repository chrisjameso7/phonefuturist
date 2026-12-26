/** One native scroll track for the shared category bar. */
export function enhanceNavigation() {
  const track = document.querySelector<HTMLElement>('.nr-section-track');
  const prev = document.querySelector<HTMLButtonElement>('.nr-section-prev');
  const next = document.querySelector<HTMLButtonElement>('.nr-section-next');
  if (!track || !prev || !next) return;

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
}

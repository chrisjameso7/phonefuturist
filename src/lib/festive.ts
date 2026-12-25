/** The Christmas lights go up on 1 December and come down after 6 January, every year (UTC). */
export function isFestive(now = new Date()) {
  const month = now.getUTCMonth(), day = now.getUTCDate();
  return month === 11 || (month === 0 && day <= 6);
}

export function festiveGreeting(now = new Date()) {
  const month = now.getUTCMonth(), day = now.getUTCDate();
  if (month === 11 && day < 27) return 'Merry Christmas from the Futurist family.';
  if (month === 11 || (month === 0 && day <= 6)) return 'Happy New Year from the Futurist family.';
  return null;
}

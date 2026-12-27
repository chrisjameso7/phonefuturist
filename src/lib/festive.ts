export function festiveGreeting(now = new Date()) {
  const month = now.getUTCMonth(), day = now.getUTCDate();
  if (month === 11 && day < 27) return 'Merry Christmas from the Futurist family.';
  if (month === 11 || (month === 0 && day <= 6)) return 'Happy New Year from the Futurist family.';
  return null;
}

/** One look for every email PhoneFuturist sends. Tables and inline styles only: mail apps ignore the rest. */
export const EMAIL_ORIGIN = 'https://phonefuturist.com';
export const EMAIL_LEGAL = ['© 2026 PhoneFuturist. All rights reserved.', 'A Lumiere publication.'];
export const EMAIL_COLORS = { ink: '#0E0F11', body: '#33363D', muted: '#4B4F58', line: '#E4E5E9', blue: '#075BCF', page: '#FFFFFF' };
const { ink, body, muted, line, blue, page } = EMAIL_COLORS;
const FONT = "font-family:'Breeze Sans','Helvetica Neue',Helvetica,Arial,sans-serif;";

export const escapeEmail = (text: string) => text.replace(/[&<>"']/g, char => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[char]!));
export const emailText = (text: string) => `<p style="margin:0 0 16px;color:${body};${FONT}font-size:16px;line-height:1.6;overflow-wrap:anywhere;">${escapeEmail(text).replaceAll('\n', '<br>')}</p>`;
export const emailHeading = (text: string, level: 1 | 2 = 2) => `<h${level} style="margin:0 0 12px;color:${ink};${FONT}font-size:${level === 1 ? 28 : 21}px;line-height:1.25;font-weight:bold;letter-spacing:-0.4px;overflow-wrap:anywhere;">${escapeEmail(text)}</h${level}>`;
export const emailLabel = (text: string, ground = page, color = muted) => `<p style="margin:0 0 12px;line-height:1.5;"><span style="display:inline-block;padding:${ground === page ? '0' : '3px 7px'};background-color:${ground};color:${color};${FONT}font-size:12px;font-weight:bold;">${escapeEmail(text)}</span></p>`;
/** `href` must already be escaped or a mail-service placeholder. */
export const emailLink = (href: string, text: string) => `<a href="${href}" style="color:${blue};${FONT}font-size:16px;line-height:1.6;text-decoration:underline;">${escapeEmail(text)}</a>`;
export const emailButton = (href: string, text: string) => `<table role="presentation" cellspacing="0" cellpadding="0" border="0" style="margin:8px 0 20px;"><tr><td bgcolor="${blue}" style="background-color:${blue};"><a href="${href}" style="display:inline-block;padding:14px 24px;color:#FFFFFF;${FONT}font-size:16px;line-height:1.2;font-weight:bold;text-decoration:none;">${escapeEmail(text)}</a></td></tr></table>`;
export const emailBlock = (content: string) => `<tr><td bgcolor="${page}" style="padding:28px 24px;border-bottom:1px solid ${line};background-color:${page};">${content}</td></tr>`;

/** `blocks` is a run of emailBlock rows; `footer` is trusted HTML shown above the copyright. */
export function emailLayout({ title, preview, blocks, footer = '' }: { title: string; preview: string; blocks: string; footer?: string }) {
  return `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="color-scheme" content="light"><title>${escapeEmail(title)}</title></head>` +
    `<body bgcolor="${page}" style="margin:0;padding:0;background-color:${page};color:${ink};"><div style="display:none;max-height:0;overflow:hidden;mso-hide:all;">${escapeEmail(preview)}</div>` +
    `<table role="presentation" width="100%" cellspacing="0" cellpadding="0" border="0" bgcolor="${page}" style="width:100%;background-color:${page};"><tr><td align="center" style="padding:20px 0;">` +
    `<table role="presentation" width="600" cellspacing="0" cellpadding="0" border="0" bgcolor="${page}" style="width:100%;max-width:600px;background-color:${page};table-layout:fixed;">` +
    `<tr><td style="padding:16px 24px 18px;border-bottom:3px solid ${ink};"><a href="${EMAIL_ORIGIN}" style="color:${ink};text-decoration:none;"><img src="${EMAIL_ORIGIN}/assets/phonefuturist-mark-email.png" alt="PhoneFuturist logo" width="64" height="29" style="display:inline-block;vertical-align:middle;border:0;margin:0 8px 0 0;"><span style="vertical-align:middle;color:${ink};${FONT}font-size:24px;line-height:1.2;font-weight:bold;letter-spacing:-0.8px;">PhoneFuturist</span></a></td></tr>` +
    blocks +
    `<tr><td style="padding:24px;color:${muted};${FONT}font-size:13px;line-height:1.6;">${footer}<p style="margin:0;">${EMAIL_LEGAL.join('<br>')}</p></td></tr>` +
    '</table></td></tr></table></body></html>';
}
export const emailFooterLine = (html: string) => `<p style="margin:0 0 10px;">${html}</p>`;

/** Sign-up and password emails. Supabase sends these, so they're pasted there from supabase/templates. */
export const AUTH_EMAILS = {
  confirmation: { subject: 'Confirm your PhoneFuturist account', heading: 'Confirm your email', text: 'Tap the button to finish creating your PhoneFuturist account.', button: 'Confirm email' },
  recovery: { subject: 'Reset your PhoneFuturist password', heading: 'Reset your password', text: 'Tap the button to choose a new password for your PhoneFuturist account.', button: 'Choose a new password' },
} as const;
export function authEmail(kind: keyof typeof AUTH_EMAILS) {
  const email = AUTH_EMAILS[kind];
  return emailLayout({
    title: email.subject, preview: email.text,
    blocks: emailBlock(emailHeading(email.heading, 1) + emailText(email.text) + emailButton('{{ .ConfirmationURL }}', email.button) +
      `<p style="margin:0;color:${muted};${FONT}font-size:14px;line-height:1.6;">Didn’t ask for this? You can ignore this email.</p>`),
  }) + '\n';
}

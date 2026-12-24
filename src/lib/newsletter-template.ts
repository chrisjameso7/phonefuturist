import { articleConfidence, type PublishedArticle } from './editorial';
import { EMAIL_COLORS, EMAIL_LEGAL, emailBlock, emailFooterLine, emailHeading, emailLabel, emailLayout, emailLink, emailText, escapeEmail } from './email-layout';
export const NEWSLETTER_ORIGIN = 'https://phonefuturist.com';
export const NEWSLETTER_UNSUBSCRIBE = '{{{RESEND_UNSUBSCRIBE_URL}}}';
export const NEWSLETTER_TEST_ADDRESS = 'jamesadebajo7@gmail.com';
export type NewsletterStory = { title: string; summary: string; url: string; status: 'confirmed' | 'reported' | 'rumor' | null; category: string };
export type NewsletterIssue = { stories: NewsletterStory[]; previewText: string; lab?: { title: string; summary: string; url: string }; note?: string };
function absoluteUrl(value: string) {
 const url = new URL(value, NEWSLETTER_ORIGIN);
 if (url.protocol !== 'https:' || url.origin !== NEWSLETTER_ORIGIN || url.username || url.password) throw new Error('Use a public PhoneFuturist HTTPS URL.');
 return url.href;
}
export function newsletterStory(article: PublishedArticle): NewsletterStory {
 if (article.withdrawn) throw new Error('Withdrawn articles cannot appear in a newsletter.');
 return { title: article.title, summary: article.summary, url: absoluteUrl(article.canonical_path), status: articleConfidence(article), category: article.section };
}
export function renderNewsletter(issue: NewsletterIssue): { html: string; text: string } {
 // The site's confidence labels, in the same colours.
 const labels: Record<string,[string,string,string]> = { confirmed: ['✓ Confirmed','#DFF5E6','#14532D'], reported: ['● Reported','#E6EEFF','#1E3A8A'], rumor: ['◌ Rumor','#FFF1D6','#7A4A00'] };
 const stories = issue.stories.map(story => {
  const label = story.status && Object.hasOwn(labels,story.status) ? emailLabel(...labels[story.status]) : '';
  return emailBlock(label + emailHeading(story.title) + emailText(story.summary) + emailLink(escapeEmail(absoluteUrl(story.url)),'Read the story'));
 }).join('');
 const lab = issue.lab ? emailBlock(emailLabel('Try a lab') + emailHeading(issue.lab.title) + emailText(issue.lab.summary) + emailLink(escapeEmail(absoluteUrl(issue.lab.url)),'Open the lab')) : '';
 const note = issue.note ? emailBlock(emailHeading('A note from us') + emailText(issue.note)) : '';
 const quiet = `style="color:${EMAIL_COLORS.muted};text-decoration:underline;"`;
 const html = emailLayout({ title: 'PhoneFuturist newsletter', preview: issue.previewText, blocks: stories + lab + note,
  footer: emailFooterLine('You get this because you signed up for the PhoneFuturist newsletter.') + emailFooterLine('Got a tip or a correction? Reply to this email.') +
   emailFooterLine(`<a href="${NEWSLETTER_UNSUBSCRIBE}" ${quiet}>Unsubscribe</a> · <a href="${NEWSLETTER_ORIGIN}/privacy" ${quiet}>Privacy</a>`) });
 const text = ['PhoneFuturist','Technology, examined.','',issue.previewText,'',...issue.stories.flatMap(story=>[...(story.status ? [story.status.toUpperCase()] : []),story.title,story.summary,'Read the story: '+absoluteUrl(story.url),'']),...(issue.lab?['Try a lab',issue.lab.title,issue.lab.summary,absoluteUrl(issue.lab.url),'']:[]),...(issue.note?['A note from us',issue.note,'']:[]),'PhoneFuturist · Technology, examined.','You get this because you signed up for the PhoneFuturist newsletter.','Got a tip or a correction? Reply to this email.','Unsubscribe: '+NEWSLETTER_UNSUBSCRIBE,'Privacy: '+NEWSLETTER_ORIGIN+'/privacy',...EMAIL_LEGAL].join('\n');
 return { html, text };
}

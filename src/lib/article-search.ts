import type { PublishedArticle } from './editorial';

export const pageSize = 30;

type PublicStory = Pick<PublishedArticle, 'title' | 'summary' | 'canonical_path' | 'withdrawn'>;

// Only expose public listing metadata. Advance by the unfiltered page length
// so a withdrawal never hides the next page of results.
export function searchPage(articles: PublicStory[], offset: number) {
  const stories = articles.flatMap(({ withdrawn, title, summary, canonical_path: path }) =>
    !withdrawn && /^\/(news|reports|analysis|leaks)\/[a-z0-9-]+$/.test(path)
      ? [{ title, summary, path }]
      : []);
  return { stories, next: articles.length === pageSize ? offset + pageSize : null };
}

export type SearchPage = ReturnType<typeof searchPage>;
type Story = SearchPage['stories'][number];

function normalize(value: string) {
  return value.normalize('NFKC').toLowerCase().replace(/[^\p{L}\p{M}\p{N}]+/gu, ' ').trim();
}

// Keep publication order within each group. A headline match outranks
// an incidental mention in a more recent story's summary.
export function matchingStories(stories: Iterable<Story>, query: string) {
  const text = normalize(query);
  if (!text) return [];
  const words = text.split(' ');
  const headlines: Story[] = [], mentions: Story[] = [];
  for (const story of stories) {
    const title = normalize(story.title);
    if (words.every(word => title.includes(word))) headlines.push(story);
    else {
      const full = title + ' ' + normalize(story.summary || '');
      if (words.every(word => full.includes(word))) mentions.push(story);
    }
  }
  return headlines.concat(mentions);
}

import { describe, expect, it } from 'vitest';
import { matchingStories, pageSize, searchPage } from '../src/lib/article-search';

const phone = {
  canonical_path: '/news/galaxy-camera', title: 'Samsung Galaxy S28 Ultra',
  summary: 'A 200MP camera', withdrawn: false,
};
const screen = {
  ...phone, canonical_path: '/reports/display', title: 'OLED production starts',
  summary: 'Samsung Display supplies the panel',
};

describe('public article search', () => {
  it('ranks title matches before mentions, regardless of case', () => {
    const { stories } = searchPage([screen, phone], 0);
    expect(matchingStories(stories, '  sAmSuNg  ').map(item => item.title)).toEqual([phone.title, screen.title]);
  });

  it('matches terms across the headline and summary, including model numbers', () => {
    const { stories } = searchPage([screen, phone], 0);
    expect(matchingStories(stories, '200mp  Galaxy-S28')).toEqual([stories[1]]);
    expect(matchingStories(stories, 'Samsung Pixel')).toEqual([]);
    expect(matchingStories(stories, '   ')).toEqual([]);
  });

  it('only offers public article links and never sends the article body', () => {
    const privateFields = { ...phone, blocks: ['Full text'], sources: ['Example'] };
    const { stories, next } = searchPage([
      privateFields, { ...screen, withdrawn: true }, { ...phone, canonical_path: '//example.org' },
    ], 0);
    expect(stories).toEqual([{ title: phone.title, summary: phone.summary, path: phone.canonical_path }]);
    expect(next).toBeNull();
  });

  it('keeps older pages reachable after a full page of withdrawn stories', () => {
    const first = searchPage(Array(pageSize).fill({ ...phone, withdrawn: true }), 0);
    expect(first).toEqual({ stories: [], next: 30 });
    const older = searchPage([phone], first.next!);
    expect(matchingStories(older.stories, 'Samsung')).toHaveLength(1);
    expect(older.next).toBeNull();
  });
});

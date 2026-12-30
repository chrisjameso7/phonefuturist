import {describe,it,expect} from 'vitest';
import {activeNavigation,activePublicationNavigation} from '../src/lib/navigation';

describe('shared navigation route state',()=>{
 it.each([
  ['/', 'home'],
  ['/articles?section=news&offset=30','news'],
  ['/articles?section=reports','reports'],
  ['/news/a-long-article','news'],
  ['/analysis/a-long-article','analysis'],
  ['/interactive-leaks/simulate','lab'],
  ['/interactive-leaks/foldables','lab'],
  ['/interactive-leaks/','lab'],
  ['/articles','newsroom'],
  ['/articles?section=unknown',undefined],
  ['/interactive-leaks-other',undefined],
 ])('selects only the appropriate section for %s',(path,expected)=>{
  expect(activeNavigation(new URL(path,'https://phonefuturist.example'))).toBe(expected);
 });
});
describe('publication category bar and menu destinations', () => {
  it.each([
    ['/', 'home'],
    ['/articles', 'newsroom'],
    ['/articles?section=leaks', 'leaks'],
    ['/news/story', 'news'],
    ['/articles?section=analysis&offset=30', 'analysis'],
    ['/reports/story', 'reports'],
    ['/articles?section=unknown', undefined],
    ['/labs/leaderboard', 'lab'],
    ['/interactive-leaks/', 'interactive'],
    ['/interactive-leaks/simulate', 'interactive'],
    ['/newsletter/confirm', 'newsletter'],
  ])('selects the shared destination for %s', (path, expected) => {
    expect(activePublicationNavigation(new URL(path, 'https://phonefuturist.example'))).toBe(expected);
  });
});

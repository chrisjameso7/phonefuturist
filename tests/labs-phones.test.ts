import { describe, expect, it, vi } from 'vitest';
vi.mock('../src/lib/supabase', () => ({ settings: vi.fn(), serverClient: vi.fn() }));
import { buildPhones, isPublic, mentions, similarPhones, type Boards } from '../src/lib/labs/phones';

const bench = (device_label: string, overall: number, runs: number, chip = 'Helio G85', model_code = 'X') =>
  ({ device_label, overall, runs, chip, model_code, single_core: overall, multi_core: overall * 2, gpu: null, memory: 900, storage: null });
const boards: Boards = [
  { form: 'phone', test: 'bench', rows: [
    bench('Samsung Galaxy S25', 3000, 5, 'Snapdragon 8 Elite', 'SM-S931B'),
    bench('Samsung Galaxy A06', 800, 4, 'Helio G85', 'SM-A065F'),
    bench('Samsung Galaxy A06', 700, 1, 'Helio G85', 'SM-A065M'),
    bench('Xiaomi Redmi 12C', 780, 3),
    bench('Tecno Spark 20', 900, 2),
  ] },
  { form: 'phone', test: 'camera', rows: [{ device_label: 'Samsung Galaxy A06', score_a: 650, score_b: 600, runs: 1, chip: 'Helio G85', model_code: 'SM-A065F' }] },
];
const phones = buildPhones(boards);
const get = (slug: string) => phones.find(p => p.slug === slug)!;

describe('phone pages', () => {
  it('joins tests and regional variants into one page', () => {
    const a06 = get('samsung-galaxy-a06');
    expect(a06.models).toEqual(['SM-A065F', 'SM-A065M']);
    expect(a06.scores.bench).toMatchObject({ score: 800, runs: 4, rank: 2, of: 3 });
    expect(a06.scores.bench!.details).toEqual([['Single-core', 800], ['Multi-core', 1600], ['Memory', 900]]);
    expect(a06.scores.camera).toMatchObject({ score: 650, rank: null, of: 0 });
  });
  it('hides phones with too few runs and leaves them out of the ranking', () => {
    expect(isPublic(get('tecno-spark-20'))).toBe(false);
    expect(isPublic(get('samsung-galaxy-a06'))).toBe(true);
  });
  it('compares with the same chip first and never with hidden phones', () => {
    expect(similarPhones(get('samsung-galaxy-a06'), phones).map(p => p.slug)).toEqual(['xiaomi-redmi-12c', 'samsung-galaxy-s25']);
  });
  it('links stories about the exact model only', () => {
    expect(mentions('Samsung’s Galaxy S25 is here', 'Samsung Galaxy S25')).toBe(true);
    expect(mentions('Galaxy S25 Ultra review', 'Samsung Galaxy S25')).toBe(false);
    expect(mentions('Galaxy S25+ review', 'Samsung Galaxy S25')).toBe(false);
    expect(mentions('Up to 15 hours of battery', 'Xiaomi 15')).toBe(false);
    expect(mentions('The Xiaomi 15, tested', 'Xiaomi 15')).toBe(true);
  });
});

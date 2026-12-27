import { describe, expect, it } from 'vitest';
import { joint, joints, labsFinish, lockPhase, pose, progress, stops, type Joint } from '../src/components/home/choreography';
import { bufferSize, deadline, heroProfile, heroQuality, resolutionController, scrollFrameGuard } from '../src/components/home/quality';

describe('homepage graphics budget', () => {
  it('keeps the poster on severely constrained hardware', () => {
    expect(heroQuality(2, 8, 16384, false)).toBe('low');
    expect(heroQuality(8, 2, 16384, true)).toBe('low');
    expect(heroQuality(8, 8, 2048, false)).toBe('low');
  });

  it('keeps scroll animation within a smaller budget at the old cutoffs', () => {
    expect(heroQuality(4, 8, 16384, false)).toBe('lite');
    expect(heroQuality(8, 4, 16384, true)).toBe('mobileLite');
    expect(heroQuality(8, 8, 4096, false)).toBe('lite');
    expect(heroQuality(4, undefined, 8192, true)).toBe('mobileLite');
    expect(heroProfile('lite')).toEqual({ fps: 24, pixelRatio: 1, textureSize: 512, bevel: 1 });
  });

  it('keeps fast phones on mobile and slower phones at 30 fps', () => {
    expect(heroQuality(16, 16, 32768, true, 8)).toBe('mobile');
    expect(heroQuality(8, 8, 16384, true, 16.7)).toBe('mobile');
    expect(heroQuality(8, undefined, 16384, true)).toBe('mobile');
    expect(heroQuality(8, 8, 16384, true, 27)).toBe('mobileLite');
    expect(heroQuality(8, 8, 16384, true, 60)).toBe('low');
    expect(heroProfile('mobile')).toEqual({ fps: 60, pixelRatio: 1.25, textureSize: 512, bevel: 1 });
    expect(heroProfile('mobileLite')).toMatchObject({ fps: 30, pixelRatio: 1, textureSize: 512 });
  });

  it('keeps medium desktops on the economy path', () => {
    expect(heroQuality(8, 8, 8192, false)).toBe('medium');
    expect(heroQuality(6, 8, 16384, false)).toBe('medium');
  });

  it('does not require a memory hint on a capable desktop', () => {
    expect(heroQuality(8, undefined, 16384, false)).toBe('high');
  });

  it('does not require floating point render targets for the desktop atlas', () => {
    expect(heroQuality(8, 8, 16384, false, 16)).toBe('high');
  });

  it('downgrades slow probes, even on nominally powerful hardware', () => {
    expect(heroQuality(12, 8, 16384, false, 27)).toBe('medium');
    expect(heroQuality(12, 8, 16384, false, 42)).toBe('lite');
    expect(heroQuality(12, 8, 16384, false, 60)).toBe('low');
  });

  it.each([60, 90, 120, 144])('paces the economy loop at 24 frames per second on %i Hz', hz => {
    let next = 0, count = 0;
    for (let i = 0; i < hz * 10; i++) {
      const now = 1000 * i / hz;
      if (now + .5 < next) continue;
      next = deadline(now, next, 1000 / 24);
      count++;
    }
    expect(count).toBe(240);
    expect(deadline(30000, next, 1000 / 24)).toBeCloseTo(30000 + 1000 / 24);
  });

  it('limits 4K to capable desktops and preserves aspect ratio', () => {
    expect(bufferSize('high', 1920, 1080, 2, 1, false)).toEqual([3840, 2160]);
    expect(bufferSize('high', 4096, 2160, 2, 1, false)).toEqual([3840, 2025]);
    expect(bufferSize('high', 1920, 1080, 2, .75, false)).toEqual([2880, 1620]);
    expect(bufferSize('medium', 1920, 1080, 2, 1, false)[0]).toBeLessThan(1500);
    expect(bufferSize('high', 1920, 1080, 2, 1, true)[0]).toBeLessThan(2100);
    expect(bufferSize('lite', 360, 760, 3, 1, true)).toEqual([360, 760]);
  });

  it('caps phones, wide touch tablets and narrow desktop windows regardless of native DPR', () => {
    expect(bufferSize('mobile', 412, 880, 3, 1, true)).toEqual([515, 1100]);
    expect(bufferSize('mobileLite', 412, 880, 3, 1, true)).toEqual([412, 880]);
    expect(bufferSize('high', 800, 800, 3, 1, false)).toEqual([1000, 1000]);
    expect(bufferSize('high', 1023, 720, 3, 1, false)[0]).toBeLessThanOrEqual(1023 * 1.25);
    expect(bufferSize('high', 1024, 720, 3, 1, false)).toEqual([2048, 1440]);
    expect(bufferSize('high', 1024, 720, 3, 1, true)).toEqual([1280, 900]);
  });

  it('checks average active frame time over a second and keeps checking after the hero', () => {
    const guard = scrollFrameGuard();
    for (let i = 0; i < 50; i++) expect(guard(20)).toBe(false);
    for (let i = 0; i < 39; i++) expect(guard(25)).toBe(false);
    expect(guard(25)).toBe(true);
    expect(guard(0)).toBe(false);
    expect(guard(90)).toBe(false);
    for (let i = 0; i < 57; i++) expect(guard(16)).toBe(false);
  });

  it.each([60, 90, 120])('paces mobile fallback at 30 fps on %i Hz screens', hz => {
    let next = 0, count = 0;
    for (let i = 0; i < hz; i++) {
      const now = 1000 * i / hz;
      if (now + .5 < next) continue;
      next = deadline(now, next, 1000 / heroProfile('mobileLite').fps);
      count++;
    }
    expect(count).toBe(30);
  });

  it('reduces resolution gradually, with hysteresis on recovery', () => {
    const adjust = resolutionController();
    for (let i = 0; i < 11; i++) expect(adjust(33)).toBe(1);
    expect(adjust(33)).toBeCloseTo(.9);
    for (let i = 0; i < 149; i++) expect(adjust(16)).toBeCloseTo(.9);
    expect(adjust(16)).toBe(1);
    for (let i = 0; i < 90; i++) adjust(50);
    expect(adjust(50)).toBe(.5);
  });

  it('caps resolution, geometry and frame rate by tier', () => {
    expect(heroProfile('low')).toEqual({ fps: 0, pixelRatio: 1, textureSize: 0, bevel: 0 });
    expect(heroProfile('medium')).toMatchObject({ fps: 24, pixelRatio: 1.25 });
    expect(heroProfile('high')).toMatchObject({ fps: 60, pixelRatio: 2, textureSize: 2048 });
  });
});

describe('homepage scroll sequence', () => {
  it.each([[640, 126], [844, 126], [1024, 132], [1080, 146]])(
    'powers on before the Labs panel covers the phone at viewport height %i', (height, header) => {
      const windowHeight = height * 2.18;
      const labsTop = 1200 + windowHeight + 36;
      const { middle, slot, end, finish } = labsFinish(labsTop, height, header);
      const s = stops(180, 1200 + windowHeight / 2 - middle, finish, end, windowHeight);
      expect(s.finish).toBeCloseTo(finish);
      expect(s.finish - s.reveal).toBeGreaterThanOrEqual((s.finish - s.assembly) / 3 - .001);
      expect(pose(progress(s.finish, s))).toMatchObject({ solid: 1, turn: 1, power: 1 });
      expect(labsTop - s.finish).toBeGreaterThan(middle + slot / 2);
      expect(middle - slot / 2).toBeGreaterThan(header);
      expect(labsTop - s.end).toBeCloseTo(middle);
    },
  );

  it('releases while the hero is visible even on long feeds', () => {
    const anchors = stops(180, 2400, 5400, 6000);
    expect(anchors.release).toBeLessThan(90);
    expect(progress(anchors.release, anchors)).toBeCloseTo(.12);
    expect(progress(anchors.escape, anchors)).toBeCloseTo(.28);
    expect(progress(2400, anchors)).toBeCloseTo(.55);
    expect(progress(5400, anchors)).toBeCloseTo(.95);
  });

  it.each([1, 240, 1800, 8000])('clamps rubber-band overscroll and reverses across a %ipx feed', end => {
    const anchors = stops(350, 500, 1400, end);
    const samples = [-100, 0, anchors.release, anchors.escape, anchors.assembly, anchors.finish, end, end + 100];
    const values = samples.map(y => progress(y, anchors));
    expect(values).toEqual([...values].sort((a, b) => a - b));
    expect(values[0]).toBe(0);
    expect(values.at(-1)).toBe(1);
    const forward = values.map(pose);
    expect(samples.reverse().map(y => pose(progress(y, anchors)))).toEqual(forward.reverse());
  });

  it('keeps the grid, exploded stack and rear reveal inside the assembly opening', () => {
    const s = stops(180, 2000, 5200, 6000, 1400);
    expect(s.approach).toBeGreaterThan(1300);
    expect(s.reveal).toBeLessThan(2700);
    expect(progress(s.approach, s)).toBeCloseTo(.32);
    expect(progress(s.reveal, s)).toBeCloseTo(.8);
    expect(pose(.32)).toMatchObject({ separation: 1, layers: 1, dock: 0 });
    expect(pose(.55)).toMatchObject({ spread: 1, dock: 1, solid: 0 });
    expect(pose(.80)).toMatchObject({ spread: 0, solid: 1 });
  });

  it('can scrub back through each intermediate optical and assembly pose', () => {
    const s = stops(160, 720, 1450, 1700, 1300);
    const samples = Array.from({ length: 171 }, (_, i) => progress(i * 10, s));
    expect(samples).toEqual([...samples].sort((a, b) => a - b));
    const forward = samples.map(pose);
    for (const shot of forward) {
      expect(Object.values(shot).every(value => value >= 0 && value <= 1.008)).toBe(true);
    }
    expect(samples.reverse().map(pose)).toEqual(forward.reverse());
  });

  it('seats each layer in order and highlights contact in both directions', () => {
    let previous = 0;
    for (const name of Object.keys(joints) as Joint[]) {
      const [start, end] = joints[name];
      const contact = start + .82 * (end - start);
      expect(contact).toBeGreaterThan(previous);
      expect(joint(start, start, end)).toBe(0);
      expect(joint(contact, start, end)).toBeGreaterThan(1);
      expect(joint(end, start, end)).toBeCloseTo(1);
      expect(lockPhase(start, name)).toBe(0);
      expect(lockPhase(contact, name)).toBeGreaterThan(0);
      expect(lockPhase(contact, name)).toBeLessThan(1);
      expect(lockPhase(.81, name)).toBe(1);
      previous = contact;
    }
  });

  it('docks the chip, closes the back and turns the display on last', () => {
    expect(pose(.12)).toMatchObject({ escape: 0, layers: 0, separation: 0 });
    expect(pose(.31)).toMatchObject({ escape: 1, layers: 1, separation: 1 });
    expect(pose(.53)).toMatchObject({ dock: 1, layers: 0, solid: 0 });
    expect(pose(.80)).toMatchObject({ solid: 1, turn: 0, power: 0 });
    expect(pose(.95)).toMatchObject({ turn: 1, power: 1 });
  });
});

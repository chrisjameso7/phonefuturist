import { expect, it } from 'vitest';
import { sheet, tiles } from '../src/components/home/handsetLayout';

it('packs disjoint studio tiles with the handset, lens and display datums aligned', () => {
  const drawings = Object.values(tiles);
  for (const [index, [x,y,w,h]] of drawings.entries()) {
    expect(x >= 0 && y >= 0 && x+w <= sheet && y+h <= sheet).toBe(true);
    for (const [u,v,width,height] of drawings.slice(index+1)) {
      expect(x+w <= u || y+h <= v || u+width <= x || v+height <= y).toBe(true);
    }
  }
  expect(tiles.camera.slice(2)).toEqual(tiles.optics.slice(2));
  expect(tiles.oled.slice(2)).toEqual(tiles.front.slice(2));
  expect(tiles.frame.slice(2)).toEqual(tiles.back.slice(2));
});

import { describe, expect, it, vi } from 'vitest';
import { BufferGeometry, FrontSide, Mesh, ShaderMaterial } from 'three';
import { mm, sheet, soc, tiles } from '../src/components/home/handsetLayout';
import { phone } from '../src/components/home/phone';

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

describe.each([true, false])('studio phone (high detail = %s)', high => {
  const model = phone({} as HTMLImageElement, high);
  const panel = (name: string) => model.body.getObjectByName(name) as Mesh<BufferGeometry, ShaderMaterial>;
  const sample = (progress: number) => {
    model.assemble(progress);
    model.body.updateMatrixWorld(true);
    const state: unknown[] = [];
    model.body.traverseVisible(o => {
      if (o instanceof Mesh) state.push([o.name, o.matrixWorld.toArray(),
        o.material.uniforms?.gain.value, o.material.uniforms?.alpha.value]);
    });
    return state;
  };

  it('uses one atlas with a single draw per beveled panel and no shadow casters', () => {
    const atlas = panel('frame').material.uniforms.atlas.value;
    const panels = model.body.children.filter(o => o instanceof Mesh && o.material instanceof ShaderMaterial);
    expect(panels).toHaveLength(Object.keys(tiles).length);
    for (const quad of panels) {
      expect(quad.castShadow || quad.receiveShadow).toBe(false);
      const { geometry, material } = quad as Mesh<BufferGeometry, ShaderMaterial>;
      expect(geometry.index?.count).toBeGreaterThanOrEqual(6);
      expect(geometry.groups).toHaveLength(0);
      expect(material.side).toBe(FrontSide);
      expect(material.uniforms.atlas.value).toBe(atlas);
      expect(material.depthWrite).toBe(false);
    }
  });

  it('keeps a bounded number of draws with all edges and alignment guides', () => {
    let peak = 0;
    for (let i = 0; i <= 1000; i++) {
      model.assemble(i / 1000);
      let count = 0;
      model.body.traverseVisible(object => { if (object !== model.body) count++; });
      peak = Math.max(peak, count);
    }
    expect(peak).toBeLessThanOrEqual(15);
    expect(peak).toBeGreaterThanOrEqual(11);
    sample(.55);
    for (const name of ['frame','back','battery','oled','optics']) {
      const geometry = panel(name).geometry;
      geometry.computeBoundingBox();
      expect(geometry.boundingBox!.min.z).toBeLessThan(0);
    }
  });

  it('registers four package layers on the socket and slides the camera covers onto the sensors', () => {
    sample(.32);
    const dies = ['pins', 'substrate', 'interposer', 'die'].map(panel);
    expect(dies).toHaveLength(4);
    expect(new Set(dies.map(o => o.position.z)).size).toBe(4);
    expect(panel('frame').visible).toBe(false);
    sample(.414);
    for (const die of dies) {
      expect(die.position.x).toBeCloseTo(soc.x * mm);
      expect(die.position.y).toBeCloseTo(-soc.z * mm);
      expect(die.position.z).toBeCloseTo(0);
    }
    sample(.55);
    expect(panel('oled').position.z).toBeLessThan(panel('frame').position.z);
    expect(panel('frame').position.z).toBeLessThan(panel('battery').position.z);
    expect(panel('back').position.z).toBeGreaterThan(panel('coil').position.z);
    sample(.605);
    expect(panel('optics').position.x).toEqual(panel('camera').position.x);
    expect(panel('optics').position.y).toEqual(panel('camera').position.y);
    expect(panel('optics').position.z - panel('camera').position.z).toBeCloseTo(.06);
    expect(panel('ports').position.z).toBeCloseTo(-.02);
  });

  it('hides enclosed planes, then powers on the infinity mark', () => {
    sample(.8);
    expect(panel('back').visible).toBe(true);
    expect(panel('optics').visible).toBe(true);
    expect(panel('optics').position.z).toBeCloseTo(panel('back').position.z);
    expect(panel('front').visible).toBe(false);
    expect(panel('battery').visible).toBe(false);
    sample(.88);
    expect(panel('optics').visible).toBe(false);
    expect(panel('front').visible).toBe(true);
    expect(panel('mark').visible).toBe(false);
    expect(panel('front').material.uniforms.gain.value).toBeLessThan(.3);
    expect(sample(1)).toHaveLength(3);
    expect(panel('mark').visible).toBe(true);
    expect(panel('front').material.uniforms.gain.value).toBeCloseTo(1);
  });

  it('retraces every layer and contact highlight on reverse scroll', () => {
    const points = Array.from({ length: 101 }, (_, i) => i / 100);
    const forward = points.map(sample);
    expect(points.reverse().map(sample)).toEqual(forward.reverse());
    expect(model.body.visible).toBe(false);
  });

  it('releases the shared atlas on teardown', () => {
    const dispose = vi.fn();
    panel('frame').material.uniforms.atlas.value.addEventListener('dispose', dispose);
    model.dispose();
    expect(dispose).toHaveBeenCalledOnce();
  });
});

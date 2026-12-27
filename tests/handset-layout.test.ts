import { describe, expect, it } from 'vitest';
import { Box3, InstancedMesh, Raycaster, Vector3 } from 'three';
import { pose } from '../src/components/home/choreography';
import { cameras, mm, shell, soc } from '../src/components/home/handsetLayout';
import { phone } from '../src/components/home/phone';

// Exercise the assembled meshes themselves, without a renderer or browser.
describe.each([true, false])('flagship layout (high detail = %s)', high => {
  const model = phone(high, {} as HTMLImageElement, null, 1);
  const part = (name: string) => model.body.getObjectByName(name)!;
  const update = (p: number) => {
    model.assemble(pose(p));
    model.body.updateMatrixWorld(true);
  };
  const bounds = (name: string) => new Box3().setFromObject(part(name))
    .applyMatrix4(model.body.matrixWorld.clone().invert());
  const rearRay = (x: number, z: number) => new Raycaster(
    model.body.localToWorld(new Vector3(x, 20, z)), new Vector3(0, -1, 0));
  update(1);

  it('holds the reported body, glass, camera height and screen ratio', () => {
    const rear = bounds('rear'), glass = bounds('display');
    expect(bounds('right rail').max.x - bounds('left rail').min.x).toBeCloseTo(73.77);
    expect(bounds('midframe').max.z - bounds('midframe').min.z).toBeCloseTo(154.06);
    expect(rear.max.y).toBeLessThan(shell.island);
    expect(rear.min.y + .68).toBeCloseTo(shell.depth);
    expect(bounds('covers').max.y).toBeCloseTo(shell.island);
    expect(glass.getSize(new Vector3()).z).toBeCloseTo(152.36);
    expect(glass.getSize(new Vector3()).x).toBeCloseTo(72.18);
    const active = bounds('OLED').getSize(new Vector3());
    expect(active.z / active.x).toBeCloseTo(19.5/9);
    expect(Math.hypot(active.x, active.z)/25.4).toBeCloseTo(6.48);
  });

  it('reserves the cell bay, ribbon channels and wireless stack', () => {
    const battery = bounds('battery'), coil = bounds('wireless');
    const size = battery.getSize(new Vector3());
    const fraction = size.x * size.z / (69 * 149);
    expect(fraction).toBeGreaterThan(.4);
    expect(fraction).toBeLessThan(.5);
    expect(bounds('board').max.z).toBeLessThan(battery.min.z);
    expect(battery.max.z).toBeLessThan(bounds('daughterboard').min.z);
    // Probe the straight wall at the battery, excluding the curved corner returns.
    const rail = new Raycaster(model.body.localToWorld(new Vector3(0, 4, 10)), new Vector3(1,0,0));
    expect(rail.intersectObject(part('right rail'))[0].distance / mm - battery.max.x).toBeGreaterThan(3);
    expect(battery.max.y).toBeLessThan(bounds('ferrite').min.y);
    expect(coil.max.y).toBeLessThan(bounds('rear').min.y);
  });

  it('clears the stepped board, rear bores and thermal interface', () => {
    for (const lens of cameras) {
      for (let i = 0; i < 16; i++) {
        const ray = rearRay(lens.x + Math.cos(i*Math.PI/8)*lens.r, lens.z + Math.sin(i*Math.PI/8)*lens.r);
        expect(ray.intersectObject(part('rear'))).toHaveLength(0);
        expect(ray.intersectObject(part('board'))).toHaveLength(0);
      }
    }
    for (let x = -3; x <= 19; x++) {
      expect(rearRay(x, -44.5).intersectObject(part('board'))).toHaveLength(0);
    }
    const hit = rearRay(soc.x, soc.z).intersectObject(part('board'))[0];
    expect(20 - hit.distance / mm).toBeCloseTo(soc.base);
    expect(bounds('spreader').min.y).toBeCloseTo(soc.base + soc.height);
    expect(bounds('vapor chamber').max.y).toBeLessThan(bounds('carrier').min.y);
  });

  it('restores hidden internals and reverses both instanced screw slots', () => {
    const slots = part('fasteners').children[1] as InstancedMesh;
    expect(slots.isInstancedMesh).toBe(true);
    expect(slots.count).toBe(2);
    update(.78);
    const turning = slots.instanceMatrix.array.slice();
    update(.95);
    expect(slots.instanceMatrix.array).not.toEqual(turning);
    if (!high) expect(part('board').visible).toBe(false);
    update(.78);
    expect(slots.instanceMatrix.array).toEqual(turning);
    update(.60);
    for (const name of ['board', 'battery', 'optics', 'bracket', 'spreader']) {
      expect(part(name).visible, name).toBe(true);
    }
    expect(part('fasteners').visible).toBe(false);
    update(1);
  });

  it('reverses moving assemblies and cleans up all instance buffers', () => {
    const sample = () => {
      const matrices: number[][] = [];
      model.body.traverseVisible(o => matrices.push(o.matrixWorld.toArray()));
      return matrices;
    };
    const settled = sample();
    update(.603);
    const forward = sample();
    update(.94);
    update(.603);
    expect(sample()).toEqual(forward);
    update(1);
    expect(sample()).toEqual(settled);
    const buffers = new Set<InstancedMesh>();
    model.body.traverse(o => {
      if (o instanceof InstancedMesh) {
        buffers.add(o);
        o.addEventListener('dispose', () => buffers.delete(o));
      }
    });
    expect(buffers.size).toBeGreaterThan(0);
    model.dispose();
    expect(buffers.size).toBe(0);
  });
});

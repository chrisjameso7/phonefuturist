import * as THREE from 'three';
import { RoundedBoxGeometry } from 'three/addons/geometries/RoundedBoxGeometry.js';
import { ramp, type Pose } from './choreography';

// X is handset width, Z runs from the camera end to the charging port.
// +Y faces the rear glass. All layers share one registration and one turntable.
export function phone(high: boolean, mark: HTMLImageElement, grain: THREE.Texture | null) {
  const body = new THREE.Group();
  const group = () => {
    const layer = new THREE.Group();
    body.add(layer);
    return layer;
  };
  const pcb = group(), cell = group(), lenses = group(), frame = group(), front = group(), back = group();
  const finish = (color: number, metalness = .2, roughness = .4) =>
    new THREE.MeshStandardMaterial({ color, metalness: high ? metalness : metalness * .65, roughness });
  const silver = finish(0xd6dce4, .7, .28);
  const satin = finish(0xe1e4e8, .36, .42);
  const alloy = finish(0xc1c7d2, .78, .26);
  alloy.normalMap = grain;
  const copper = finish(0xe69754, .78, .32);
  const graphite = finish(0x202532), gasket = finish(0x080b11);
  const ceramic = finish(0x164437), gold = finish(0xffc579, .8, .25);
  const glass = new THREE.MeshPhysicalMaterial({
    color: 0x050914, roughness: .15, metalness: .3, clearcoat: high ? .85 : 0,
  });

  // Use the same registration for the camera modules and the openings in
  // all three rear plates, so the glass can descend around the optics.
  const apertures = [
    { x: -.86, z: -2.48, radius: .36 },
    { x: -.86, z: -1.66, radius: .36 },
    { x: -.12, z: -2.38, radius: .236, led: true },
    { x: -.12, z: -1.76, radius: .236 },
  ];

  // Extrude a planar rounded outline so corner radius is independent of thickness.
  function plate(parent: THREE.Group, material: THREE.Material, w: number, h: number, depth: number,
    radius: number, x: number, y: number, z: number) {
    const a = w / 2, b = h / 2, r = radius;
    const path = new THREE.Shape();
    path.moveTo(-a+r, -b);
    path.lineTo(a-r, -b); path.absarc(a-r, -b+r, r, -Math.PI/2, 0);
    path.lineTo(a, b-r); path.absarc(a-r, b-r, r, 0, Math.PI/2);
    path.lineTo(-a+r, b); path.absarc(-a+r, b-r, r, Math.PI/2, Math.PI);
    path.lineTo(-a, -b+r); path.absarc(-a+r, -b+r, r, Math.PI, Math.PI*1.5);
    const bevel = Math.min(.016, depth * .25);
    if (parent === back) {
      for (const lens of apertures) {
        const hole = new THREE.Path();
        hole.absarc(lens.x - x, z - lens.z, lens.radius + bevel + .004, 0, 2 * Math.PI, true);
        path.holes.push(hole);
      }
    }
    const shape = new THREE.ExtrudeGeometry(path, {
      depth: depth - 2 * bevel, bevelSize: bevel, bevelThickness: bevel,
      bevelSegments: high ? 3 : 1, curveSegments: high ? 8 : 4,
    });
    shape.center();
    const mesh = new THREE.Mesh(shape, material);
    mesh.rotation.x = -Math.PI / 2;
    mesh.position.set(x, y, z);
    mesh.castShadow = mesh.receiveShadow = high;
    parent.add(mesh);
    return mesh;
  }
  function box(parent: THREE.Group, material: THREE.Material, w: number, h: number, depth: number,
    x: number, y: number, z: number) {
    const mesh = new THREE.Mesh(new RoundedBoxGeometry(w, h, depth, 1, .016), material);
    mesh.position.set(x, y, z);
    parent.add(mesh);
    return mesh;
  }
  function disc(parent: THREE.Group, material: THREE.Material, radius: number, height: number,
    x: number, y: number, z: number) {
    const mesh = new THREE.Mesh(new THREE.CylinderGeometry(radius, radius, height, high ? 48 : 28), material);
    mesh.position.set(x, y, z);
    parent.add(mesh);
  }

  // The battery and main board occupy separate bays inside the milled frame.
  plate(frame, alloy, 3, 6.18, .24, .37, 0, 0, 0);
  plate(frame, graphite, 2.86, 6.04, .03, .32, 0, .12, 0);
  box(frame, silver, .065, .1, .82, -1.524, 0, -1.59);
  box(frame, silver, .065, .1, .45, -1.524, 0, -.69);
  box(frame, gasket, .48, .086, .018, 0, 0, 3.112);
  box(frame, graphite, .38, .027, .02, 0, 0, 3.115);
  for (const x of [-1.25, .83]) box(frame, gasket, .39, .042, .018, x + .2, 0, 3.11);
  plate(cell, graphite, 2.56, 3.54, .122, .14, 0, .20, 1.04);
  plate(cell, finish(0x333844), 2.42, 3.36, .012, .095, 0, .266, 1.04);
  // Windings sit just above the cell and below the rear panel.
  disc(cell, gasket, 1.02, .034, 0, .293, 1.18);
  const winding = new THREE.InstancedMesh(new THREE.TorusGeometry(1, .018, 5, high ? 72 : 40), copper, 9);
  const turn = new THREE.Object3D();
  turn.rotation.x = -Math.PI / 2;
  turn.position.set(0, .313, 1.18);
  for (let i = 0; i < winding.count; i++) {
    turn.scale.setScalar(.48 + i * .06);
    turn.updateMatrix();
    winding.setMatrixAt(i, turn.matrix);
  }
  cell.add(winding);
  for (const x of [-1.03, .98]) box(cell, copper, .105, .02, 1.16, x, .29, -.47);
  plate(pcb, ceramic, 2.73, 2.06, .08, .24, 0, .18, -1.88);
  box(pcb, alloy, .74, .118, .39, .76, .28, -1.19);
  box(pcb, graphite, .84, .105, .29, -.01, .27, -2.62);
  box(pcb, graphite, .36, .094, .6, .08, .269, -1.89);
  box(pcb, silver, .65, .091, .18, -.78, .27, -1.18);
  box(pcb, copper, 1.91, .025, .07, 0, .23, -.935);

  // Ribbon traces and the connector pads remain legible at macro scale.
  const traces = new THREE.InstancedMesh(new THREE.BoxGeometry(1, .004, .012), copper, 24);
  for (let i = 0; i < 8; i++) {
    const z = -1.79 + i * .043;
    for (const [index, x, dz, length, angle] of [
      [0, -.89, 0, .81, 0], [1, -.39, .095, .27, -Math.PI / 4], [2, -.15, .19, .29, 0],
    ]) {
      turn.position.set(x, .224, z + dz);
      turn.rotation.set(0, angle, 0);
      turn.scale.set(length, 1, 1);
      turn.updateMatrix();
      traces.setMatrixAt(3 * i + index, turn.matrix);
    }
  }
  pcb.add(traces);

  // Plated edge contacts in one draw.
  const pads = new THREE.InstancedMesh(new THREE.BoxGeometry(.046, .032, .094), gold, 72);
  // Deterministic spiral trajectories. The contacts are independent in flight
  // but still share one geometry and one instance buffer in both directions.
  const contact = new THREE.Object3D();
  pads.frustumCulled = false;
  const paths = Array.from({ length: pads.count }, (_, i) => {
    const angle = 2.4 * i;
    return {
      x: -1.04 + i % 24 * .09, z: [-2.79, -1.04, -1.43][Math.floor(i / 24)],
      dx: Math.cos(angle) * 9, dz: Math.sin(angle) * 9, height: 1 + i % 5,
      delay: (i * 17 % 23) / 50,
    };
  });
  let lastArrival = -1;
  function flyContacts(arrival: number) {
    if (arrival === lastArrival) return;
    lastArrival = arrival;
    paths.forEach(({ x, z, dx, dz, height, delay }, i) => {
      const t = 1 - ramp(arrival, delay, .55 + delay);
      contact.position.set(x + dx * t, .24 + t * height, z + dz * t);
      contact.rotation.set(dz * t, dx * t, height * t);
      contact.scale.setScalar(1 + 1.7 * Math.sin(t * Math.PI));
      contact.updateMatrix();
      pads.setMatrixAt(i, contact.matrix);
    });
    pads.instanceMatrix.needsUpdate = true;
  }
  pcb.add(pads);

  // Silver reference back. Keep the entire right half of the island clear.
  plate(back, satin, 2.975, 6.155, .065, .36, 0, .402, 0);
  plate(back, silver, 2.69, 1.72, .105, .255, 0, .48, -2.07);
  plate(back, satin, 2.65, 1.68, .018, .24, 0, .536, -2.07);
  const optic = finish(0x0a1c40, .46, .15);
  const flash = new THREE.MeshBasicMaterial({ color: 0xfff1cb });
  function camera(x: number, z: number, r: number, led = false) {
    disc(lenses, alloy, r, .31, x, .42, z);
    disc(lenses, silver, r, .038, x, .583, z);
    disc(lenses, glass, r * .91, .026, x, .606, z);
    disc(lenses, led ? flash : optic, r * .42, .012, x, .623, z);
    if (!led) {
      disc(lenses, glass, r * .265, .01, x, .632, z);
      disc(lenses, silver, r * .054, .006, x - r * .09, .64, z - r * .14);
    }
  }
  for (const lens of apertures) camera(lens.x, lens.z, lens.radius, lens.led);
  const focus = new THREE.Vector3(apertures[0].x, 2.03 + .64, apertures[0].z);
  // Explode the primary lens into a retaining ring, aperture and coated
  // element. Their real separation produces changing reflections on the dive.
  const barrel = new THREE.Group();
  lenses.add(barrel);
  barrel.position.set(focus.x, .624, focus.z);
  const rings = [alloy, graphite, silver, optic].map((material, i) => {
    const ring = new THREE.Mesh(new THREE.TorusGeometry([.34, .284, .255, .183][i],
      i === 1 ? .034 : .009, 8, high ? 96 : 48), material);
    ring.rotation.x = Math.PI / 2;
    barrel.add(ring);
    return ring;
  });
  const iris = new THREE.InstancedMesh(new THREE.BoxGeometry(.012, .009, .055), alloy, 64);
  for (let i = 0; i < iris.count; i++) {
    const a = i * Math.PI * 2 / iris.count;
    turn.position.set(Math.sin(a) * .218, 0, Math.cos(a) * .218);
    turn.rotation.set(0, a + .32, 0);
    turn.scale.setScalar(i % 4 ? .64 : 1);
    turn.updateMatrix();
    iris.setMatrixAt(i, turn.matrix);
  }
  barrel.add(iris);
  const element = new THREE.Mesh(new THREE.SphereGeometry(.14, high ? 64 : 32, 24),
    new THREE.MeshPhysicalMaterial({
      color: 0x101e43, metalness: .55, roughness: .12, clearcoat: .9, iridescence: high ? .26 : 0,
    }));
  element.scale.y = .38;
  barrel.add(element);
  disc(lenses, gasket, .031, .02, -.12, .55, -2.07);

  plate(front, gasket, 2.978, 6.155, .065, .36, 0, -.153, 0);
  const screen = new THREE.MeshPhysicalMaterial({
    color: 0x080d19, metalness: .24, roughness: .26, clearcoat: high ? .45 : 0, emissive: 0x092352,
  });
  plate(front, screen, 2.84, 6.01, .03, .30, 0, -.20, 0);
  disc(front, gasket, .074, .008, 0, -.22, -2.8);
  disc(front, optic, .038, .008, 0, -.225, -2.8);

  const logo = new THREE.Texture(mark);
  logo.colorSpace = THREE.SRGBColorSpace;
  logo.needsUpdate = true;
  const ink = new THREE.MeshBasicMaterial({ map: logo, transparent: true, toneMapped: false, depthWrite: false });
  const emblem = new THREE.Mesh(new THREE.PlaneGeometry(1.52, .684), ink);
  emblem.rotation.set(Math.PI/2, 0, Math.PI);
  emblem.position.y = -.221;
  front.add(emblem);

  function part(layer: THREE.Group, arrival: number, y: number, dx: number, dy: number, dz: number) {
    const t = 1 - arrival;
    layer.visible = arrival > 0;
    layer.position.set(dx * t, y + dy * t, dz * t);
    layer.rotation.set(.07 * dz * t, .1 * dx * t, .06 * dy * t);
  }
  return {
    body, focus,
    assemble(p: Pose) {
      const lift = 1 - p.close;
      part(pcb, p.board, 1.18 * lift, -9, -2, -10);
      part(cell, p.battery, .28 * lift, 12, -2, -6);
      part(lenses, p.cameras, 2.03 * lift, -8, 6, 9);
      part(frame, p.frame, -.72 * lift, -9, -10, 3);
      part(front, p.display, -1.76 * lift, 6, -10, 9);
      // Finish the lateral travel before lowering the shell over the lenses.
      const slide = 1 - ramp(p.cover, 0, .55);
      back.visible = p.cover > 0;
      back.position.set(0, 6.8 * (1 - p.cover), -13 * slide);
      back.rotation.x = -.5 * slide;
      flyContacts(p.contacts);
      barrel.visible = p.optics > 0;
      barrel.position.y = .53 + .094 * ramp(p.optics, 0, .22);
      rings.forEach((ring, i) => { ring.position.y = (.06 + .115 * i) * p.optics; });
      iris.position.y = .34 * p.optics;
      iris.rotation.y = 1.4 * p.optics;
      element.position.y = .52 * p.optics;
      ink.opacity = p.power;
      screen.emissiveIntensity = .86 * p.power;
    },
    dispose() {
      traces.dispose();
      iris.dispose();
      pads.dispose();
      winding.dispose();
      logo.dispose();
    },
  };
}

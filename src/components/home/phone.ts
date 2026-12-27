import * as THREE from 'three';
import { RoundedBoxGeometry } from 'three/addons/geometries/RoundedBoxGeometry.js';
import { ramp, type Pose } from './choreography';

// X is handset width, Z runs from the camera end to the charging port.
// +Y faces the rear glass. All layers share one registration and one turntable.
export function phone(high: boolean, mark: HTMLImageElement, grain: THREE.Texture | null,
  anisotropy: number, boardImage?: HTMLImageElement) {
  const body = new THREE.Group();
  const group = (parent = body) => {
    const layer = new THREE.Group();
    parent.add(layer);
    return layer;
  };
  const pcb = group(), cell = group(), lenses = group(), frame = group(), front = group(), back = group();
  const ram = group(pcb), flashChip = group(pcb), regulators = group(pcb);
  const tab = group(cell), coil = group(cell), sensor = group(), covers = group(lenses);
  const speaker = group(), haptic = group(), port = group(), antenna = group(), flex = group();
  const rails = [group(), group()], selfie = group(front), panel = group(front), screws = group();
  const finish = (color: number, metalness = .2, roughness = .4) =>
    new THREE.MeshStandardMaterial({ color, metalness: high ? metalness : metalness * .65, roughness });
  const silver = finish(0xd6dce4, .7, .28);
  const satin = finish(0xe1e4e8, .36, .42);
  const alloy = finish(0xc1c7d2, .78, .26);
  function polish(material: THREE.MeshStandardMaterial, relief: number) {
    if (grain) {
      material.normalMap = material.roughnessMap = material.metalnessMap = grain;
      material.normalScale.set(relief, relief);
      material.roughness = Math.min(1, material.roughness * 1.85);
    }
    return material;
  }
  polish(alloy, .52);
  polish(silver, .35);
  polish(satin, .18);
  const copper = finish(0xe69754, .78, .32);
  const graphite = finish(0x202532), gasket = finish(0x080b11);
  const ceramic = finish(0x164437), gold = finish(0xffc579, .8, .25);
  const glass = new THREE.MeshPhysicalMaterial({
    color: 0x050914, roughness: .15, metalness: .3, clearcoat: high ? .85 : 0,
  });

  polish(copper, .34);
  polish(gold, .24);
  polish(ceramic, .22);
  polish(graphite, .48);
  polish(glass, .035);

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
    return mesh;
  }

  // The battery and main board occupy separate bays inside the milled frame.
  plate(frame, alloy, 3, 6.18, .24, .37, 0, 0, 0);
  plate(frame, graphite, 2.86, 6.04, .03, .32, 0, .12, 0);
  // A shallow tray supports the internals. The two milled side rails arrive
  // independently, leaving a fine dark gasket between the glass and the rim.
  for (const [i, side] of [-1, 1].entries()) {
    box(rails[i], alloy, .095, .28, 5.46, side * 1.445, .23, 0);
    box(rails[i], gasket, .062, .012, 5.46, side * 1.454, .369, 0);
    for (const z of [-2.44, 2.46]) box(antenna, graphite, .105, .29, .057, side * 1.445, .23, z);
  }
  box(rails[0], silver, .065, .1, .82, -1.524, .18, -1.59);
  box(rails[0], silver, .065, .1, .45, -1.524, .18, -.69);
  box(port, silver, .60, .19, .32, 0, .19, 2.96);
  box(port, gasket, .48, .106, .018, 0, .19, 3.124);
  box(port, gold, .32, .019, .018, 0, .19, 3.13);
  box(speaker, graphite, .89, .165, .55, .85, .225, 2.66);
  box(speaker, gasket, .72, .018, .38, .85, .313, 2.66);
  for (let i = 0; i < 6; i++) box(speaker, gasket, .052, .067, .19, .54 + i * .101, .192, 3.02);
  box(haptic, alloy, .85, .16, .49, -.86, .225, 2.66);
  box(haptic, graphite, .62, .016, .33, -.86, .312, 2.66);
  for (const side of [-1, 1]) {
    box(flex, copper, .092, .018, 3.57, side * 1.303, .254, .73);
    box(flex, gold, .21, .027, .12, side * 1.24, .25, -1);
    box(flex, copper, .22, .014, .1, side * 1.235, .32, 2.47);
  }

  plate(cell, graphite, 2.43, 3.04, .122, .14, 0, .20, .79);
  plate(cell, polish(finish(0x343b49), .75), 2.31, 2.92, .012, .095, 0, .266, .79);
  box(tab, copper, .24, .026, .49, -.64, .297, -.815);
  box(tab, gasket, .35, .049, .12, -.64, .282, -.994);
  box(tab, gold, .29, .015, .066, -.64, .312, -.994);
  // Windings sit just above the cell and below the rear panel.
  disc(coil, gasket, 1.02, .034, 0, .293, .86);
  const winding = new THREE.InstancedMesh(new THREE.TorusGeometry(1, .018, 5, high ? 72 : 40), copper, 9);
  const turn = new THREE.Object3D();
  turn.rotation.x = -Math.PI / 2;
  turn.position.set(0, .313, .86);
  for (let i = 0; i < winding.count; i++) {
    turn.scale.setScalar(.48 + i * .06);
    turn.updateMatrix();
    winding.setMatrixAt(i, turn.matrix);
  }
  coil.add(winding);

  const board = plate(pcb, ceramic, 2.73, 2.06, .08, .24, 0, .18, -1.88);
  if (boardImage) {
    const map = new THREE.Texture(boardImage);
    map.anisotropy = anisotropy;
    map.colorSpace = THREE.SRGBColorSpace;
    map.needsUpdate = true;
    ceramic.map = map;
    ceramic.color.set(0xffffff);
    const { position, uv } = board.geometry.attributes;
    for (let i = 0; i < position.count; i++) {
      uv.setXY(i, .5 + position.getX(i) / 2.73, .5 + position.getY(i) / 2.06);
    }
  }
  box(pcb, alloy, .74, .118, .39, .76, .28, -1.19);
  const socket = finish(0xddae67, .75, .22);
  box(pcb, socket, .81, .025, .81, .73, .237, -1.91);
  box(pcb, gasket, .72, .022, .72, .73, .245, -1.91);
  box(ram, graphite, .69, .104, .31, .74, .275, -2.58);
  box(ram, alloy, .55, .012, .19, .74, .331, -2.58);
  box(flashChip, graphite, .34, .097, .44, .07, .276, -1.24);
  for (let i = 0; i < 4; i++) {
    box(regulators, graphite, .16, .085, .22, 1.234, .268, -1.52 - .29 * i);
    box(regulators, gold, .10, .01, .055, 1.234, .315, -1.52 - .29 * i);
  }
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
    box(sensor, graphite, r * 1.75, .067, r * 1.75, x, .258, z);
    box(sensor, optic, r * 1.25, .012, r * 1.25, x, .298, z);
    disc(lenses, alloy, r, .256, x, .44, z);
    // Expose the optical well while the cover plate is still in flight.
    disc(lenses, gasket, r * .92, .009, x, .57, z);
    disc(lenses, led ? flash : optic, r * .48, .008, x, .577, z);
    const ois = new THREE.Mesh(new THREE.TorusGeometry(.92 * r, .024, 6, high ? 64 : 28), copper);
    ois.rotation.x = Math.PI / 2;
    ois.position.set(x, .322, z);
    lenses.add(ois);
    disc(covers, silver, r, .038, x, .583, z);
    disc(covers, glass, r * .91, .026, x, .606, z);
    disc(covers, led ? flash : optic, r * .42, .012, x, .623, z);
    if (!led) {
      disc(covers, glass, r * .265, .01, x, .632, z);
      disc(covers, silver, r * .054, .006, x - r * .09, .64, z - r * .14);
    }
  }
  for (const lens of apertures) camera(lens.x, lens.z, lens.radius, lens.led);
  const focus = new THREE.Vector3(apertures[0].x, 1.44 + .64, apertures[0].z);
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
  polish(screen, .025);
  plate(panel, screen, 2.84, 6.01, .03, .30, 0, -.20, 0);
  disc(selfie, gasket, .074, .008, 0, -.22, -2.8);
  disc(selfie, optic, .038, .008, 0, -.225, -2.8);

  const logo = new THREE.Texture(mark);
  logo.anisotropy = anisotropy;
  logo.colorSpace = THREE.SRGBColorSpace;
  logo.needsUpdate = true;
  const ink = new THREE.MeshBasicMaterial({ map: logo, transparent: true, toneMapped: false, depthWrite: false });
  const emblem = new THREE.Mesh(new THREE.PlaneGeometry(1.52, .684), ink);
  emblem.rotation.set(Math.PI/2, 0, Math.PI);
  emblem.position.y = -.221;
  panel.add(emblem);
  const etching = new THREE.Mesh(new THREE.PlaneGeometry(.94, .423),
    new THREE.MeshBasicMaterial({ map: logo, color: 0x7c8595, transparent: true, opacity: .8, depthWrite: false }));
  etching.rotation.x = -Math.PI / 2;
  etching.position.set(0, .437, .52);
  back.add(etching);

  // Captive fasteners rotate about their own bores on the final approach.
  const pins = [-1, 1].flatMap(side => [-2.62, 2.62].map(z => {
    const pin = group(screws);
    pin.position.set(side * 1.324, 0, z);
    disc(pin, alloy, .052, .066, 0, .409, 0);
    box(pin, graphite, .066, .005, .013, 0, .444, 0);
    return pin;
  }));

  function part(layer: THREE.Group, arrival: number, y: number, dx: number, dy: number, dz: number) {
    const t = 1 - arrival;
    layer.visible = arrival > 0;
    // Ease distant parts into view, including on ultra-wide viewports where
    // the fixed camera can see the start of an approach.
    layer.scale.setScalar(ramp(arrival, 0, .08));
    layer.position.set(dx * t, y + dy * t, dz * t);
    layer.rotation.set(.07 * dz * t, .1 * dx * t, .06 * dy * t);
  }
  return {
    body, focus,
    assemble(p: Pose) {
      const lift = 1 - p.close;
      const boardLift = .46 * lift;
      // Keep the internals registered once seated. Lift the camera separately
      // until the OIS stack closes and the lens glass is in place.
      const cameraLift = boardLift + .98 * (1 - ramp(p.glass, 0, 1));
      part(pcb, p.board, boardLift, -6, -4, -8);
      socket.color.setRGB(.72 + p.glint, .4 + .55 * p.glint, .14 + .24 * p.glint);
      part(ram, p.memory, 0, 1.4, 3.6, -3);
      part(flashChip, p.storage, 0, -2, 4.2, 1.4);
      part(regulators, p.powerIC, 0, 3.4, 1.8, .45);
      part(frame, p.tray, boardLift, 0, -7, 3);
      part(cell, p.battery, boardLift, 4, 1, 6);
      part(coil, p.connector, 0, -1, 2.6, 1);
      coil.rotation.y = .82 * (1 - p.connector);
      part(tab, p.connector, 0, 0, 1.6, 0);
      part(sensor, p.sensor, boardLift, -2.2, 4.5, -4);
      part(lenses, p.cameras, cameraLift, -2, 3.1, -.8);
      part(covers, p.glass, 0, -3.4, 2.2, -1.5);
      part(speaker, p.speaker, boardLift, 4.1, 2, 1.9);
      part(haptic, p.haptic, boardLift, -4, .8, 2.3);
      part(port, p.port, boardLift, 0, .7, 5);
      part(antenna, p.antenna, boardLift, 0, 4, 0);
      part(flex, p.flex, boardLift, 1.1, 3.8, 0);
      rails.forEach((rail, i) => part(rail, p.frame, boardLift, i ? 4 : -4, 0, 0));
      // Hinge at the long edge, then compress the seal as the display lands.
      const hinge = (1 - p.display) * 1.05;
      front.visible = p.display > 0;
      front.rotation.z = hinge;
      front.position.set(1.5 * (1 - Math.cos(hinge)), -1.5 * Math.sin(hinge) - 4 * (1 - p.display), 0);
      part(selfie, p.selfie, 0, -.6, -1.2, -1);
      part(panel, p.bezel, 0, 0, -.22, 0);
      const slide = 1 - ramp(p.cover, 0, .54);
      back.visible = p.cover > 0;
      back.position.set(0, 5.4 * (1 - p.cover), -10 * slide);
      back.rotation.x = -.5 * slide;
      screws.visible = p.screws > 0;
      pins.forEach(pin => {
        pin.position.y = 2.4 * (1 - p.screws);
        pin.rotation.y = p.screws * Math.PI * 3.5;
        pin.scale.setScalar(ramp(p.screws, 0, .24));
      });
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
      ceramic.map?.dispose();
      traces.dispose();
      iris.dispose();
      pads.dispose();
      winding.dispose();
      logo.dispose();
    },
  };
}

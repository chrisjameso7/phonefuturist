import * as THREE from 'three';
import { boardOutline, cameras, mm, screenWidth, shell, soc } from './handsetLayout';
import { ramp, type Pose } from './choreography';

// X is handset width, Z runs from the camera end to the charging port.
// +Y faces the rear glass. All layers share one registration and one turntable.
export function phone(high: boolean, mark: HTMLImageElement, grain: THREE.Texture | null,
  anisotropy: number, boardImage?: HTMLImageElement) {
  const body = new THREE.Group();
  body.scale.setScalar(mm);
  body.position.y = -shell.depth * mm / 2;
  const group = (name: string, parent = body) => {
    const layer = new THREE.Group();
    layer.name = name;
    parent.add(layer);
    return layer;
  };
  const pcb = group('board'), cell = group('battery'), lenses = group('optics');
  const frame = group('midframe'), front = group('display'), back = group('rear');
  const ram = group('memory', pcb), flashChip = group('storage', pcb), regulators = group('RF and power', pcb);
  const cooling = group('vapor chamber'), spreader = group('spreader'), shields = group('EMI', pcb);
  const tab = group('battery flex'), coil = group('wireless'), sensor = group('bracket');
  const folded = group('periscope'), covers = group('covers', lenses);
  const speaker = group('speaker'), haptic = group('LRA'), port = group('daughterboard');
  const antenna = group('antenna'), flex = group('flex'), switches = group('switches');
  const keys = [group('power and volume'), group('action')], seal = group('adhesive');
  const rails = [group('left rail'), group('right rail')], selfie = group('UDC'), panel = group('OLED', front);
  const screws = group('fasteners');
  // Economy tiers use Three's analytic view-normal shading. Every solid
  // finish can use the same cheap shader without a reflection texture.
  const finish = (color: number, metalness = .2, roughness = .4) => high
    ? new THREE.MeshStandardMaterial({ color, metalness, roughness })
    : new THREE.MeshMatcapMaterial({ color });
  const silver = finish(0xd6dce4, .7, .28);
  const satin = finish(0xe1e4e8, .36, .42);
  const alloy = finish(0xc1c7d2, .78, .26);
  function polish(material: ReturnType<typeof finish>, relief: number) {
    if (grain && material instanceof THREE.MeshStandardMaterial) {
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
  const glass = high
    ? new THREE.MeshPhysicalMaterial({ color: 0x050914, roughness: .15, metalness: .3, clearcoat: .85 })
    : finish(0x101931);

  polish(copper, .34);
  polish(gold, .24);
  polish(ceramic, .22);
  polish(graphite, .48);
  polish(glass, .035);

  // Batch passives, traces and lens elements by their moving parent. Mobile
  // can share a single finish across colours, except for animated highlights.
  const turn = new THREE.Object3D();
  const socket = finish(0xddae67, .75, .22);
  const trim = finish(0xcdd2d9, .8, .22);
  const paint = high ? null : new THREE.MeshMatcapMaterial();
  const cube = new THREE.BoxGeometry();
  const cylinder = new THREE.CylinderGeometry(1, 1, 1, high ? 48 : 20);
  type Instance = { matrix: THREE.Matrix4; color?: THREE.Color };
  type Batch = Map<THREE.Material, Instance[]>;
  const boxes = new Map<THREE.Group, Batch>();
  function collect(batch: Batch, material: THREE.Material, matrix: THREE.Matrix4) {
    const tinted = paint && material instanceof THREE.MeshMatcapMaterial && material !== socket && material !== trim;
    const shared = tinted ? paint : material;
    const instances = batch.get(shared) ?? [];
    instances.push({ matrix, color: tinted ? material.color : undefined });
    batch.set(shared, instances);
  }
  function flush(parent: THREE.Group, shape: THREE.BufferGeometry, batch: Batch) {
    for (const [material, instances] of batch) {
      const parts = new THREE.InstancedMesh(shape, material, instances.length);
      instances.forEach(({ matrix, color }, i) => {
        parts.setMatrixAt(i, matrix);
        if (color) parts.setColorAt(i, color);
      });
      parent.add(parts);
    }
  }
  function box(parent: THREE.Group, material: THREE.Material, w: number, h: number, d: number,
    x: number, y: number, z: number) {
    const batch: Batch = boxes.get(parent) ?? new Map();
    collect(batch, material, new THREE.Matrix4().makeScale(w, h, d).setPosition(x, y, z));
    boxes.set(parent, batch);
  }
  function disc(parent: THREE.Group, material: THREE.Material, radius: number, height: number,
    x: number, y: number, z: number) {
    const mesh = new THREE.Mesh(cylinder, material);
    mesh.scale.set(radius, height, radius);
    mesh.position.set(x, y, z);
    parent.add(mesh);
    return mesh;
  }
  function outline(w: number, h: number, r: number) {
    const a = w / 2, b = h / 2;
    const path = new THREE.Shape();
    path.moveTo(-a+r, -b);
    path.lineTo(a-r, -b); path.absarc(a-r, -b+r, r, -Math.PI/2, 0);
    path.lineTo(a, b-r); path.absarc(a-r, b-r, r, 0, Math.PI/2);
    path.lineTo(-a+r, b); path.absarc(-a+r, b-r, r, Math.PI/2, Math.PI);
    path.lineTo(-a, -b+r); path.absarc(-a+r, -b+r, r, Math.PI, Math.PI*1.5);
    return path;
  }
  function bore(shape: THREE.Shape, x: number, y: number, r: number) {
    const hole = new THREE.Path();
    hole.absarc(x, y, r, 0, Math.PI * 2, true);
    shape.holes.push(hole);
  }
  function cut(parent: THREE.Group, material: THREE.Material, path: THREE.Shape,
    depth: number, x: number, y: number, z: number, bevel = 0) {
    // Keep the drawing origin even on asymmetric cutouts. Extrusion is along +Y.
    // Three samples a full circle at 2× curveSegments. Fewer than 20
    // sides on the main bore would cut into the lens rim on economy tiers.
    const geometry = new THREE.ExtrudeGeometry(path, {
      depth: depth - bevel * 2, bevelEnabled: bevel > 0, bevelSize: bevel, bevelThickness: bevel,
      bevelSegments: high ? 3 : 1, curveSegments: high || parent === back ? 10 : 4,
    });
    geometry.translate(0, 0, bevel - depth / 2);
    const mesh = new THREE.Mesh(geometry, material);
    mesh.rotation.x = -Math.PI / 2;
    mesh.position.set(x, y, z);
    mesh.castShadow = mesh.receiveShadow = high;
    parent.add(mesh);
    return mesh;
  }
  function plate(parent: THREE.Group, material: THREE.Material, w: number, h: number, depth: number,
    radius: number, x: number, y: number, z: number, udc = false) {
    const bevel = high || parent === back || parent === front ? Math.min(.2, depth * .22) : 0;
    const path = outline(w - 2 * bevel, h - 2 * bevel, radius - bevel);
    if (udc) bore(path, 0, 70, 2.7 + bevel);
    if (parent === back) {
      for (const lens of cameras) bore(path, lens.x - x, z - lens.z, lens.r + bevel + .16);
    }
    return cut(parent, material, path, depth, x, y, z, bevel);
  }
  function polygon(points: number[][]) {
    return new THREE.Shape(points.map(([x, z]) => new THREE.Vector2(x, -z)));
  }

  // A stepped board wraps the folded camera. Stack from the display out:
  // copper chamber, carrier, PCB, socket, package, thermal pad and spreader.
  plate(cooling, copper, 27, 85, .38, 3, 17.5, 1.24, -29);
  plate(frame, alloy, 69, 149, .5, 7, 0, 1.7, 0, true).name = 'carrier';
  const board = cut(pcb, ceramic, polygon(boardOutline), .92, 0, 2.56, 0);
  if (boardImage) {
    const map = new THREE.Texture(boardImage);
    map.anisotropy = anisotropy;
    map.colorSpace = THREE.SRGBColorSpace;
    map.needsUpdate = true;
    ceramic.map = map;
    ceramic.color.set(0xffffff);
    const { position, uv } = board.geometry.attributes;
    for (let i = 0; i < position.count; i++) {
      uv.setXY(i, (position.getX(i) + 12) / 44, (position.getY(i) - 30.5) / 41.5);
    }
  }
  box(pcb, socket, 15.6, .24, 15.6, soc.x, 3.14, soc.z);
  box(spreader, gasket, 12, .32, 12, soc.x, 4.58, soc.z);
  plate(spreader, copper, 16, 17, .2, 1, soc.x, 4.84, soc.z);
  box(spreader, graphite, 15, .1, 16, soc.x, 4.99, soc.z);
  box(ram, graphite, 9, 1, 5, 26.5, 3.62, -47.7);
  box(flashChip, graphite, 10, 1.15, 5.8, 12, 3.72, -34);
  for (const z of [-66, -58, -42, -35]) {
    box(regulators, graphite, 4.5, 1.1, 4.7, 29, 3.65, z);
    box(regulators, gold, 2.2, .06, .3, 29, 4.24, z);
  }
  for (const [x, z, w, d] of [[29,-62,5.6,15], [26.5,-44,10,13], [12,-34,11,6.4]]) {
    box(shields, alloy, w, .24, d, x, 4.65, z);
    for (const side of [-1,1]) box(shields, silver, .18, 1.48, d, x + side*(w/2-.09), 3.79, z);
  }
  // Leave a sparse set of passives and traces on the mobile board.
  {
    const stride = high ? 1 : 4;
    for (let i = 0; i < 32; i += stride) {
      const z = -69 + .52*i;
      box(pcb, i%3 ? alloy : graphite, 1.05, .45, .33, 8.75, 3.32, z);
      box(pcb, copper, 2.2, .04, .115, 8.9, 3.04, z);
    }
    for (let i = 0; i < 12; i += stride) {
      box(pcb, copper, 17, .04, .1, 13.7, 3.04, -53.8 + i*.2);
      box(pcb, gold, .46, .26, .64, 17.9+i*.65, 3.21, -34);
    }
  }

  // The insulated pouch leaves both edge channels free for flex cables.
  plate(cell, graphite, 60, 81, 4.04, 2.1, 0, 4.05, 13.75);
  plate(cell, polish(finish(0x353b46), .75), 58.8, 79.8, .16, 1.7, 0, 6.15, 13.75);
  box(cell, gasket, 55, 3.8, 2.8, 0, 4, -28.25);
  box(cell, copper, 49, .12, 1.1, 0, 5.97, -28.25);
  box(cell, silver, 8, .08, 8, -22, 6.29, 49);
  box(tab, gasket, 7, 2.55, 3, -5, 4.35, -33);
  box(tab, gold, 6, .42, 2.4, -5, 5.84, -33);
  box(tab, copper, 5.4, .14, 5.8, -5, 6.12, -30.9);
  disc(coil, graphite, 25.5, .26, 0, 6.49, 11).name = 'ferrite';
  const count = high ? 17 : 7;
  const winding = new THREE.InstancedMesh(new THREE.TorusGeometry(1, .011, high ? 5 : 3, high ? 80 : 32), copper, count);
  turn.rotation.x = -Math.PI / 2;
  turn.position.set(0, 6.94, 11);
  for (let i = 0; i < count; i++) {
    // Isolated outer pair forms the NFC loop.
    turn.scale.setScalar(i >= count - 2 ? 25 - (count - 1 - i)*.8 : 10 + 12*i/(count-3));
    turn.updateMatrix();
    winding.setMatrixAt(i, turn.matrix);
  }
  coil.add(winding);
  box(coil, graphite, 5, .14, 19, 2, 6.42, -23.5);
  for (const x of [1,3]) box(coil, copper, .55, .07, 19, x, 6.54, -23.5);
  box(coil, gold, 4, 3.25, 2, 2, 4.7, -33);
  // One carrier for the three optical paths and flash, relieved for the UDC.
  const optic = finish(0x0a1c40, .46, .15);
  const flash = new THREE.MeshBasicMaterial({ color: 0xfff1cb });
  const bracket = polygon([[-31,-71.5],[-11,-71.5],[-11,-66],[4,-66],[4,-50],
    [20,-50],[20,-39],[-11,-39],[-11,-33.5],[-31,-33.5]]);
  cut(sensor, alloy, bracket, .36, 0, 2.18, 0);
  box(sensor, copper, 29, .2, 10, 5, 2.46, -44.5);
  box(sensor, copper, 15, .2, 35, -21, 2.46, -52);
  box(sensor, copper, 2.4, .12, 21.5, -10.6, 2.64, -51);
  box(sensor, copper, 14, .14, 3, -3, 2.47, -62);
  box(sensor, copper, 3, .14, 3, 4.5, 3.13, -62);
  box(sensor, copper, .18, .65, 3, 3.1, 2.8, -62);

  // A 45-degree prism turns incoming light along X through a lateral
  // lens train. The telephoto sensor stands on edge at its far end.
  const prism = new THREE.Shape([new THREE.Vector2(-5, 6.95), new THREE.Vector2(-.8, 6.95),
    new THREE.Vector2(-.8, 2.75)]);
  const wedge = new THREE.Mesh(new THREE.ExtrudeGeometry(prism, { depth: 4.3, bevelEnabled: false }), optic);
  wedge.position.z = -46.65;
  folded.add(wedge);
  for (const side of [-1,1]) box(folded, graphite, 20.9, 4.45, .45, 6.9, 4.82, -44.5 + side*2.65);
  for (const x of high ? [1, 2.5, 5, 9, 13, 15] : [1, 8, 15]) {
    disc(folded, glass, 2.05, .65, x, 4.82, -44.5).rotation.z = Math.PI/2;
  }
  box(folded, optic, .35, 4.3, 4.5, 17.65, 4.82, -44.5);
  box(folded, graphite, 1, 4.5, 6, 18.4, 4.82, -44.5);
  box(folded, copper, 2.5, .12, 3, 20.15, 3.15, -44.5);

  function ring(parent: THREE.Group, material: THREE.Material, r: number, tube: number,
    x: number, y: number, z: number) {
    const mesh = new THREE.Mesh(new THREE.TorusGeometry(r, tube, high ? 8 : 4, high ? 80 : 28), material);
    mesh.rotation.x = Math.PI / 2;
    mesh.position.set(x, y, z);
    parent.add(mesh);
    return mesh;
  }
  for (const { x, z, r, kind } of cameras) {
    const led = kind === 'flash', tele = kind === 'tele';
    if (!tele) {
      const side = kind === 'main' ? 13 : kind === 'wide' ? 10 : 6;
      box(sensor, graphite, side, .65, side, x, 2.95, z);
      box(sensor, led ? flash : optic, side*.8, .14, side*.8, x, 3.35, z);
      if (!led) {
        ring(sensor, copper, r*.8, .48, x, 4, z);
        for (const s of [-1,1]) box(sensor, alloy, .8, 1.3, 5, x+s*r*.94, 4, z);
      }
    }
    const base = tele ? 7.05 : 4.7;
    disc(lenses, graphite, r*.93, 11.33-base, x, (11.33+base)/2, z);
    disc(lenses, led ? flash : optic, r*.64, .15, x, 11.42, z);
    ring(covers, silver, r-.36, .35, x, 11.87, z);
    disc(covers, glass, r-.73, .52, x, 11.82, z);
    disc(covers, led ? flash : optic, r*.42, .12, x, 12.14, z);
    if (!led) {
      disc(covers, glass, r*.27, .025, x, 12.215, z);
      disc(covers, silver, r*.046, .01, x-r*.1, 12.225, z-r*.14);
    }
  }
  const main = cameras[0];
  const focus = new THREE.Vector3(main.x*mm, 1.44 + (11.5-shell.depth/2)*mm, main.z*mm);
  const barrel = group('objective', lenses);
  barrel.position.set(main.x, 11.5, main.z);
  const rings = [alloy, graphite, silver, optic].map((material, i) =>
    ring(barrel, material, [8.2, 7, 6.25, 4.5][i], i === 1 ? .68 : .21, 0, 0, 0));
  const iris = new THREE.InstancedMesh(new THREE.BoxGeometry(.27, .18, 1.1), alloy, high ? 64 : 32);
  for (let i = 0; i < iris.count; i++) {
    const a = i * Math.PI * 2 / iris.count;
    turn.position.set(Math.sin(a)*5.32, 0, Math.cos(a)*5.32);
    turn.rotation.set(0, a + .32, 0);
    turn.scale.setScalar(i % 4 ? .64 : 1);
    turn.updateMatrix();
    iris.setMatrixAt(i, turn.matrix);
  }
  barrel.add(iris);
  const element = new THREE.Mesh(new THREE.SphereGeometry(3.55, high ? 64 : 24, high ? 24 : 12),
    high ? new THREE.MeshPhysicalMaterial({
      color: 0x101e43, metalness: .55, roughness: .12, clearcoat: .9, iridescence: .26,
    }) : finish(0x192e62));
  element.scale.y = .38;
  barrel.add(element);

  // The two rear laminations share actual bores with the camera shelf.
  plate(back, satin, 72.35, 152.6, .68, 8.6, 0, shell.depth-.34, 0);
  plate(back, silver, 66, 42.2, 3.33, 6.3, 0, 9.645, -53.15);
  plate(back, satin, 65.4, 41.6, .36, 6, 0, 11.49, -53.15);
  disc(back, gasket, .68, .04, -3, 11.69, -52);

  // Keep the OLED's active area separate from its bezel and laminate.
  plate(front, gasket, 72.18, 152.36, .43, 8.55, 0, .315, 0);
  const screen = high ? new THREE.MeshPhysicalMaterial({
    color: 0x080d19, metalness: .24, roughness: .26, clearcoat: .45, emissive: 0x092352,
  }) : new THREE.MeshBasicMaterial({ color: 0x080d19, toneMapped: false });
  if (screen instanceof THREE.MeshPhysicalMaterial) polish(screen, .025);
  const asleep = screen.color.clone(), awake = new THREE.Color(0x071945);
  plate(panel, screen, screenWidth, screenWidth*19.5/9, .1, 7.2, 0, .05, 0);
  plate(front, copper, 68.8, 148.8, .14, 7, 0, .60, 0, true);
  plate(front, graphite, 68.8, 148.8, .28, 7, 0, .81, 0, true);
  const adhesive = outline(71.6, 151.8, 8.4);
  adhesive.holes.push(outline(69.4, 149.4, 7.3));
  cut(seal, gasket, adhesive, .42, 0, .75, 0);
  disc(selfie, gasket, 2.5, 4.2, 0, 3, -70);
  disc(selfie, optic, 1.85, .3, 0, .74, -70);
  disc(panel, graphite, 1.42, .012, 0, -.006, -70);
  // The carrier fits between milled rails. Insulating antenna breaks
  // replace metal along each side, with curved returns at the ends.
  const half = shell.width / 2, end = shell.length / 2, corner = 9;
  const straight = end - corner, span = half - corner;
  for (const [i, side] of [-1, 1].entries()) {
    for (const [a,b] of [[-straight,-58],[-56.6,54],[55.4,straight]]) {
      box(rails[i], alloy, 2.3, 6.3, b-a, side*(half-1.15), 4.125, (a+b)/2);
    }
    for (const z of [-57.3,54.7]) box(antenna, graphite, 2.3, 6.3, 1.4, side*(half-1.15), 4.125, z);
    for (const sign of [-1,1]) {
      const start = Math.atan2(-sign,side) - Math.PI/4;
      const arc = new THREE.Shape();
      arc.absarc(0,0,corner,start,start+Math.PI/2,false);
      arc.absarc(0,0,corner-2.3,start+Math.PI/2,start,true);
      cut(rails[i], alloy, arc, 6.3, side*span, 4.125, sign*straight);
    }
    box(flex, copper, 1.65, .14, 89, side*31.38, 4.91, 14.5);
    box(flex, copper, 5.6, .14, 1.8, side*27.75, 4.91, 58);
    box(flex, gold, 1.6, 2.1, 1.6, side*26.2, 3.77, 58);
    box(flex, copper, .14, 1.6, 1.65, side*31.38, 4.04, -29.25);
    for (const z of [-23,51]) {
      const boss = outline(2.5, 2.5, 1.2);
      bore(boss,0,0,.62);
      cut(frame, alloy, boss, 4.5, side*33.24, 4.25, z);
      disc(rails[i], silver, 1.1, .38, side*33.24, 6.70, z);
    }
    for (const [z, length] of i ? [[-14,10]] : [[-36,21],[-14,10]]) {
      box(switches, copper, .32, 1.8, length+2, side*33, 4.2, z);
      disc(switches, silver, .84, 1.4, side*33.87, 4.2, z).rotation.z = Math.PI/2;
      box(keys[i], silver, .72, 2.28, length, side*(half+.36), 4.2, z);
    }
  }
  // Return the left antenna tail along the gap above the protection strip.
  box(flex, copper, 22.5, .14, 1.25, -20.2, 3.17, -30.45);
  box(flex, copper, 1.4, .14, 2.6, -9.65, 3.17, -32);
  box(flex, copper, 1.4, .14, 2.6, 31.35, 3.17, -30.5);
  box(frame, alloy, 2*span, 6.3, 2.3, 0, 4.125, -end+1.15);
  // Lower I/O board sits underneath the LRA, speaker and SIM reader.
  plate(port, ceramic, 56, 16.9, .68, 2, 0, 2.36, 64.8);
  box(haptic, alloy, 17, 3.9, 8, -16.6, 4.79, 60.75);
  box(haptic, graphite, 13, .14, 6, -16.6, 6.85, 60.75);
  box(speaker, graphite, 19, 4, 16.7, 17.6, 4.8, 65.4);
  box(speaker, gasket, 15, .15, 12, 17.6, 6.88, 65.4);
  box(port, silver, 14.2, 1.6, 9, -17.5, 4.4, 69.8);
  box(port, silver, 10, 3.4, 7, 0, 4.6, 71.2);
  // Port, tray, fastener and microphone openings are through-cuts.
  const wall = outline(span*2, 6.3, .1);
  const slot = (width: number, height: number, x: number, y: number) => {
    const path = outline(width, height, height*.45);
    wall.holes.push(new THREE.Path(path.getPoints().map(v => v.add(new THREE.Vector2(x, y-4.125)))));
  };
  slot(8.9, 2.95, 0, 4.6);
  slot(14.6, 1.9, -17.5, 4.4);
  for (const x of [-8, 8]) bore(wall, x, .475, .8);
  for (const x of [-26, 11, 13, 15, 17, 19, 21, 23, 25]) bore(wall, x, .475, .51);
  cut(frame, alloy, wall, 2.3, 0, 4.125, end-1.15).rotation.x = 0;
  box(port, gasket, 8.88, 2.9, .1, 0, 4.6, 74.77);
  box(port, gold, 6.1, .57, 1.7, 0, 4.6, 75.7);
  box(port, graphite, 13.6, 1.55, 2.6, -17.5, 4.4, 75.67);
  // Both fasteners share the flight and tightening angle. Spin each slot
  // about its own axis without issuing a separate draw per screw.
  const heads = new THREE.InstancedMesh(cylinder, silver, 2);
  const slots = new THREE.InstancedMesh(new THREE.BoxGeometry(.84, .15, .04), graphite, 2);
  heads.frustumCulled = slots.frustumCulled = false;
  screws.add(heads, slots);
  let lastTightening = -1;
  function tighten(arrival: number) {
    if (arrival === lastTightening) return;
    lastTightening = arrival;
    screws.visible = arrival > 0;
    if (!screws.visible) return;
    screws.position.set(0, 4.6, end - .28 + 2.4 * Math.max(0, 1 - arrival)/mm);
    const scale = ramp(arrival, 0, .24);
    for (let i = 0; i < 2; i++) {
      turn.position.set(i ? 8 : -8, 0, 0);
      turn.rotation.set(Math.PI/2, 0, 0);
      turn.scale.set(.71, .46, .71).multiplyScalar(scale);
      turn.updateMatrix();
      heads.setMatrixAt(i, turn.matrix);
      turn.position.z = .25 * scale;
      turn.rotation.set(0, 0, arrival * Math.PI * 3.5);
      turn.scale.setScalar(scale);
      turn.updateMatrix();
      slots.setMatrixAt(i, turn.matrix);
    }
    heads.instanceMatrix.needsUpdate = slots.instanceMatrix.needsUpdate = true;
  }

  // Only these narrow seams catch the studio light as the case closes.
  for (const [i, side] of [-1, 1].entries()) {
    box(rails[i], trim, .42, .16, 110, side*(half-.25), 7.36, -1);
  }

  for (const [parent, batch] of boxes) flush(parent, cube, batch);
  boxes.clear();
  if (!high) {
    // Collect after the prism and switch actuators have been rotated.
    for (const parent of [lenses, covers, folded, switches, ...rails]) {
      const batch: Batch = new Map();
      for (const child of [...parent.children]) {
        if (!(child instanceof THREE.Mesh) || child.geometry !== cylinder) continue;
        child.updateMatrix();
        collect(batch, child.material, child.matrix);
        parent.remove(child);
      }
      flush(parent, cylinder, batch);
    }
  }

  // Plated edge contacts in one draw.
  const pads = new THREE.InstancedMesh(new THREE.BoxGeometry(.55, .08, .74), gold, high ? 72 : 36);
  // Deterministic spiral trajectories. The contacts are independent in flight
  // but still share one geometry and one instance buffer in both directions.
  const contact = new THREE.Object3D();
  pads.frustumCulled = false;
  const paths = Array.from({ length: pads.count }, (_, i) => {
    const angle = 2.4 * i;
    const index = high ? i : 2*i;
    return {
      x: 6.5 + index % 24, z: [-71.1, -52, -31.2][Math.floor(index / 24)],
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
      contact.position.set(x + dx * t/mm, 3.06 + t * height/mm, z + dz * t/mm);
      contact.rotation.set(dz * t, dx * t, height * t);
      contact.scale.setScalar(1 + 1.7 * Math.sin(t * Math.PI));
      contact.updateMatrix();
      pads.setMatrixAt(i, contact.matrix);
    });
    pads.instanceMatrix.needsUpdate = true;
  }
  pcb.add(pads);

  const logo = new THREE.Texture(mark);
  logo.anisotropy = anisotropy;
  logo.colorSpace = THREE.SRGBColorSpace;
  logo.needsUpdate = true;
  const ink = new THREE.MeshBasicMaterial({ map: logo, transparent: true, toneMapped: false, depthWrite: false });
  const emblem = new THREE.Mesh(new THREE.PlaneGeometry(37, 16.65), ink);
  emblem.rotation.set(Math.PI/2, 0, Math.PI);
  emblem.position.y = -.02;
  panel.add(emblem);
  const etching = new THREE.Mesh(new THREE.PlaneGeometry(23, 10.35),
    new THREE.MeshBasicMaterial({ map: logo, color: 0x7c8595, transparent: true, opacity: .8, depthWrite: false }));
  etching.rotation.x = -Math.PI / 2;
  etching.position.set(0, shell.depth+.01, 12);
  back.add(etching);

  function part(layer: THREE.Group, arrival: number, y: number, dx: number, dy: number, dz: number) {
    // Limit the compression stroke to micrometres on thin laminations.
    const t = (1 - arrival) * (arrival > 1 ? .01 : 1);
    layer.visible = arrival > 0;
    // Ease distant parts into view, including on ultra-wide viewports where
    // the fixed camera can see the start of an approach.
    layer.scale.setScalar(ramp(arrival, 0, .08));
    layer.position.set(dx * t/mm, (y + dy * t)/mm, dz * t/mm);
    layer.rotation.set(.07 * dz * t, .1 * dx * t, .06 * dy * t);
  }
  const enclosed = [pcb, cell, cooling, spreader, tab, coil, sensor, folded, speaker, haptic, flex, switches];
  return {
    body, focus,
    assemble(p: Pose) {
      const lift = 1 - p.close;
      const highlight = Math.sin(Math.PI * (p.cover || Math.min(1, p.frame)));
      if (trim instanceof THREE.MeshStandardMaterial) trim.roughness = .3 - .17 * highlight;
      else trim.color.setScalar(.68 + .32 * highlight);
      const boardLift = .46 * lift;
      // Keep the internals registered once seated. Lift the camera separately
      // until the OIS stack closes and the lens glass is in place.
      const cameraLift = boardLift + .98 * (1 - ramp(p.glass, 0, 1));
      part(pcb, p.board, boardLift, -6, -4, -8);
      socket.color.setRGB(.72 + p.glint, .4 + .55 * p.glint, .14 + .24 * p.glint);
      part(ram, p.memory, 0, 1.4, 3.6, -3);
      part(flashChip, p.storage, 0, -2, 4.2, 1.4);
      part(regulators, p.powerIC, 0, 3.4, 1.8, .45);
      part(cooling, p.cooling, boardLift, .4, -3, -2);
      part(spreader, p.spreader, boardLift, 1.4, 3, -1.2);
      part(shields, p.shields, 0, 1, 2, 1);
      part(frame, p.tray, boardLift, 0, -7, 3);
      part(cell, p.battery, boardLift, 4, 1, 6);
      part(coil, p.wireless, boardLift, -1, 2.6, 1);
      coil.rotation.y = .82 * (1 - p.wireless);
      part(tab, p.connector, boardLift, 0, 1.6, 0);
      part(sensor, p.sensor, boardLift, -2.2, 4.5, -4);
      part(folded, p.prism, boardLift, 4.6, .7, -1.3);
      part(lenses, p.cameras, cameraLift, -2, 3.1, -.8);
      part(covers, p.glass, 0, -3.4, 2.2, -1.5);
      part(speaker, p.speaker, boardLift, 4.1, 2, 1.9);
      part(haptic, p.haptic, boardLift, -4, .8, 2.3);
      part(port, p.port, boardLift, 0, .7, 5);
      part(antenna, p.antenna, boardLift, 0, 4, 0);
      part(flex, p.flex, boardLift, 1.1, 3.8, 0);
      rails.forEach((rail, i) => part(rail, p.frame, boardLift, i ? 4 : -4, 0, 0));
      part(switches, p.switches, boardLift, 0, 3, 0);
      keys.forEach((key, i) => part(key, p.keys, boardLift, i ? 3 : -3, 0, 0));
      part(seal, p.seal, boardLift, 0, -1.4, 0);
      // Hinge at the long edge, then compress the seal as the display lands.
      const open = Math.max(0, 1 - p.display);
      const hinge = open * 1.05;
      front.visible = p.display > 0;
      front.rotation.z = hinge;
      front.position.set(half * (1 - Math.cos(hinge)), -half * Math.sin(hinge) - 4 * open/mm, 0);
      part(selfie, p.selfie, 0, 0, 2, 0);
      part(panel, p.bezel, 0, 0, -.22, 0);
      const slide = 1 - ramp(p.cover, 0, .54);
      back.visible = p.cover > 0;
      back.position.set(0, 5.4 * Math.max(0, 1 - p.cover)/mm, -10 * slide/mm);
      back.rotation.x = -.5 * slide;
      // Recomputed by part() above on every scrub, including reverse.
      if (!high && p.cover >= 1) {
        for (const layer of enclosed) layer.visible = false;
      }
      tighten(p.screws);
      flyContacts(p.contacts);
      barrel.visible = p.optics > 0;
      barrel.scale.setScalar(ramp(p.optics, 0, .2));
      rings.forEach((ring, i) => { ring.position.y = (.06 + .115 * i) * p.optics/mm; });
      iris.position.y = .34 * p.optics/mm;
      iris.rotation.y = 1.4 * p.optics;
      element.position.y = .52 * p.optics/mm;
      ink.opacity = p.power;
      if (screen instanceof THREE.MeshBasicMaterial) screen.color.lerpColors(asleep, awake, p.power);
      else screen.emissiveIntensity = .86 * p.power;
    },
    dispose() {
      ceramic.map?.dispose();
      body.traverse(object => { if (object instanceof THREE.InstancedMesh) object.dispose(); });
      logo.dispose();
    },
  };
}

import * as THREE from 'three';
import { joint, joints, lockPhase, pose, ramp, type Joint } from './choreography';
import { mm, shell, sheet, soc, tiles, type Tile } from './handsetLayout';

// The atlas contains premultiplied display colours. One lookup per fragment,
// including the scan at contact. No full-screen compositing or blur pass.
function plane(atlas: THREE.Texture, name: Tile, order: number) {
  const [u, v, w, h, x, z] = tiles[name];
  const geometry = new THREE.PlaneGeometry(w * mm, h * mm);
  const material = new THREE.ShaderMaterial({
    uniforms: {
      atlas: { value: atlas },
      tile: { value: new THREE.Vector4(u / sheet, 1 - (v + h) / sheet, w / sheet, h / sheet) },
      scan: { value: 0 },
      alpha: { value: 1 },
    },
    vertexShader: `
      varying vec2 point;
      void main() {
        point = uv;
        gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.);
      }`,
    fragmentShader: `
      uniform sampler2D atlas;
      uniform vec4 tile;
      uniform float scan, alpha;
      varying vec2 point;
      void main() {
        vec4 paint = texture2D(atlas, tile.xy + point * tile.zw);
        float distanceToScan = abs(1.08 - 1.16 * scan - point.y);
        float pulse = 1. - smoothstep(.002, .062, distanceToScan);
        paint.rgb = mix(paint.rgb, vec3(.75, .89, 1.) * paint.a, pulse * .88);
        gl_FragColor = paint * alpha;
      }`,
    premultipliedAlpha: true, transparent: true, depthWrite: false,
    side: THREE.DoubleSide, forceSinglePass: true,
  });
  const mesh = new THREE.Mesh(geometry, material);
  mesh.name = name;
  mesh.renderOrder = order;
  mesh.position.set(x * mm, -z * mm, 0);
  return mesh;
}

type Panel = ReturnType<typeof plane>;
function show(mesh: Panel, opacity: number, scan = 0) {
  mesh.visible = opacity > .001;
  mesh.material.uniforms.alpha.value = opacity;
  mesh.material.uniforms.scan.value = scan;
}

// Offsets along the shared normal in scene units. A small relative offset
// remains after locking, until the glass becomes opaque.
const planes = [
  ['oled',   -3.25, -.15],
  ['frame',  -1.45, -.10],
  ['board',  -1.28, -.06],
  ['battery', 1.95, -.04],
  ['ports',  -1.98, -.02],
  ['thermal', 1.50,  .01],
  ['camera',  1.96,  .04],
  ['coil',    1.38,  .06],
  ['optics',  2.67,  .10],
  ['back',    3.26,  .15],
] as const satisfies readonly [Joint & Tile, number, number][];

// A thin continuous edge keeps the phone visible as it turns through 90°.
// Only the perimeter has triangles. Both faces come from the atlas.
function rim() {
  const positions: number[] = [];
  const r = 9;
  for (let i = 0; i < 4; i++) {
    const x = (i === 0 || i === 3 ? 1 : -1) * (shell.width / 2 - r);
    const y = (i < 2 ? 1 : -1) * (shell.length / 2 - r);
    for (let j = 0; j <= 6; j++) {
      const a = i * Math.PI / 2 + j * Math.PI / 12;
      for (const side of [-1, 1]) positions.push((x + Math.cos(a)*r)*mm, (y + Math.sin(a)*r)*mm, side*shell.depth*mm/2);
    }
  }
  const indices = [];
  const count = positions.length / 3;
  for (let i = 0; i < count; i += 2) {
    const a = (i+2) % count;
    indices.push(i, a, i+1, a, a+1, i+1);
  }
  const geometry = new THREE.BufferGeometry();
  geometry.setAttribute('position', new THREE.Float32BufferAttribute(positions, 3));
  geometry.setIndex(indices);
  geometry.computeVertexNormals();
  return new THREE.Mesh(geometry, new THREE.MeshMatcapMaterial({ color: 0x879cb9, transparent: true, depthWrite: false }));
}

function registrationLines() {
  const points = [];
  for (const x of [-1.21, 1.21]) for (const y of [-2.79, 2.79]) points.push(x,y,-1, x,y,1);
  const geometry = new THREE.BufferGeometry();
  geometry.setAttribute('position', new THREE.Float32BufferAttribute(points, 3));
  const guides = new THREE.LineSegments(geometry, new THREE.LineDashedMaterial({
    color: 0x317dea, transparent: true, depthWrite: false, dashSize: .034, gapSize: .032,
  }));
  guides.computeLineDistances();
  return guides;
}

export function phone(image: HTMLImageElement, high: boolean) {
  const atlas = new THREE.Texture(image);
  atlas.premultiplyAlpha = true;
  atlas.anisotropy = high ? 4 : 1;
  atlas.needsUpdate = true;
  const body = new THREE.Group();
  const guides = registrationLines();
  guides.name = 'guides';
  const edge = rim();
  edge.name = 'rim';
  const front = plane(atlas, 'front', 30);
  const mark = plane(atlas, 'mark', 31);
  front.rotation.y = mark.rotation.y = Math.PI;
  front.position.z = -shell.depth * mm / 2;
  mark.position.z = front.position.z - .002;
  mark.scale.setScalar(.39);
  const layers = planes.map(([name, offset, depth], i) => {
    const mesh = plane(atlas, name, 10 + i);
    return { name, mesh, offset, depth };
  });
  const dies = (['pins', 'substrate', 'interposer', 'die'] as const)
    .map((name, i) => plane(atlas, name, 16 + i));
  body.add(guides, ...layers.map(layer => layer.mesh), ...dies, edge, front, mark);

  function assemble(p: number, state = pose(p)) {
    const { hologram, dock, spread, solid, turn, power } = state;
    body.visible = hologram > 0;
    if (!body.visible) return;
    const rear = turn < .5;
    const stack = 1 - ramp(p, .712, .774);
    for (const { name, mesh, offset, depth } of layers) {
      const [start, end] = joints[name];
      const free = 1 - joint(p, start, end);
      const reveal = ramp(p, Math.max(.322, start - .227), Math.max(.36, start - .09));
      mesh.position.z = depth + offset * free;
      mesh.rotation.y = -.07 * free;
      const alpha = name === 'back' ? (rear ? .51 + .49 * solid : 0) : stack;
      show(mesh, reveal * alpha, lockPhase(p, name));
    }
    dies.forEach((mesh, i) => {
      const scale = THREE.MathUtils.lerp(.94 - (i % 2) * .1, soc.width / 76, dock);
      mesh.scale.setScalar(2 * scale);
      mesh.position.set(soc.x * mm * dock, -soc.z * mm * dock,
        (i - 1.5) * (.19 * (1 - dock) + .86 * state.layers) + .32 * Math.sin(dock*Math.PI));
      show(mesh, hologram * (1 - ramp(p, .413, .458)), lockPhase(p, 'dock'));
    });
    guides.visible = spread > 0;
    guides.scale.z = 3.26 * (1 - ramp(p, .585, .72));
    guides.material.opacity = .8 * spread;
    edge.visible = solid > 0;
    edge.material.opacity = solid;
    show(front, rear ? 0 : 1);
    show(mark, power);
  }

  return { body, assemble, dispose: () => atlas.dispose() };
}

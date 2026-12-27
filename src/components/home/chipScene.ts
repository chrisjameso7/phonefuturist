import { pose, ramp } from './choreography';
import { phone } from './phone';
import * as THREE from 'three';
import { RoundedBoxGeometry } from 'three/addons/geometries/RoundedBoxGeometry.js';
import { contactShadow } from './chipStudio';
import { bufferSize, heroProfile, type LiveTier } from './quality';

export function createChip(gl: WebGL2RenderingContext, tier: LiveTier, sheet: HTMLImageElement,
  die: HTMLImageElement) {
  const high = tier === 'high';
  const profile = heroProfile(tier);
  const renderer = new THREE.WebGLRenderer({ canvas: gl.canvas, context: gl, alpha: true });
  renderer.debug.onShaderError = () => { throw new Error('Unsupported shader'); };
  const scene = new THREE.Scene();
  const camera = new THREE.OrthographicCamera(-1, 1, 1, -1, .1, 100);
  camera.position.z = 30;
  const rig = new THREE.Group();
  const chip = new THREE.Group();
  chip.rotation.x = Math.PI / 2;
  const shadow = contactShadow();
  const handset = phone(sheet, high);
  scene.add(rig);
  rig.add(chip, handset.body);
  chip.add(shadow);
  const stack = Array.from({ length: 4 }, () => new THREE.Group());
  chip.add(...stack);
  const steel = new THREE.MeshMatcapMaterial({ color: 0xb7c5dc });
  const ceramic = new THREE.MeshMatcapMaterial({ color: 0x111c30 });
  const glass = new THREE.MeshMatcapMaterial({ color: 0x073d92 });
  function layer(width: number, height: number, y: number, material: THREE.Material) {
    const shape = new RoundedBoxGeometry(width, height, width, profile.bevel, Math.min(height / 2, .055));
    const mesh = new THREE.Mesh(shape, material);
    mesh.position.y = y;
    stack[y < -.21 ? 0 : y < -.1 ? 1 : y < .06 ? 2 : 3].add(mesh);
  }
  layer(2.62, .13, -.315, ceramic);
  layer(2.62, .035, -.237, steel);
  layer(2.48, .065, -.19, glass);
  layer(2.42, .04, -.14, steel);
  layer(2.23, .17, -.04, ceramic);
  layer(2.49, .045, .062, glass);
  layer(2.55, .165, .16, steel);
  layer(2.39, .09, .28, ceramic);

  // Keep both animated banks. Subpixel chamfers cost nine times as many triangles.
  const copper = new THREE.MeshMatcapMaterial({ color: 0xf1aa60 });
  const contacts = new THREE.InstancedMesh(
    high ? new RoundedBoxGeometry(.067, .094, .235, 1, .017) : new THREE.BoxGeometry(.067, .094, .235), copper, 80,
  );
  const bumps = new THREE.InstancedMesh(contacts.geometry, copper, 80);
  const pin = new THREE.Object3D();
  for (let i = 0; i < 160; i++) {
    const inner = i >= 80;
    const angle = Math.floor((i % 80) / 20) * Math.PI / 2;
    pin.rotation.y = angle;
    if (inner) pin.scale.set(.75, 1.7, .32);
    pin.position.set(((i % 20) - 9.5) * .115, inner ? -.04 : -.312, inner ? 1.15 : 1.343)
      .applyAxisAngle(THREE.Object3D.DEFAULT_UP, angle);
    pin.updateMatrix();
    if (inner) bumps.setMatrixAt(i - 80, pin.matrix);
    else contacts.setMatrixAt(i, pin.matrix);
  }
  stack[0].add(contacts);
  stack[1].add(bumps);

  const lid = new THREE.Texture(die);
  lid.colorSpace = THREE.SRGBColorSpace;
  lid.anisotropy = high ? 4 : 1;
  lid.needsUpdate = true;
  const silicon = new THREE.MeshMatcapMaterial({ map: lid });
  const face = new THREE.Mesh(new THREE.PlaneGeometry(2.29, 2.29), silicon);
  face.rotation.x = -Math.PI / 2;
  face.position.y = .326;
  stack[3].add(face);

  const surfaces = [ceramic, steel, glass, copper, silicon];
  for (const material of surfaces) material.transparent = true;

  let width = 0, height = 0;
  let firstFrame = true;
  return {
    resize(w: number, h: number, scale = 1, limited = false) {
      width = w;
      height = h;
      const [pixelsX, pixelsY] = bufferSize(limited ? 'mobileLite' : tier, w, h, devicePixelRatio, scale, tier === 'mobile');
      if (gl.canvas.width !== pixelsX || gl.canvas.height !== pixelsY) renderer.setSize(pixelsX, pixelsY, false);
    },
    render(seconds: number, progress: number, x: number, y: number, unit: number) {
      const p = pose(progress);
      // Screen-space units keep the chip registered with the hero slot and
      // permit a continuous handoff from the solid stack to the four baked die layers.
      const idle = 1 - p.escape;
      const float = Math.sin(seconds * 1.15);
      const travel = ramp(progress, .275, .406);
      const roll = -.14 * p.escape + .21 * p.turn;
      const pitch = -1.02 + .34 * p.escape + .26 * travel + .37 * p.solid;
      const yaw = .69 * travel + .16 * p.spread - .38 * p.solid + (Math.PI - .62) * p.turn;
      rig.rotation.set(pitch + .032 * idle * Math.sin(seconds * .8), yaw,
        roll, 'ZXY');
      rig.rotateZ(idle * (-.56 + .20 * Math.sin(seconds * .51)));
      const fit = Math.min(unit, width / 9.65, height / 11);
      const size = THREE.MathUtils.lerp(unit, fit, ramp(progress, .31, .395) * (1 - ramp(progress, .721, .782)));
      rig.scale.setScalar(size);
      rig.position.set(x - width / 2, height / 2 - y, 0);
      camera.left = -width / 2;
      camera.right = width / 2;
      camera.top = height / 2;
      camera.bottom = -height / 2;
      camera.position.z = size * 6;
      camera.far = size * 12;
      camera.updateProjectionMatrix();

      chip.visible = p.separation < 1;
      if (chip.visible) {
        for (const material of surfaces) material.opacity = 1 - p.separation;
        chip.position.z = (.06 + .095 * float) * idle;
        stack.forEach((layer, i) => { layer.position.y = (i - 1.5) * .86 * p.layers; });
        shadow.position.y = -.49 - 1.2 * p.layers;
        // Retire the contact plane before the four package layers fade in.
        shadow.visible = progress < .155;
        shadow.material.opacity = (.32 - .06 * float) * (1 - ramp(progress, .12, .155));
      }
      handset.assemble(progress, p);
      renderer.render(scene, camera);
      if ((firstFrame && !renderer.info.render.calls) || gl.isContextLost()) throw new Error('No WebGL frame');
      if (firstFrame && gl.getError() !== gl.NO_ERROR) throw new Error('WebGL setup failed');
      firstFrame = false;
    },
    dispose() {
      const geometries = new Set<THREE.BufferGeometry>();
      const materials = new Set<THREE.Material>();
      scene.traverse(object => {
        if (object instanceof THREE.Mesh || object instanceof THREE.LineSegments) {
          geometries.add(object.geometry);
          materials.add(object.material);
        }
      });
      geometries.forEach(geometry => geometry.dispose());
      contacts.dispose();
      bumps.dispose();
      handset.dispose();
      materials.forEach(material => material.dispose());
      shadow.material.map?.dispose();
      lid.dispose();
      renderer.dispose();
    },
  };
}

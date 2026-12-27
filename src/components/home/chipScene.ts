import { pose, ramp } from './choreography';
import { mm, shell, soc } from './handsetLayout';
import { phone } from './phone';
import * as THREE from 'three';
import { RoundedBoxGeometry } from 'three/addons/geometries/RoundedBoxGeometry.js';
import { contactShadow, studioMap } from './chipStudio';
import { bufferSize, heroProfile, type LiveTier } from './quality';
import { sharpening } from './sharpen';

export function createChip(gl: WebGL2RenderingContext, tier: LiveTier, mark: HTMLImageElement,
  die: HTMLImageElement, maps?: { satin: HTMLImageElement; board: HTMLImageElement }) {
  const high = tier === 'high';
  const profile = heroProfile(tier);
  // MSAA and the power preference belong to the existing WebGL2 context.
  const renderer = new THREE.WebGLRenderer({ canvas: gl.canvas, context: gl, alpha: true });
  renderer.debug.onShaderError = () => { throw new Error('Unsupported shader'); };
  const anisotropy = high ? renderer.capabilities.getMaxAnisotropy() : 1;
  const sharpen = high ? sharpening(renderer) : undefined;
  renderer.outputColorSpace = THREE.SRGBColorSpace;
  renderer.toneMapping = THREE.ACESFilmicToneMapping;
  renderer.shadowMap.enabled = high;
  renderer.shadowMap.type = THREE.PCFShadowMap;
  const scene = new THREE.Scene();
  const azimuth = Math.atan2(5, 8);
  const camera = new THREE.PerspectiveCamera(35, 1, .08, 240);
  const direction = new THREE.Vector3(5, 5.8, 8).normalize();
  camera.position.copy(direction);
  camera.lookAt(0, 0, 0);
  const chip = new THREE.Group();
  const shadow = contactShadow();
  const studio = high ? studioMap(renderer) : undefined;
  scene.environment = studio?.texture ?? null;
  scene.environmentIntensity = .65;
  const fill = new THREE.HemisphereLight(0xe3eeff, 0x65779b, 1.3);
  const key = new THREE.DirectionalLight(0xfff8ef, 2.6);
  key.position.set(-4, 6, 3);
  key.castShadow = high;
  Object.assign(key.shadow.camera, { left: -4, right: 4, top: 4, bottom: -4, near: 1, far: 16 });
  key.shadow.camera.updateProjectionMatrix();
  key.shadow.mapSize.set(1024, 1024);
  key.shadow.normalBias = .012;
  key.shadow.radius = 3;
  const rim = new THREE.DirectionalLight(0xabcaff, 3);
  rim.position.set(3, 2, -4);
  const focus = new THREE.Vector3();
  const rig = new THREE.Group();
  scene.add(rig, shadow);
  if (high) scene.add(fill, key, rim);
  const stack = Array.from({ length: 4 }, () => new THREE.Group());
  chip.add(...stack);

  // The 2K brushed map packs tangent normals, roughness (G) and metal mask
  // (B) into a single linear WebP shared across all machined surfaces.
  const grain = maps ? new THREE.Texture(maps.satin) : null;
  if (grain) {
    grain.anisotropy = anisotropy;
    grain.wrapS = grain.wrapT = THREE.RepeatWrapping;
    grain.needsUpdate = true;
  }
  const handset = phone(high, mark, grain, anisotropy, maps?.board);
  rig.add(chip, handset.body);
  const steel = high
    ? new THREE.MeshStandardMaterial({ color: 0xb7c5dc, metalness: .85, roughness: .54, roughnessMap: grain, normalMap: grain })
    : new THREE.MeshMatcapMaterial({ color: 0xb7c5dc });
  const ceramic = high
    ? new THREE.MeshStandardMaterial({ color: 0x111c30, roughness: .45, metalness: .35 })
    : new THREE.MeshMatcapMaterial({ color: 0x111c30 });
  const glass = high
    ? new THREE.MeshPhysicalMaterial({ color: 0x073d92, roughness: .22, clearcoat: .6 })
    : new THREE.MeshMatcapMaterial({ color: 0x073d92 });
  function layer(width: number, height: number, y: number, material: THREE.Material) {
    const shape = new RoundedBoxGeometry(width, height, width, profile.bevel, Math.min(height / 2, .055));
    const mesh = new THREE.Mesh(shape, material);
    mesh.position.y = y;
    mesh.castShadow = mesh.receiveShadow = high;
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
  const copper = high ? new THREE.MeshPhysicalMaterial({
    color: 0xf1aa60, metalness: .88, roughness: .58,
    anisotropy: .55, normalMap: grain, roughnessMap: grain,
  }) : new THREE.MeshMatcapMaterial({ color: 0xf1aa60 });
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
  lid.anisotropy = anisotropy;
  lid.needsUpdate = true;
  const silicon = high ? new THREE.MeshPhysicalMaterial({
    map: lid, normalMap: grain, normalScale: new THREE.Vector2(.12, .12), metalness: .36, roughness: .44, clearcoat: .22, clearcoatRoughness: .35,
    iridescence: .16, iridescenceThicknessRange: [180, 320],
  }) : new THREE.MeshMatcapMaterial({ map: lid });
  const face = new THREE.Mesh(new THREE.PlaneGeometry(2.29, 2.29), silicon);
  face.rotation.x = -Math.PI / 2;
  face.position.y = .326;
  stack[3].add(face);

  function lightStudio() {
    const dark = document.documentElement.dataset.theme === 'dark';
    renderer.toneMappingExposure = dark ? 1.07 : .97;
    fill.intensity = dark ? 1.65 : 1.3;
    rim.intensity = dark ? 3.6 : 3;
  }
  lightStudio();
  window.addEventListener('pf:theme-change', lightStudio);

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
      // Orbit around the primary optic, then look almost parallel to the
      // chassis as the plates seat. Keep the actual lighting fixed in the studio.
      const upright = ramp(progress, .679, .779);
      const yaw = -.17 * p.escape + .73 * p.macro - .81 * p.orbit + 1.4 * upright;
      rig.rotation.set(.85 * upright + 1.01 * p.macro - .45 * p.edge, azimuth, 0, 'YXZ');
      rig.rotateY(yaw - azimuth);
      rig.rotateZ(Math.PI * p.turn);

      // Long lens for the poster match, short dolly for depth as parts fly in.
      // Shift the frustum rather than panning away from the hero's CSS anchor.
      const dolly = ramp(progress, .29, .385) * (1 - ramp(progress, .69, .78));
      const distance = 1 / (1 / 180 + dolly / 15 + p.macro / 4);
      camera.position.copy(direction).multiplyScalar(distance);
      // Follow the socket through the click, pan to the camera, then
      // pull back to show the connectors and the display hinge.
      const socket = ramp(progress, .307, .38) * (1 - ramp(progress, .4, .472));
      focus.set(soc.x * mm, .46, soc.z * mm).applyQuaternion(rig.quaternion);
      camera.position.addScaledVector(focus, socket);
      focus.copy(handset.focus).applyQuaternion(rig.quaternion);
      const aim = ramp(progress, .46, .516) * (1 - ramp(progress, .52, .573));
      camera.position.addScaledVector(focus, aim);
      unit *= (1 + 1.55 * socket) * Math.pow(5.9, p.macro) * (1 - .1 * p.edge);
      y += unit * .16 * p.cameras * (1 - p.close) * (1 - p.macro);
      // Preserve depth precision for sub-millimetre laminations in long shots.
      camera.near = Math.max(.08, distance - 22);
      camera.fov = THREE.MathUtils.radToDeg(2 * Math.atan(height / (2 * unit * distance)));
      camera.setViewOffset(width, height, width / 2 - x, height / 2 - y, width, height);
      chip.visible = high || p.cover < 1;
      handset.body.visible = progress > .28;
      if (handset.body.visible) handset.assemble(p);

      const float = Math.sin(seconds * 1.15);
      const idle = 1 - p.escape;
      // Register the base of the same hero mesh on the board's contact plane.
      const dock = Math.min(1, p.dock);
      const packageY = soc.height * mm / (.38 + .326);
      const seat = (soc.base - shell.depth / 2) * mm + .38 * packageY + .46 * (1 - p.close);
      // Keep the loose package above the incoming PCB until the socket is level.
      const clearance = 1.46 * ramp(progress, .29, .335) * (1 - ramp(progress, .335, .378));
      chip.position.set(soc.x * mm * dock, (.06 + .095 * float) * idle + seat * dock + clearance + .65 * Math.sin(Math.PI * dock), soc.z * mm * dock);
      chip.scale.setScalar(THREE.MathUtils.lerp(1, soc.width * mm / 2.921, dock));
      chip.scale.y = THREE.MathUtils.lerp(1, packageY, dock);
      chip.rotation.y = idle * .20 * Math.sin(seconds * .51);
      chip.rotation.x = idle * .032 * Math.sin(seconds * .8);
      stack.forEach((layer, i) => { layer.position.y = (i - 1.5) * .78 * p.layers; });
      contacts.position.y = -.54 * p.layers;
      bumps.position.y = -.35 * p.layers;
      shadow.rotation.z = chip.rotation.y;
      shadow.position.y = -.49 - 1.2 * p.layers;
      shadow.material.opacity = (.32 - .06 * float) * idle;
      shadow.visible = idle > 0;
      renderer.render(scene, camera);
      if ((firstFrame && !renderer.info.render.calls) || gl.isContextLost()) throw new Error('No WebGL frame');
      if (renderer.info.render.calls) sharpen?.draw(x / width, y / height);
      if (firstFrame && gl.getError() !== gl.NO_ERROR) throw new Error('WebGL setup failed');
      firstFrame = false;
    },
    dispose() {
      window.removeEventListener('pf:theme-change', lightStudio);
      const geometries = new Set<THREE.BufferGeometry>();
      const materials = new Set<THREE.Material>();
      scene.traverse(object => {
        if (object instanceof THREE.Mesh) {
          geometries.add(object.geometry);
          materials.add(object.material);
        }
      });
      geometries.forEach(geometry => geometry.dispose());
      contacts.dispose();
      bumps.dispose();
      handset.dispose();
      materials.forEach(material => material.dispose());
      key.shadow.dispose();
      grain?.dispose();
      shadow.material.map?.dispose();
      studio?.dispose();
      lid.dispose();
      sharpen?.dispose();
      renderer.dispose();
    },
  };
}

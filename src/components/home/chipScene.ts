import * as THREE from 'three';
import { RoundedBoxGeometry } from 'three/addons/geometries/RoundedBoxGeometry.js';
import { contactShadow, grainMap, studioMap } from './chipStudio';
import { heroProfile, type HeroTier } from './quality';

// Paint the fine details on the chip lid once.
function texture(size: number, paint: (ctx: CanvasRenderingContext2D) => void) {
  const surface = document.createElement('canvas');
  surface.width = surface.height = size;
  const ctx = surface.getContext('2d')!;
  ctx.scale(size / 1024, size / 1024);
  paint(ctx);
  const map = new THREE.CanvasTexture(surface);
  map.colorSpace = THREE.SRGBColorSpace;
  return map;
}

function drawLid(ctx: CanvasRenderingContext2D, mark: HTMLImageElement) {
  ctx.fillStyle = '#0a1831';
  ctx.fillRect(0, 0, 1024, 1024);
  // Vary the wafer finish across etched blocks without a painted highlight.
  for (let row = 0; row < 12; row++) {
    for (let col = 0; col < 12; col++) {
      const strength = (row * 7 + col * 3) % 5;
      ctx.fillStyle = `rgba(68, 110, 160, ${strength * .027})`;
      ctx.fillRect(164 + col * 58, 164 + row * 58, 56, 56);
    }
  }
  ctx.strokeStyle = '#91a6bf';
  ctx.lineWidth = 3;
  ctx.strokeRect(12, 12, 1000, 1000);
  ctx.strokeStyle = '#7992b688';
  ctx.strokeRect(106, 106, 812, 812);
  ctx.translate(512, 512);
  for (let side = 0; side < 4; side++) {
    ctx.rotate(Math.PI / 2);
    for (let i = -22; i <= 22; i++) {
      ctx.fillStyle = i % 4 ? '#6786b6' : '#d9b581';
      ctx.fillRect(i * 18 - 4, -476, 8, i % 4 ? 22 : 40);
    }
    ctx.fillStyle = '#dbbf99';
    ctx.fillRect(-472, -472, 34, 34);
    ctx.fillRect(-370, -370, 70, 5);
    ctx.fillRect(-370, -370, 5, 70);
  }
  // The shallow inset and fine scribe marks remain legible at small sizes.
  ctx.strokeStyle = '#334764';
  ctx.lineWidth = 2;
  ctx.strokeRect(-352, -352, 704, 704);
  ctx.drawImage(mark, -324, -146, 648, 292);
}

export function createChip(gl: WebGL2RenderingContext, tier: Exclude<HeroTier, 'low'>, mark: HTMLImageElement) {
  const high = tier === 'high';
  const profile = heroProfile(tier);
  // MSAA and the power preference belong to the existing WebGL2 context.
  const renderer = new THREE.WebGLRenderer({ canvas: gl.canvas, context: gl, alpha: true });
  renderer.outputColorSpace = THREE.SRGBColorSpace;
  renderer.toneMapping = THREE.ACESFilmicToneMapping;
  renderer.shadowMap.enabled = high;
  renderer.shadowMap.type = THREE.PCFShadowMap;
  const scene = new THREE.Scene();
  const camera = new THREE.OrthographicCamera(-3.6, 3.6, 1.8, -1.8, .1, 30);
  camera.position.set(5, 5.8, 8);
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
  Object.assign(key.shadow.camera, { left: -2, right: 2, top: 2, bottom: -2, near: 4, far: 12 });
  key.shadow.camera.updateProjectionMatrix();
  key.shadow.mapSize.set(512, 512);
  key.shadow.normalBias = .012;
  key.shadow.radius = 3;
  const rim = new THREE.DirectionalLight(0xabcaff, 3);
  rim.position.set(3, 2, -4);
  scene.add(chip, shadow, fill, key, rim);

  const grain = high ? grainMap() : null;
  const alloy = (color: number) => new THREE.MeshStandardMaterial({
    color, metalness: high ? .85 : .52, roughness: high ? .54 : .32, roughnessMap: grain, normalMap: grain,
  });
  const steel = alloy(0xb7c5dc);
  const ceramic = new THREE.MeshStandardMaterial({ color: 0x111c30, roughness: .45, metalness: .35 });
  const glass = new THREE.MeshPhysicalMaterial({ color: 0x073d92, roughness: .22, clearcoat: high ? .6 : 0 });
  function layer(width: number, height: number, y: number, material: THREE.Material) {
    const shape = new RoundedBoxGeometry(width, height, width, profile.bevel, Math.min(height / 2, .055));
    const mesh = new THREE.Mesh(shape, material);
    mesh.position.y = y;
    mesh.castShadow = mesh.receiveShadow = high;
    chip.add(mesh);
  }
  layer(2.62, .13, -.315, ceramic);
  layer(2.62, .035, -.237, steel);
  layer(2.48, .065, -.19, glass);
  layer(2.42, .04, -.14, steel);
  layer(2.23, .17, -.04, ceramic);
  layer(2.49, .045, .062, glass);
  layer(2.55, .165, .16, steel);
  layer(2.39, .09, .28, ceramic);

  // Four banks of copper contacts, with a second row of interposer bumps on high.
  const copper = new THREE.MeshPhysicalMaterial({
    color: 0xf1aa60, metalness: high ? .88 : .52, roughness: high ? .58 : .34,
    anisotropy: high ? .55 : 0, normalMap: grain, roughnessMap: grain,
  });
  const contacts = new THREE.InstancedMesh(
    new RoundedBoxGeometry(.067, .094, .235, 1, .017), copper, high ? 160 : 80,
  );
  const pin = new THREE.Object3D();
  for (let i = 0; i < contacts.count; i++) {
    const inner = i >= 80;
    const angle = Math.floor((i % 80) / 20) * Math.PI / 2;
    pin.rotation.y = angle;
    if (inner) pin.scale.set(.75, 1.7, .32);
    pin.position.set(((i % 20) - 9.5) * .115, inner ? -.04 : -.312, inner ? 1.15 : 1.343)
      .applyAxisAngle(THREE.Object3D.DEFAULT_UP, angle);
    pin.updateMatrix();
    contacts.setMatrixAt(i, pin.matrix);
  }
  chip.add(contacts);

  const lid = texture(profile.textureSize, ctx => drawLid(ctx, mark));
  lid.anisotropy = Math.min(8, renderer.capabilities.getMaxAnisotropy());
  const silicon = new THREE.MeshPhysicalMaterial({
    map: lid, metalness: .36, roughness: .44, clearcoat: high ? .22 : 0, clearcoatRoughness: .35,
    iridescence: high ? .16 : 0, iridescenceThicknessRange: [180, 320],
  });
  const face = new THREE.Mesh(new THREE.PlaneGeometry(2.29, 2.29), silicon);
  face.rotation.x = -Math.PI / 2;
  face.position.y = .326;
  chip.add(face);

  function lightStudio() {
    const dark = document.documentElement.dataset.theme === 'dark';
    renderer.toneMappingExposure = dark ? 1.07 : .97;
    fill.intensity = dark ? 1.65 : 1.3;
    rim.intensity = dark ? 3.6 : 3;
  }
  lightStudio();
  window.addEventListener('pf:theme-change', lightStudio);

  return {
    resize(width: number) {
      const pixels = Math.min(1600, Math.round(width * Math.min(devicePixelRatio, profile.pixelRatio)));
      renderer.setSize(pixels, Math.round(pixels / 2), false);
    },
    render(seconds: number) {
      const float = Math.sin(seconds * 1.15);
      chip.position.y = .06 + .095 * float;
      chip.rotation.y = .20 * Math.sin(seconds * .51);
      chip.rotation.x = .032 * Math.sin(seconds * .8);
      shadow.rotation.z = chip.rotation.y;
      shadow.material.opacity = .32 - .06 * float;
      renderer.render(scene, camera);
    },
    dispose() {
      window.removeEventListener('pf:theme-change', lightStudio);
      const materials = new Set<THREE.Material>();
      scene.traverse(object => {
        if (object instanceof THREE.Mesh) {
          object.geometry.dispose();
          materials.add(object.material);
        }
      });
      contacts.dispose();
      materials.forEach(material => material.dispose());
      key.shadow.dispose();
      grain?.dispose();
      shadow.material.map?.dispose();
      studio?.dispose();
      lid.dispose();
      renderer.dispose();
    },
  };
}

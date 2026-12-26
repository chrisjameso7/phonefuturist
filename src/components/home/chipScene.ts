import * as THREE from 'three';
import { RoundedBoxGeometry } from 'three/addons/geometries/RoundedBoxGeometry.js';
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
  const finish = ctx.createLinearGradient(0, 0, 900, 1100);
  finish.addColorStop(0, '#528bc7');
  finish.addColorStop(.24, '#163b72');
  finish.addColorStop(.58, '#06142d');
  finish.addColorStop(.83, '#102849');
  finish.addColorStop(1, '#2c659e');
  ctx.fillStyle = finish;
  ctx.fillRect(0, 0, 1024, 1024);
  ctx.strokeStyle = '#83dfff';
  ctx.lineWidth = 3;
  ctx.strokeRect(12, 12, 1000, 1000);
  ctx.strokeStyle = '#70aeed88';
  ctx.strokeRect(106, 106, 812, 812);
  ctx.translate(512, 512);
  for (let side = 0; side < 4; side++) {
    ctx.rotate(Math.PI / 2);
    for (let i = -22; i <= 22; i++) {
      ctx.fillStyle = i % 4 ? '#6786b6' : '#a2eaff';
      ctx.fillRect(i * 18 - 4, -476, 8, i % 4 ? 22 : 40);
    }
    ctx.fillStyle = '#ceefff';
    ctx.fillRect(-472, -472, 34, 34);
    ctx.fillRect(-370, -370, 70, 5);
    ctx.fillRect(-370, -370, 5, 70);
  }
  ctx.drawImage(mark, -316, -142, 632, 284);
}

export function createChip(gl: WebGL2RenderingContext, tier: HeroTier, mark: HTMLImageElement) {
  const profile = heroProfile(tier);
  const renderer = new THREE.WebGLRenderer({ canvas: gl.canvas, context: gl, alpha: true });
  const scene = new THREE.Scene();
  const camera = new THREE.OrthographicCamera(-3.6, 3.6, 1.8, -1.8, .1, 30);
  camera.position.set(5, 5.5, 8);
  camera.lookAt(0, 0, 0);
  const chip = new THREE.Group();
  scene.add(chip, new THREE.HemisphereLight(0xc5e4ff, 0x244c96, 1.5));
  const key = new THREE.DirectionalLight(0xffffff, 2.4);
  key.position.set(-4, 5, 2);
  const rim = new THREE.DirectionalLight(0xa8bfe3, 2);
  rim.position.set(4, 1, -2);
  scene.add(key, rim);

  const metal = (color: number) => new THREE.MeshPhongMaterial({ color, specular: 0xbedfff, shininess: 32 });
  const steel = metal(0x6683a9);
  const graphite = metal(0x101d35);
  const blue = metal(0x064bba);
  const trim = metal(0x628bb9);
  function layer(width: number, height: number, y: number, material: THREE.Material) {
    const shape = new RoundedBoxGeometry(width, height, width, profile.bevel, .065);
    const mesh = new THREE.Mesh(shape, material);
    mesh.position.y = y;
    chip.add(mesh);
  }
  layer(2.58, .14, -.29, graphite);
  layer(2.59, .03, -.24, steel);
  layer(2.45, .09, -.18, blue);
  layer(2.41, .034, -.12, trim);
  layer(2.36, .20, 0, graphite);
  layer(2.39, .018, .095, trim);
  layer(2.53, .18, .20, steel);
  layer(2.44, .085, .285, blue);

  // All four banks of contacts share a single draw call.
  const contacts = new THREE.InstancedMesh(new THREE.BoxGeometry(.065, .10, .23), steel, 80);
  const pin = new THREE.Object3D();
  for (let i = 0; i < contacts.count; i++) {
    const angle = Math.floor(i / 20) * Math.PI / 2;
    pin.rotation.y = angle;
    pin.position.set(((i % 20) - 9.5) * .115, -.295, 1.34).applyAxisAngle(THREE.Object3D.DEFAULT_UP, angle);
    pin.updateMatrix();
    contacts.setMatrixAt(i, pin.matrix);
  }
  chip.add(contacts);

  const lid = texture(profile.textureSize, ctx => drawLid(ctx, mark));
  lid.anisotropy = tier === 'low' ? 1 : 4;
  const face = new THREE.Mesh(new THREE.PlaneGeometry(2.34, 2.34),
    new THREE.MeshBasicMaterial({ map: lid }));
  face.rotation.x = -Math.PI / 2;
  face.position.y = .329;
  chip.add(face);

  return {
    resize(width: number) {
      const pixels = Math.min(1440, Math.round(width * Math.min(devicePixelRatio, profile.pixelRatio)));
      renderer.setSize(pixels, Math.round(pixels / 2), false);
    },
    render(seconds: number) {
      chip.position.y = .06 + .10 * Math.sin(seconds * 1.15);
      chip.rotation.y = .21 * Math.sin(seconds * .51);
      chip.rotation.x = .035 * Math.sin(seconds * .8);
      renderer.render(scene, camera);
    },
    dispose() {
      const materials = new Set<THREE.Material>();
      scene.traverse(object => {
        if (object instanceof THREE.Mesh) {
          object.geometry.dispose();
          materials.add(object.material);
        }
      });
      contacts.dispose();
      materials.forEach(material => material.dispose());
      lid.dispose();
      renderer.dispose();
    },
  };
}

import * as THREE from 'three';
import { RoundedBoxGeometry } from 'three/addons/geometries/RoundedBoxGeometry.js';
import { heroProfile, type HeroTier } from './quality';

// Paint the fine features once, instead of animating hundreds of individual traces.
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
  ctx.shadowBlur = 16;
  ctx.shadowColor = '#148bff';
  ctx.drawImage(mark, -316, -142, 632, 284);
}

function drawBoard(ctx: CanvasRenderingContext2D) {
  ctx.translate(512, 512);
  for (let side = 0; side < 4; side++) {
    ctx.rotate(Math.PI / 2);
    for (let i = -11; i <= 11; i++) {
      const x = i * 13;
      const bend = 186 + (Math.abs(i) % 4) * 22;
      const offset = i * 9;
      const end = 330 + ((i + 12) * 73 + side * 31) % 155;
      ctx.beginPath();
      ctx.moveTo(x, 100);
      ctx.lineTo(x, bend);
      ctx.lineTo(x + offset, bend + Math.abs(offset));
      ctx.lineTo(x + offset, end);
      ctx.lineWidth = i % 4 ? 1.4 : 2.6;
      ctx.strokeStyle = i % 4 ? '#298be884' : '#24cfffcd';
      ctx.stroke();
      ctx.beginPath();
      ctx.arc(x + offset, end, i % 4 ? 3 : 5, 0, Math.PI * 2);
      ctx.fillStyle = i % 4 ? '#3989d6aa' : '#60eaff';
      ctx.fill();
    }
  }
  // Fade out the ends so the board blends into the theme underneath it.
  const edge = ctx.createRadialGradient(0, 0, 210, 0, 0, 510);
  edge.addColorStop(0, '#000');
  edge.addColorStop(1, 'transparent');
  ctx.globalCompositeOperation = 'destination-in';
  ctx.fillStyle = edge;
  ctx.fillRect(-512, -512, 1024, 1024);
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
  const rim = new THREE.DirectionalLight(0x4abfff, 3);
  rim.position.set(4, 1, -2);
  scene.add(key, rim);

  const metal = (color: number) => new THREE.MeshPhongMaterial({ color, specular: 0xbedfff, shininess: 32 });
  const steel = metal(0x6683a9);
  const graphite = metal(0x101d35);
  const blue = metal(0x064bba);
  const neon = new THREE.MeshBasicMaterial({ color: 0x59eaff });
  function layer(width: number, height: number, y: number, material: THREE.Material) {
    const shape = new RoundedBoxGeometry(width, height, width, profile.bevel, .065);
    const mesh = new THREE.Mesh(shape, material);
    mesh.position.y = y;
    chip.add(mesh);
  }
  layer(2.58, .14, -.29, graphite);
  layer(2.59, .03, -.24, steel);
  layer(2.45, .09, -.18, blue);
  layer(2.41, .034, -.12, neon);
  layer(2.36, .20, 0, graphite);
  layer(2.39, .018, .095, neon);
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
  const board = texture(profile.textureSize, drawBoard);
  lid.anisotropy = tier === 'low' ? 1 : 4;
  function plane(width: number, y: number, map: THREE.Texture, parent: THREE.Object3D) {
    const face = new THREE.Mesh(new THREE.PlaneGeometry(width, width),
      new THREE.MeshBasicMaterial({ map, transparent: parent === scene }));
    face.rotation.x = -Math.PI / 2;
    face.position.y = y;
    parent.add(face);
  }
  plane(2.34, .329, lid, chip);
  plane(8, -.64, board, scene);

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
      board.dispose();
      renderer.dispose();
    },
  };
}

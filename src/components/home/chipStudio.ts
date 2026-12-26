import * as THREE from 'three';

// Bake four luminous panels into one small, prefiltered reflection map at startup.
export function studioMap(renderer: THREE.WebGLRenderer) {
  const room = new THREE.Scene();
  room.background = new THREE.Color(0x182134);
  const plane = new THREE.PlaneGeometry();
  function panel(x: number, y: number, z: number, w: number, h: number, strength: number) {
    const material = new THREE.MeshBasicMaterial({ color: new THREE.Color(0xeaf2ff).multiplyScalar(strength) });
    const mesh = new THREE.Mesh(plane, material);
    mesh.position.set(x, y, z);
    mesh.scale.set(w, h, 1);
    mesh.lookAt(0, 0, 0);
    room.add(mesh);
    return material;
  }
  const panels = [
    panel(-4, 3, 1, 3, 6, 4), panel(4, 1, 2, 1, 6, 5),
    panel(0, 4, -4, 7, 1, 3), panel(1, 0, 5, 6, 1, 2),
  ];
  const pmrem = new THREE.PMREMGenerator(renderer);
  try {
    return pmrem.fromScene(room, 0, .1, 20, { size: 64 });
  } finally {
    pmrem.dispose();
    plane.dispose();
    panels.forEach(material => material.dispose());
  }
}

// Reuse one linear-data texture for the brushed alloy's relief and roughness.
export function grainMap() {
  const data = new Uint8Array(128 * 128 * 4);
  for (let i = 0; i < data.length; i += 4) {
    const cut = Math.random() - .5;
    data.set([128 + 8 * cut, 128 + 14 * cut, 255, 255], i);
  }
  const map = new THREE.DataTexture(data, 128, 128);
  map.wrapS = map.wrapT = THREE.RepeatWrapping;
  map.repeat.set(.125, 2);
  map.magFilter = THREE.LinearFilter;
  map.generateMipmaps = true;
  map.minFilter = THREE.LinearMipmapLinearFilter;
  map.needsUpdate = true;
  return map;
}

// Bake contact occlusion once. A translucent footprint works on both page surfaces.
export function contactShadow() {
  const canvas = document.createElement('canvas');
  canvas.width = canvas.height = 256;
  const ctx = canvas.getContext('2d')!;
  ctx.shadowColor = '#000';
  ctx.shadowBlur = 28;
  ctx.shadowOffsetX = 256;
  ctx.fillRect(-204, 52, 152, 152);
  const map = new THREE.CanvasTexture(canvas);
  const material = new THREE.MeshBasicMaterial({ map, transparent: true, depthWrite: false });
  const mesh = new THREE.Mesh(new THREE.PlaneGeometry(4.4, 4.4), material);
  mesh.rotation.x = -Math.PI / 2;
  mesh.position.y = -.49;
  return mesh;
}

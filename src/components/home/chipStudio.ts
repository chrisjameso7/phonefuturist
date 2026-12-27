import * as THREE from 'three';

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

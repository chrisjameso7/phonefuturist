import * as THREE from 'three';
import { cameras, mm, shell, tiles, type Tile } from './handsetLayout';

// One indexed draw per moving layer. Only the exposed edges need depth;
// submillimetre engraving, buttons, screws and lens glass stay in the bake.
export function studioGeometry(name: Tile) {
  const [, , w, h, cx, cy] = tiles[name];
  const positions: number[] = [], normals: number[] = [], uv: number[] = [], indices: number[] = [];

  function rail(x: number, y: number, width: number, height: number, r: number, depth: number, inside = false) {
    const first = positions.length / 3;
    const steps = r < 3 ? 2 : 6;
    // A narrow reflective chamfer returns into the darker satin side.
    const lip = Math.min(depth * .22, .32);
    const profile = [[0, -depth, 0], [0, -lip, 0], [-lip, 0, .86]];
    for (let corner = 0; corner < 4; corner++) {
      const ox = x + (corner === 0 || corner === 3 ? 1 : -1) * (width / 2 - r);
      const oy = y + (corner < 2 ? 1 : -1) * (height / 2 - r);
      for (let k = 0; k <= steps; k++) {
        const angle = (corner + k / steps) * Math.PI / 2;
        const nx = Math.cos(angle), ny = Math.sin(angle);
        const sign = inside ? -1 : 1;
        for (const [inset, z, tilt] of profile) {
          positions.push((ox + nx*(r + sign*inset))*mm, (oy + ny*(r + sign*inset))*mm, z*mm);
          normals.push(nx*sign, ny*sign, tilt);
          uv.push(0,0);
        }
      }
    }
    const count = positions.length / 3 - first;
    for (let i = 0; i < count; i += 3) {
      const a = first + i, b = first + (i+3) % count;
      for (let j = 0; j < 2; j++) {
        const u = (inside ? b : a) + j, v = (inside ? a : b) + j;
        indices.push(u,v,u+1, v,v+1,u+1);
      }
    }
  }

  switch (name) {
    case 'back': case 'oled':
      rail(0,0,shell.width,shell.length,9,name === 'back' ? 1.7 : 1.35);
      break;
    case 'frame':
      rail(0,0,shell.width,shell.length,9,5.6);
      rail(0,0,66,147,6,5.6,true);
      break;
    case 'battery':
      rail(0,.5,60,79,3,4.3);
      break;
    case 'ports':
      rail(0,-7,64,20,3,3.7);
      break;
    case 'camera':
      rail(-13.5,.5,37,40,4,3.2);
      break;
    case 'optics':
      for (const {x,z,r} of cameras) rail(x-cx,cy-z,2*r,2*r,r,2.25);
      break;
    case 'die': case 'substrate': case 'interposer': case 'pins': {
      const side = name === 'interposer' ? 31 : name === 'die' ? 34 : 33;
      rail(0,0,side,side,1.1,1.38);
      break;
    }
  }
  const face = positions.length / 3;
  for (const [x, y] of [[0,0],[1,0],[1,1],[0,1]]) {
    positions.push((x-.5)*w*mm, (y-.5)*h*mm, 0);
    normals.push(0,0,1);
    uv.push(x,y);
  }
  indices.push(face,face+1,face+2,face,face+2,face+3);
  const geometry = new THREE.BufferGeometry();
  geometry.setAttribute('position', new THREE.Float32BufferAttribute(positions,3));
  geometry.setAttribute('normal', new THREE.Float32BufferAttribute(normals,3));
  geometry.setAttribute('uv', new THREE.Float32BufferAttribute(uv,2));
  geometry.setIndex(indices);
  return geometry;
}

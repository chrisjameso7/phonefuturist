// Offline studio bake: node --import tsx scripts/render-studio.ts
// Millimetres in the handset's local plane. Material swatches, occlusion,
// machining and reflections are rasterised here, never on the render thread.
import { readFileSync } from 'node:fs';
import sharp from 'sharp';
import { cameras, screenWidth, shell, sheet, soc, tiles, type Tile } from '../src/components/home/handsetLayout';

const repeat = (n: number, draw: (i: number) => string) => Array.from({ length: n }, (_, i) => draw(i)).join('');
const group = (attributes: string, art: string) => `<g ${attributes}>${art}</g>`;
const fade = (opacity: number, art: string) => group(`opacity="${opacity}"`, art);
const path = (d: string, stroke: string, width = .25, fill = 'none') =>
  `<path d="${d}" stroke="${stroke}" stroke-width="${width}" fill="${fill}"/>`;
const box = (x: number, y: number, w: number, h: number, r: number, fill: string, stroke = 'none', weight = .3) =>
  `<rect x="${x}" y="${y}" width="${w}" height="${h}" rx="${r}" fill="${fill}" stroke="${stroke}" stroke-width="${weight}"/>`;
const ring = (x: number, y: number, r: number, fill: string, stroke = 'none', width = .3) =>
  `<circle cx="${x}" cy="${y}" r="${r}" fill="${fill}" stroke="${stroke}" stroke-width="${width}"/>`;

const definitions: string[] = [];
function finish(name: string, swatch: string, direction = 'x2="100%" y2="70%"') {
  const stops = swatch.split(' ').map(entry => {
    const [at, hex] = entry.split(':');
    return `<stop offset="${at}%" stop-color="#${hex}"/>`;
  });
  const type = direction.startsWith('cx') ? 'radialGradient' : 'linearGradient';
  definitions.push(`<${type} id="${name}" ${direction}>${stops.join('')}</${type}>`);
  return `url(#${name})`;
}
const black = '#05070c';
const titanium = finish('ti','0:4c5360 14:f8fafc 18:767f8e 38:292e38 53:717987 68:e1e6ed 71:636977 90:252a31 100:b6bdc3');
const bright = finish('silver','0:ffffff 23:9199a7 40:d5dae1 65:ffffff 100:798591');
const dark = finish('graphite','0:656b76 22:353a43 68:161b23 100:454b54');
const satin = finish('satin','0:7b8291 19:555d6c 52:343b46 85:242a34 100:383e48');
const silicon = finish('silicon','0:384151 52:131722 100:080a0f');
const copper = finish('copper','0:5b2f1e 16:db935d 24:f0c499 34:a05b38 62:723e25 78:d38d56 85:f9cf9a 100:824424');
const gold = finish('gold','0:ffe6a7 45:dfa464 62:9e5d30 100:e5b777');
const glass = finish('glass','0:151a25 13:303640 34:101724 34.3:080c13 66:03060a 100:192330');
const pouch = finish('cell','0:090a0c 1:5e6064 2:282a30 4:3f4147 8:33363e 70:191b21 95:11141a 98:393b42 100:08090a','x2="100%" y2="0"');
const backGlass = finish('back','0:596274 22:3a4252 52:212938 88:121821 100:1d2330');
const rubber = finish('rubber','0:2c2e32 55:111215 100:050609');
const lens = finish('lens','0:04040c 34:070b16 53:11162f 64:1b2757 79:080e24 92:010308 100:162042','cx="54%" cy="55%" r="53%"');
const cover = finish('coating','0:565d69 20:191c20 53:080a10 80:020305 100:1a1e28');
const ball = finish('ball','0:fffaf0 24:ffdc94 60:c98f4b 100:784424','cx="32%" cy="30%" r="67%"');
const light = finish('panel','0:7dacf1 25:3168ae 47:103675 72:081f49 100:04112a','cx="76%" cy="112%" r="96%"');
const curve = finish('arc','0:020816 23:06132a 65:072552 92:075bcf 100:5e92da','cx="40%" cy="3%" r="105%"');
const logo = readFileSync('public/assets/phonefuturist-mark.svg','utf8').split('</defs>')[1].split('</svg>')[0]
  .replaceAll('<path ', '<path fill="none" ').replaceAll('filter="url(#glow)"','');
function badge(width: number, y: number, etched = false) {
  return group(`transform="translate(${-width/2} ${y-width*.225}) scale(${width/160})"`,
    logo.replaceAll('url(#silver)', etched ? titanium : bright).replaceAll('url(#blue)', etched ? '#8795aa' : '#fff'));
}

// Concentric lens barrel, AR-coated glass and two off-axis softbox reflections.
function optics(sensors: boolean) {
  return cameras.map(({x,z,r,kind}) => {
    const flash = kind === 'flash';
    const mount = group(`transform="translate(${x} ${z}) scale(${r/10})"`,
      ring(.32,.64,10.34,black) + ring(0,0,10,titanium) + ring(0,0,9.24,'#15191f',bright,.15)
      + ring(0,0,8.95,cover,titanium,.2) + ring(0,0,7.68,'none','#010206',.32)
      + (flash ? ring(0,0,4.25,ball,titanium,.6) + ring(0,0,3.4,'#fff6d6','#dad5bb',.22)
        : ring(0,0,5.23,'#090a10','#272933',.26) + ring(0,0,4.56,'#01030a','#030407',.4)
          + ring(0,0,3.92,lens) + ring(0,0,1.96,'#03060c')
          + fade(.72,path('M-3.3 .5Q-3 -3 -1 -3.2L.2 -1Q-1 -.7 -1 0Z','none',0,'#375592'))
          + ring(-1.25,-1.14,.48,'#daeaff') + ring(-.31,-.57,.18,'#98c2f4')
          + path('M.6 3.4Q2.3 3 3 1.6','#667ab1',.27))
      + fade(.54,path('M-7.7 -3Q-5 -9 2 -8.3','#92989f',.2)));
    if (!sensors) return mount;
    if (flash) return ring(x,z,r,black,titanium,.34) + ring(x,z,r*.58,satin,copper,.3);
    return box(x-r,z-r,2*r,2*r,1.7,dark,titanium,.42) + ring(x,z,r-.6,black,titanium,.45)
      + ring(x,z,r-.99,'#131925',copper,.52) + box(x-r*.61,z-r*.56,r*1.22,r*1.12,.25,lens,black,.6)
      + box(x-r*.52,z-r*.42,r*1.04,r*.84,.1,'#263a5c','#8996b5',.15);
  }).join('');
}

function screw(x: number, y: number) {
  return ring(x,y,1.16,black) + ring(x,y,.92,titanium) + ring(x,y,.54,dark)
    + path(`M${x-.43} ${y}h.86M${x} ${y-.43}v.86`,black,.29);
}
const capacitor = (x: number,y: number) => box(x,y,1.9,.92,.1,bright) + box(x+.35,y,1.2,.94,0,'#80634f');
const flex = (d: string, width: number) => path(d,black,width+.42) + path(d,copper,width) + path(d,'#5e341d',width*.8);
const frameOutline = (fill: string, stroke: string, weight: number) =>
  box(-shell.width/2,-shell.length/2,shell.width,shell.length,9,fill,stroke,weight);
const frame = frameOutline('none',black,1.15) + frameOutline('none',titanium,.76)
  + box(-35.4,-75.6,70.8,151.2,8,'none',satin,2.1)
  + box(-34.5,-74.6,69,149.2,7,'none',bright,.44)
  + box(-33.7,-73.8,67.4,147.6,6.4,'none',rubber,1.22)
  + repeat(2, i => {
    const x = i ? 32 : -32;
    return [-57,-27,29,56].map(y=>box(x>0?33:-37,y,4,1.12,.1,'#1a2027')).join('')
      + [-68,-32,22,52,68].map(y=>box(x-2,y-2.5,4,5,1,dark) + screw(x,y)).join('');
  }) + box(-38,-49,1.8,21,.8,titanium,black,.23) + box(-38,-20,1.8,13,.8,titanium,black,.23)
  + box(36.2,-24,1.9,9,.8,titanium,black,.28) + box(-6,74,12,2,.8,black,bright,.23)
  + repeat(6,i=>ring(12+i*2.2,75,.67,black,bright,.17)) + box(-8,-76,16,.65,.3,black);

const board = path('M5 -72H30L33 -69V-30.5H-31V-33H-12V-38H21V-51H5Z',gold,.33,'#132c31')
  + repeat(7, i => path(`M${11+i*1.68} -62v${6+i*.33}l2 2H${23+i*1.1}V${-42+i*.5}l-4 4H${-8+i*.6}`,'#b17c4e',.21))
  + box(soc.x-soc.width/2,soc.z-soc.width/2,soc.width,soc.width,.4,black,gold)
  + repeat(10,i=>repeat(10,j=>ring(12+i*1.3,-68+j*1.32,.32,ball)))
  + repeat(8,i=>capacitor(6.7,-69+2*i)) + repeat(6,i=>capacitor(25+i%2*3,-65+Math.floor(i/2)*1.4))
  + box(23,-55,8.5,9,.35,silicon,titanium,.18) + box(22,-45,9,9,.6,titanium,black,.4)
  + box(-11,-37,11,6,.45,silicon,black,.4) + box(12,-36.8,9,5,.42,black,titanium,.18)
  + repeat(12,i=>path(`M${1+i*.78} -36v3.7`,gold,.51)) + screw(30,-69) + screw(30,-33);

const camera = box(-32,-72.5,37,40,4,dark,titanium,.65) + box(-10,-50.5,30,12,1,silicon,titanium,.6)
  + path('M-7 -49l9 9v-9Z',bright,.45,glass)
  + repeat(5,i=>box(3+i*2.8,-49.1,1.5,9.2,.75,glass,titanium,.32))
  + path('M18 -49v9',copper,1.5) + screw(-30,-52) + screw(2,-35) + optics(true);

const battery = box(-30,-28,60,79,3,black,titanium,.46) + box(-29.5,-27.5,59,78,2.6,pouch,dark,.33)
  + box(-29,-27,58,8.6,1.3,rubber,black,.35) + box(-26,-26,44,5.6,.7,'#172422')
  + repeat(7,i=>capacitor(-24+3.2*i,-24.8)) + box(-22,-23.5,12,2.5,.2,silicon)
  + flex('M-3 -22h9v-12',6) + box(1,-35,10,2,.25,titanium,black,.42)
  + path('M-27 -17H27M-27 47H27','#696c73',.19)
  + fade(.65,badge(13,4,true) + path('M-22 -12h4m-2 -2v4M18 -12h4',bright,.44)
    + `<text x="0" y="19" font-family="sans-serif" font-size="3.2" letter-spacing=".3" text-anchor="middle" fill="#b6bbc6">Li-ion</text>`
    + repeat(5,i=>path(`M-16 ${33+i*1.45}h${i===4 ? 21 : 32}`,'#a8aab0',.21)))
  + box(-6,46,12,6,.9,satin,black,.18)
  + flex('M-32 -32v83l5 5h10',1.7) + flex('M32 -32v87l-5 5H8',1.7);

const ports = box(-32,53,64,20,3,'#172321',titanium,.42) + box(-30,54,18,17,2,silicon,black,.46)
  + ring(-21,62.5,7.35,titanium,black,.55) + ring(-21,62.5,6.42,satin,bright,.27) + ring(-21,62.5,3,dark)
  + box(-10,55,18,13,1,'#2b3336',black) + box(-6,64,12,10,1,titanium,black,.46)
  + box(-5,69.6,10,3.5,1.75,black,bright,.42) + path('M-3 71.5h6',dark,.72)
  + box(10,55,21,16,1.5,rubber,black,.37) + box(12,56,17,12,1,dark,black,.36)
  + repeat(7,i=>box(13.2+i*2.27,58,1.25,8,.58,black,'#6a7079',.14))
  + repeat(6,i=>capacitor(-5+i*2.2,59)) + screw(-9,68) + screw(7,66);

const half = (art: string) => group('transform="scale(.5)"', art);
const pins = box(-33,-33,66,66,3,silicon,titanium,1.6)
  + repeat(4,k=>group(`transform="rotate(${90*k})"`,repeat(16,i=>box(i*3.8-29.4,-37,2.1,6,.2,gold))))
  + repeat(9,i=>repeat(9,j=>ring(i*6-24,j*6-24,1.47,ball,black,.45)));
const substrate = box(-33,-33,66,66,2,'#122a32',titanium,1.8)
  + repeat(4,k=>group(`transform="rotate(${90*k})"`,
    repeat(6,i=>path(`M${i*4-10} -32v6l5 5v6`,gold,.84)) + box(-30,-30,5,5,.8,gold)))
  + box(-15,-15,30,30,1,satin,black,1);
const interposer = box(-31,-31,62,62,2,titanium,black,.9) + box(-29,-29,58,58,1,silicon,bright,.74)
  + repeat(4,k=>group(`transform="rotate(${90*k})"`,
    repeat(12,i=>path(`M${i*4-22} -32v4`,gold,1.45)) + path('M-26 -16v-10h10',bright,1.22)));
const die = box(-34,-34,68,68,3,black,titanium,1.7) + box(-32,-32,64,64,2,silicon,bright,.4)
  + box(-27,-27,54,54,1.4,'none','#545b70',.55)
  + repeat(4,k=>group(`transform="rotate(${90*k})"`,
    repeat(23,i=>path(`M${i*2.36-26} -31v${i%4===0?3:1.5}`,bright,.76)) + box(-31,-31,3,3,.2,gold)))
  + badge(39,0);

// The lens barrels stay on the sensor module. Cut the cover at the same
// centres so the glass slides over one set of lenses in both directions.
const holes = cameras.map(({x,z,r}) => ring(x,z,r*.94,'black')).join('');
definitions.push(`<mask id="apertures">${box(-40,-80,80,160,0,'white')}${holes}</mask>`);
const back = group('mask="url(#apertures)"',
  frameOutline(black,titanium,.7) + box(-36.3,-76.45,72.6,152.9,8.55,backGlass,bright,.32)
  + fade(.36,box(-33,-72.6,67,44.2,6,black))
  + box(-33.6,-73.6,67.2,43.8,6.4,titanium,black,.43)
  + box(-32.9,-72.9,65.8,42.4,5.8,dark,bright,.25)
  + cameras.map(({x,z,r}) => ring(x,z,r,black,titanium,.66)).join('')
  + ring(-3,-52,.85,black,titanium,.17) + badge(17,5,true));

const windowHeight = screenWidth * 19.5/9;
const panel = box(-screenWidth/2,-windowHeight/2,screenWidth,windowHeight,7.5,'#fff');
definitions.push(`<clipPath id="window">${panel}</clipPath>`);
const face = frameOutline(black,titanium,.91) + box(-36.2,-76.4,72.4,152.8,8.6,black,bright,.35);
const selfie = ring(0,-70,1.81,black,dark,.27) + ring(0,-70,1,lens) + ring(-.4,-70.3,.18,'#949db0')
  + box(-6,-76,12,.55,.24,'#454854');
const oled = face + panel.replace('#fff',glass) + selfie;
const front = face + group('clip-path="url(#window)"',
  box(-36,-76,72,152,0,light)
  + path('M-38 77Q-30 47 6 40T52 9V78Z','#91aace',.11,curve)
  + path('M-40 46Q17 47 37 79H-39Z','#a4b5dc',.19,curve)
  + path('M-38 56Q-11 52 18 79H-39Z','#537fba',.24,light)
  + fade(.11,path('M-36 6L31 -76H-36Z','none',0,bright)))
  + selfie + box(-10,70,20,.72,.36,'#f8fbff');

const artwork: Record<Tile,string> = {
  board, camera, optics: optics(false), battery, ports, frame, back, front, oled,
  pins: half(pins), substrate: half(substrate), interposer: half(interposer), die: half(die),
  mark: badge(68,0),
  thermal: path('M9 -71H27V-54H24V-33H29V-14H-25V-27H16V-31H22V-53H9Z','#441d13',.4,copper)
    + box(10,-70,16,15,1,satin,black,.28) + box(-23,-25,50,9,.6,dark),
  coil: flex('M0 -4h5l6-6h16v-12h-4v-4',2.65) + box(20,-28,6,3,.3,gold,black,.36)
    + ring(0,10,26.6,'none',black,1.1) + ring(0,10,20,'none',rubber,13)
    + repeat(14,i=>ring(0,10,14.55+i*.831,'none',copper,.62)),
};

const art = (Object.keys(tiles) as Tile[]).map(name => {
  const [u,v,w,h,x,z] = tiles[name];
  return group(`transform="translate(${u+w/2-x} ${v+h/2-z})"`,artwork[name]);
}).join('');

// Supersample material edges. Composite a tight ambient shadow just inside
// each silhouette, keeping otherwise empty pixels transparent for parallax.
for (const size of [1024,3072]) {
  const source = `<svg xmlns="http://www.w3.org/2000/svg" width="${size*2}" height="${size*2}"
    viewBox="0 0 ${sheet} ${sheet}" stroke-linejoin="round"><defs>${definitions.join('')}</defs>${art}</svg>`;
  const pixels = await sharp(Buffer.from(source)).resize(size).ensureAlpha().raw().toBuffer();
  const raw = { width: size, height: size, channels: 4 as const };
  const mask = await sharp(pixels,{raw}).extractChannel('alpha').blur(size/500).raw().toBuffer();
  let seed = 7827;
  for (let i = 0; i < mask.length; i++) {
    if (!pixels[4*i+3]) continue;
    seed = (Math.imul(1664525,seed) + 1013904223) >>> 0;
    const grain = (seed/4294967296-.5)*5;
    const shade = .81 + .19*mask[i]/255;
    for (let k=4*i; k<4*i+3; k++) pixels[k] = Math.max(0,Math.min(255, pixels[k]*shade+grain));
  }
  await sharp(pixels,{raw}).webp({ quality: 94, effort: 5, smartSubsample: true })
    .toFile(`public/assets/studio-phone-${size}.webp`);
}

// One-time artwork export: node --import tsx scripts/render-blueprint.ts
// Draw in handset millimetres. Only the two compressed sheets ship to browsers.
import sharp from 'sharp';
import { readFileSync } from 'node:fs';
import { cameras, screenWidth, shell, sheet, soc, tiles, type Tile } from '../src/components/home/handsetLayout';

const blue = '#075BCF', ice = '#a6d6ff', ink = '#071836', line = '#4797ff', white = '#ecf7ff', copper = '#e5ac74';
const repeat = (count: number, fn: (i: number) => string) => Array.from({ length: count }, (_, i) => fn(i)).join('');
const path = (d: string, stroke = line, width = .48, fill = 'none') =>
  `<path d="${d}" stroke="${stroke}" stroke-width="${width}" fill="${fill}"/>`;
const box = (x: number, y: number, w: number, h: number, r = 0, fill = 'none', stroke = line, weight = .45) =>
  `<rect x="${x}" y="${y}" width="${w}" height="${h}" rx="${r}" fill="${fill}" stroke="${stroke}" stroke-width="${weight}"/>`;
const ring = (x: number, y: number, r: number, stroke = ice, width = .45, fill = 'none') =>
  `<circle cx="${x}" cy="${y}" r="${r}" stroke="${stroke}" stroke-width="${width}" fill="${fill}"/>`;
const fade = (opacity: number, art: string) => `<g opacity="${opacity}">${art}</g>`;
const grid = 'url(#grid)', dots = 'url(#dots)', hatch = 'url(#hatch)';
const mark = readFileSync('public/assets/phonefuturist-mark.svg','utf8')
  .split('</defs>')[1].split('</svg>')[0].replaceAll('<path ', '<path fill="none" ').replaceAll('url(#silver)', white)
  .replaceAll('url(#blue)', line).replaceAll('filter="url(#glow)"', '');

function optics(covers: boolean) {
  return cameras.map(({ x, z, r, kind }) => {
    const flash = kind === 'flash';
    const glass = ring(x,z,r,blue,.95,ink) + ring(x,z,r-.7,white,.45)
      + ring(x,z,r-.98,line,.25) + ring(x,z,r*.62,blue,.52)
      + ring(x,z,r*.39,ice,.32,flash ? white : '#102b62')
      + ring(x-r*.14,z-r*.16,r*.105,white,.2,white);
    const sensor = box(x-r,z-r,2*r,2*r,2,ink,ice)
      + box(x-r*.55,z-r*.55,1.1*r,1.1*r,.6,hatch,copper)
      + ring(x,z,r-.8,blue,.8) + ring(x,z,r*.38,ice,.42);
    return (covers ? glass : sensor) + repeat(24, i =>
      `<g transform="rotate(${15*i} ${x} ${z})">${path(`M${x} ${z-r+1.1}v${i%3 ? .45 : 1}`,ice,.3)}</g>`);
  }).join('');
}

function circuit() {
  // Notch clears the folded periscope. Route from the socket to the memory
  // and power packages and break out the battery connector along the bottom.
  const outline = 'M5 -72H30L33 -69V-30.5H-31V-33H-12V-38H21V-51H5Z';
  return path(outline,ice,.6,ink) + path(outline,blue,.32,dots)
    + repeat(8, i => path(`M${8+i*1.7} -61v${6+i*.29}l${3+i*.6} 3H${24+i*.86}V${-43+i*.81}l-4 4H${-8+i*.63}`,copper,.27))
    + repeat(5, i => path(`M${13+i*2} -69v-1h${12-i*1.4}l3 3v9`,ice,.23))
    + box(soc.x-soc.width/2,soc.z-soc.width/2,soc.width,soc.width,.4,grid,ice)
    + repeat(5, i => box(6.4,-69+i*3.2,2.7,2.2,.3,blue,ice,.22))
    + repeat(8, i => box(23+i%2*4.3,-58+Math.floor(i/2)*4.3,3.2,2.8,.4,ink,ice,.32))
    + repeat(14, i => path(`M${-10+1.7*i} -35v2.4`,copper,1))
    + ring(30,-68,1.2) + ring(30,-33,1.2);
}

const half = (art: string) => `<g transform="scale(.5)">${art}</g>`;
const pins = box(-33,-33,66,66,3,ink,ice,1.6)
  + repeat(4, k => `<g transform="rotate(${90*k})">`
    + repeat(16,i=>path(`M${i*3.8-28.5} -37v7`,copper,1.7)) + '</g>')
  + repeat(9,i=>repeat(9,j=>ring(i*6-24,j*6-24,1.25,line,.7,ice)));
const substrate = box(-33,-33,66,66,2,'#0c3068',line,1.8)
  + repeat(4,k=>`<g transform="rotate(${90*k})">`
    + repeat(6,i=>path(`M${i*4-10} -32v6l5 5v6`,copper,.96))
    + box(-30,-30,5,5,.8,blue,ice,.85) + '</g>')
  + box(-15,-15,30,30,1,grid,ice,1);
const interposer = box(-31,-31,62,62,2,ink,blue,1.3) + box(-30,-30,60,60,1,grid,ice,1)
  + repeat(4,k=>`<g transform="rotate(${90*k})">`
    + repeat(12,i=>path(`M${i*4-22} -32v4`,white,1.45))
    + path('M-26 -16v-10h10',ice,1.6) + '</g>');
const die = box(-34,-34,68,68,3,ink,line,1.7) + box(-31,-31,62,62,2,grid,ice,.9)
  + box(-24,-24,48,48,1.4,dots,line,1.5)
  + repeat(4, k => `<g transform="rotate(${90*k})">`
    + repeat(18, i => path(`M${i*3-25.5} -37v${i%3===0?9:6}`,ice,1.2))
    + path('M-24 -14v-10h10',white,1.5) + '</g>')
  + `<g transform="translate(-18 -8) scale(.225)">${mark}</g>`;

const camera = box(-32,-72.5,37,40,4,'#102b51',line,.7)
  + box(-10,-50.5,30,12,1,ink,ice) + path('M-7 -49l9 9v-9Z',white,.45,blue)
  + repeat(5, i => box(3+i*2.8,-49.1,1.5,9.2,.75,blue,ice,.35))
  + path('M18 -49v9',copper,1.5) + optics(false);

const { width: w, length: h } = shell;
const shellPath = (fill: string, stroke: string, width: number) => box(-w/2,-h/2,w,h,9,fill,stroke,width);
const frame = shellPath('none',ink,1.3) + shellPath('none',line,.74)
  + box(-34.8,-75,69.6,150,7,'none',ice,.68)
  + box(-33.6,-74,67.2,148,6,'none',blue,.4)
  + repeat(2, side => {
    const x = side ? 35 : -35;
    return [-56,-26,8,56].map(y => path(`M${x-1.8} ${y}h3.6`,white,1.1)).join('')
      + repeat(6, i => ring(side?32:-32,-69+27.5*i,1.15,ice,.4,ink));
  }) + box(-38,-49,1.8,21,.8,ink,line,.7) + box(-38,-20,1.8,13,.8,ink,line,.7)
  + box(36.2,-24,1.9,9,.8,ink,line,.7) + box(-6,74,12,2,.8,ink,ice)
  + repeat(6,i=>ring(12+i*2.2,75,.66,ink,.3,ice));

const battery = box(-30,-28,60,79,3,'#0b2959',ice,.82)
  + box(-28.5,-26.5,57,76,2,grid,line,.43)
  + box(-27,-25,54,6,.8,ink,line) + box(2,-34,9,13,.2,hatch,copper)
  + repeat(6,i=>box(-25+i*4,-24,3,3,.4,line,ice,.26))
  + repeat(18,i=>path(`M-26 ${-15+3.5*i}h${i%3?1.8:4}`,ice,.32))
  + box(-16,40,32,6,.2,hatch,line)
  + path('M-9 -6h5m-2.5 -2.5v5M4 -6h5',ice,.9)
  + path('M2 0L-6 13h5v8l7-13H1Z',ice,.5,blue)
  + path('M-32 -32v83l5 5h10M32 -32v87l-5 5H8',copper,1.2);
const ports = box(-32,53,64,20,3,ink,line,.8) + box(-29,56,16,14,2,grid,ice)
  + ring(-21,63,5,ice,.5) + repeat(4,i=>path(`M${-25+i*2.4} 61v4`,line,.8))
  + box(-10,55,18,13,1,dots,blue) + box(-6,64,12,10,1,ink,ice)
  + box(-5,70,10,3,1.5,blue,white,.55) + path('M-3 71.5h6',white,.48)
  + box(10,56,19,14,1.5,'#103365',ice) + repeat(6,i=>path(`M${13+i*2.55} 59v8`,ice,1))
  + repeat(4,i=>ring(-9+i*5,59,1,copper));
const display = box(-36,-76,72,152,8,ink,ice,1.2)
  + box(-screenWidth/2,-screenWidth*19.5/18,screenWidth,screenWidth*19.5/9,7,'#04112c',blue,.38)
  + ring(0,-70,1.55,'#162d4f',.46,'#010713')
  + path('M-9 71h18',ice,.65);
const back = shellPath('#0c2960',blue,1.3) + box(-35.6,-75.6,71.2,151.2,8,dots,ice,.5)
  + box(-33,-73.4,66,42.5,6,'#102d59',ice,.74)
  + box(-32,-72.4,64,40.5,5,'none',line,.4) + optics(true) + ring(-3,-52,.75,ice)
  + `<g transform="translate(-9 -2) scale(.1125)">${mark}</g>`;
const art: Record<Tile,string> = {
  board: circuit(), camera, optics: optics(true), battery, ports, frame, back, front: display,
  pins: half(pins), substrate: half(substrate), interposer: half(interposer), die: half(die),
  mark: `<g transform="translate(-34 -15.3) scale(.425)">${mark}</g>`,
  thermal: path('M9 -71H27V-54H24V-33H29V-14H-25V-27H16V-31H22V-53H9Z',copper,.6,hatch),
  coil: ring(0,10,26.5,blue,.58) + repeat(10,i=>ring(0,10,14+i*1.17,i%3?line:ice,.55))
    + path('M0 -4h5l6-6h16v-12h-4v-4',ice,.72) + ring(23,-26,1,copper),
  oled: fade(.24,shellPath(blue,blue,.5)) + shellPath(grid,blue,1)
    + box(-35,-75,70,150,7,'none',ice,.7) + ring(0,-70,2,white,.6,ink)
    + path('M-30 -56v-9h9M21 -65h9v9M-30 56v9h9M21 65h9v-9',ice,1)
    + repeat(2, k => `<g transform="rotate(${180*k})">`
      + repeat(45,i=>path(`M-33 ${i*2.5-55}h${i%5===0?2.6:1}`,blue,.38))
      + ring(-30,-68,.8,ice,.4,blue) + '</g>')
    + path('M-4 0h8M0 -4v8',ice,.5) + box(-16,68,32,4,.5,hatch,ice),
};

const drawing = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${sheet} ${sheet}" stroke-linejoin="round">
  <defs>
    <pattern id="grid" width="5" height="5" patternUnits="userSpaceOnUse">${path('M0 5V0H5',line,.58)}</pattern>
    <pattern id="dots" width="2.6" height="2.6" patternUnits="userSpaceOnUse">${ring(1,1,.31,line,.15,line)}</pattern>
    <pattern id="hatch" width="2.4" height="2.4" patternUnits="userSpaceOnUse">${path('M0 2.4L2.4 0',copper,.6)}</pattern>
  </defs>
  ${(Object.keys(tiles) as Tile[]).map(name => {
    const [u,v,width,height,x,z] = tiles[name];
    return `<g transform="translate(${u+width/2-x} ${v+height/2-z})">${art[name]}</g>`;
  }).join('')}
</svg>`;

for (const size of [1024, 3072]) {
  const source = drawing.replace('<svg ', `<svg width="${size*2}" height="${size*2}" `);
  await sharp(Buffer.from(source)).resize(size).webp({ lossless: true, effort: 6 })
    .toFile(`public/assets/blueprint-${size}.webp`);
}

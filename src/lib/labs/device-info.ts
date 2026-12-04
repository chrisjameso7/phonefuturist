/** What a web page can learn about the device it runs on. Every value is best effort. */
type UaData = {
  brands?: { brand: string; version: string }[];
  mobile?: boolean;
  platform?: string;
  getHighEntropyValues?: (hints: string[]) => Promise<Record<string, unknown>>;
};
type NavigatorExtras = Navigator & {
  userAgentData?: UaData;
  deviceMemory?: number;
  connection?: { effectiveType?: string; downlink?: number; rtt?: number; saveData?: boolean; type?: string };
  getBattery?: () => Promise<{ level: number; charging: boolean; chargingTime: number; dischargingTime: number }>;
  gpu?: { requestAdapter: () => Promise<{ info?: { vendor?: string; architecture?: string; device?: string; description?: string } } | null> };
};

export type DeviceIdentity = { model: string | null; platform: string | null; platformVersion: string | null; browser: string | null; mobile: boolean | undefined };

export async function deviceIdentity(): Promise<DeviceIdentity> {
  const nav = navigator as NavigatorExtras;
  const ua = navigator.userAgent;
  let model: string | null = null, platform: string | null = null, platformVersion: string | null = null;
  try {
    const values = await nav.userAgentData?.getHighEntropyValues?.(['model', 'platform', 'platformVersion']);
    model = typeof values?.model === 'string' && values.model ? values.model : null;
    platform = typeof values?.platform === 'string' && values.platform ? values.platform : null;
    platformVersion = typeof values?.platformVersion === 'string' && values.platformVersion ? values.platformVersion : null;
  } catch { /* not available */ }
  if (!model) {
    const android = ua.match(/Android [\d.]+; ([^;)]+?)(?: Build|\))/);
    if (android && android[1] !== 'K') model = android[1].trim();
    else if (/iPhone/.test(ua)) model = 'iPhone';
    else if (/iPad/.test(ua)) model = 'iPad';
  }
  if (!platform) platform = /Android/.test(ua) ? 'Android' : /iPhone|iPad/.test(ua) ? 'iOS' : /Windows/.test(ua) ? 'Windows' : /Mac OS X/.test(ua) ? 'macOS' : /CrOS/.test(ua) ? 'ChromeOS' : /Linux/.test(ua) ? 'Linux' : null;
  const brand = nav.userAgentData?.brands?.find(item => !/Not.?A.?Brand|Chromium/i.test(item.brand));
  const browser = brand ? `${brand.brand} ${brand.version}` : (ua.match(/(Firefox|Version)\/([\d.]+)/)?.slice(1).join(' ').replace('Version', 'Safari') ?? null);
  return { model, platform, platformVersion, browser, mobile: nav.userAgentData?.mobile };
}

/** Measures the display refresh rate from animation frame timing. */
export function measureRefreshRate(frames = 120): Promise<number> {
  return new Promise(resolve => {
    const stamps: number[] = [];
    const step = (time: number) => {
      stamps.push(time);
      if (stamps.length <= frames) requestAnimationFrame(step);
      else {
        const gaps = stamps.slice(1).map((value, index) => value - stamps[index]).sort((a, b) => a - b);
        const median = gaps[Math.floor(gaps.length / 2)];
        resolve(Math.round(1000 / median));
      }
    };
    requestAnimationFrame(step);
  });
}

/** Snaps a measured rate to the nearest common panel rate when it is close. */
export function nominalRefreshRate(measured: number) {
  const common = [30, 48, 50, 60, 72, 75, 90, 100, 120, 144, 165, 180, 240];
  const nearest = common.reduce((best, rate) => Math.abs(rate - measured) < Math.abs(best - measured) ? rate : best, common[0]);
  return Math.abs(nearest - measured) <= Math.max(3, nearest * 0.04) ? nearest : measured;
}

export type InspectorRow = { label: string; value: string };
export type InspectorGroup = { title: string; rows: InspectorRow[] };

const yes = (value: boolean) => value ? 'Yes' : 'No';
const media = (query: string) => typeof matchMedia === 'function' && matchMedia(query).matches;

export async function inspectDevice(refreshRate: number | null): Promise<InspectorGroup[]> {
  const nav = navigator as NavigatorExtras;
  const identity = await deviceIdentity();
  const dpr = window.devicePixelRatio || 1;
  const width = screen.width, height = screen.height;
  const gamut = media('(color-gamut: rec2020)') ? 'Rec. 2020' : media('(color-gamut: p3)') ? 'Display P3' : media('(color-gamut: srgb)') ? 'sRGB' : 'Unknown';

  let gl: { renderer: string; vendor: string; maxTexture: string; webgl2: boolean } | null = null;
  try {
    const canvas = document.createElement('canvas');
    const ctx = canvas.getContext('webgl2') ?? canvas.getContext('webgl');
    if (ctx) {
      const ext = ctx.getExtension('WEBGL_debug_renderer_info');
      gl = {
        renderer: String(ext ? ctx.getParameter(ext.UNMASKED_RENDERER_WEBGL) : ctx.getParameter(ctx.RENDERER)),
        vendor: String(ext ? ctx.getParameter(ext.UNMASKED_VENDOR_WEBGL) : ctx.getParameter(ctx.VENDOR)),
        maxTexture: String(ctx.getParameter(ctx.MAX_TEXTURE_SIZE)),
        webgl2: typeof WebGL2RenderingContext !== 'undefined' && ctx instanceof WebGL2RenderingContext,
      };
      ctx.getExtension('WEBGL_lose_context')?.loseContext();
    }
  } catch { /* no WebGL */ }

  let webgpu = 'Not supported';
  try {
    const adapter = await nav.gpu?.requestAdapter();
    if (adapter) webgpu = ['Supported', adapter.info?.architecture, adapter.info?.vendor].filter(Boolean).join(' · ');
  } catch { /* blocked */ }

  let battery: InspectorRow[] = [{ label: 'Battery', value: 'Not exposed by this browser' }];
  try {
    const state = await nav.getBattery?.();
    if (state) battery = [
      { label: 'Battery level', value: Math.round(state.level * 100) + '%' },
      { label: 'Charging', value: yes(state.charging) },
      ...(Number.isFinite(state.dischargingTime) && !state.charging ? [{ label: 'Time left (browser estimate)', value: Math.round(state.dischargingTime / 60) + ' min' }] : []),
      ...(Number.isFinite(state.chargingTime) && state.charging && state.chargingTime > 0 ? [{ label: 'Time to full (browser estimate)', value: Math.round(state.chargingTime / 60) + ' min' }] : []),
    ];
  } catch { /* blocked */ }

  let storage = 'Unknown';
  try {
    const estimate = await navigator.storage?.estimate?.();
    if (estimate?.quota) storage = (estimate.quota / 1e9).toFixed(1) + ' GB available to web apps';
  } catch { /* blocked */ }

  const codecs: InspectorRow[] = [];
  const probes: [string, string][] = [['AV1', 'video/mp4; codecs="av01.0.08M.08"'], ['HEVC', 'video/mp4; codecs="hvc1.1.6.L120.90"'], ['VP9', 'video/webm; codecs="vp09.00.10.08"'], ['H.264', 'video/mp4; codecs="avc1.640028"']];
  for (const [name, type] of probes) {
    try {
      const info = await navigator.mediaCapabilities?.decodingInfo({ type: 'file', video: { contentType: type, width: 3840, height: 2160, bitrate: 20_000_000, framerate: 60 } });
      codecs.push({ label: name + ' 4K60 decode', value: info ? (info.supported ? (info.powerEfficient ? 'Hardware' : 'Software') : 'No') : 'Unknown' });
    } catch { codecs.push({ label: name + ' 4K60 decode', value: 'Unknown' }); }
  }

  const sensors = [
    ['Accelerometer', 'Accelerometer' in window], ['Gyroscope', 'Gyroscope' in window], ['Magnetometer', 'Magnetometer' in window],
    ['Ambient light', 'AmbientLightSensor' in window], ['Motion events', 'DeviceMotionEvent' in window], ['Vibration', 'vibrate' in navigator],
    ['Bluetooth', 'bluetooth' in navigator], ['NFC', 'NDEFReader' in window], ['USB', 'usb' in navigator],
  ] as const;

  return [
    { title: 'Device', rows: [
      { label: 'Model', value: identity.model ?? 'Not exposed by this browser' },
      { label: 'Operating system', value: [identity.platform, identity.platformVersion].filter(Boolean).join(' ') || 'Unknown' },
      { label: 'Browser', value: identity.browser ?? 'Unknown' },
      { label: 'CPU threads', value: navigator.hardwareConcurrency ? String(navigator.hardwareConcurrency) : 'Unknown' },
      { label: 'RAM (browser bucket)', value: nav.deviceMemory ? `${nav.deviceMemory} GB or more` : 'Not exposed by this browser' },
      { label: 'Storage', value: storage },
    ] },
    { title: 'Display', rows: [
      { label: 'Resolution', value: `${Math.round(width * dpr)} × ${Math.round(height * dpr)} px` },
      { label: 'Viewport', value: `${width} × ${height} at ${dpr}× scaling` },
      { label: 'Refresh rate', value: refreshRate ? `${nominalRefreshRate(refreshRate)} Hz (measured ${refreshRate} Hz)` : 'Measuring…' },
      { label: 'Colour gamut', value: gamut },
      { label: 'HDR', value: media('(dynamic-range: high)') ? 'Yes' : 'No' },
      { label: 'Colour depth', value: screen.colorDepth + '-bit' },
      { label: 'Touch points', value: String(navigator.maxTouchPoints || 0) },
    ] },
    { title: 'Graphics', rows: [
      { label: 'GPU', value: gl?.renderer ?? 'Unknown' },
      { label: 'GPU vendor', value: gl?.vendor ?? 'Unknown' },
      { label: 'WebGL 2', value: yes(!!gl?.webgl2) },
      { label: 'Max texture size', value: gl?.maxTexture ? gl.maxTexture + ' px' : 'Unknown' },
      { label: 'WebGPU', value: webgpu },
    ] },
    { title: 'Battery', rows: battery },
    { title: 'Network', rows: [
      { label: 'Connection', value: nav.connection?.effectiveType?.toUpperCase() ?? 'Unknown' },
      { label: 'Downlink (estimate)', value: nav.connection?.downlink ? nav.connection.downlink + ' Mbps' : 'Unknown' },
      { label: 'Round trip (estimate)', value: nav.connection?.rtt ? nav.connection.rtt + ' ms' : 'Unknown' },
      { label: 'Data saver', value: nav.connection ? yes(!!nav.connection.saveData) : 'Unknown' },
    ] },
    { title: 'Media', rows: codecs },
    { title: 'Sensors and radios the browser can use', rows: sensors.map(([label, value]) => ({ label, value: yes(value) })) },
  ];
}

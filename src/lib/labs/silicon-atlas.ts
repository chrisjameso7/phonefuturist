/**
 * PF Silicon Atlas: chip specifications where every value carries its status and source.
 * Benchmarks come from the NanoReview corpus and efficiency curves from Geekerwan / SoCPK; the
 * spec fields below were checked against makers' pages and launch coverage. A chip that isn't
 * listed here still appears in the Atlas with its measured data and "unknown" specs.
 *
 * Status: confirmed = the chip maker says so; rumoured = leaks, listings or teardown reports the
 * maker hasn't confirmed; estimated = worked out by PhoneFuturist; unknown = not known.
 */
import { NANOREVIEW_SOC_ROWS, NANOREVIEW_SOC_SOURCE } from '../simulation/modules/nanoreview-soc-corpus';
import { getSocEfficiencyCurve } from '../simulation/modules/soc-efficiency-registry';

export type SpecStatus = 'confirmed' | 'rumoured' | 'estimated' | 'unknown';
export type Spec = { value: string; status: SpecStatus; source?: string; note?: string };
export type ChipSpecs = {
  /** Only needed for chips not in the benchmark corpus. */
  maker?: string;
  process?: Spec;
  cpu?: Spec;
  gpu?: Spec;
  cache?: Spec;
  memory?: Spec;
  npu?: Spec;
  announced?: Spec;
  /** Model numbers Android reports for this chip (Build.SOC_MODEL, /proc/cpuinfo). */
  aliases?: string[];
};

const QC = 'https://www.qualcomm.com/smartphones/products/8-series/snapdragon-8-elite-gen-5';
const QC_NEWS = 'https://www.gsmarena.com/qualcomm_snapdragon_8_elite_gen_5_soc_features_specs-news-69656.php';
const MTK_9500 = 'https://www.mediatek.com/products/smartphones/mediatek-dimensity-9500';
const SAMSUNG_2600 = 'https://semiconductor.samsung.com/processor/mobile-processor/exynos-2600';
const SAMSUNG_2600_NEWS = 'https://www.androidauthority.com/samsung-exynos-2600-announced-3626595/';
const TENSOR_G5 = 'https://www.androidauthority.com/google-tensor-g5-specs-3493019/';
const TENSOR_G5_BENCH = 'https://www.androidauthority.com/google-tensor-g5-benchmarks-3590355';
const MTK_G85 = 'https://www.mediatek.com/products/smartphones/mediatek-helio-g85';
const G85_NEWS = 'https://www.notebookcheck.net/MediaTek-announces-the-Helio-G85-mobile-gaming-SoC.464247.0.html';
const APPLE_A19 = 'https://www.macworld.com/article/2905765/the-a19-n1-and-c1x-the-drumbeat-of-impressive-apple-silicon-continues.html';
const A19_BEEBOM = 'https://gadgets.beebom.com/guides/apple-a19-vs-a19-pro-benchmark-specs';

export const ATLAS_SPECS: Record<string, ChipSpecs> = {
  'Snapdragon 8 Elite Gen 5': {
    process: { value: '3 nm, TSMC N3P', status: 'confirmed', source: QC_NEWS, note: 'Qualcomm states 3 nm; the N3P node is from launch coverage.' },
    cpu: { value: '8 cores, 3rd-gen Oryon: 2 prime up to 4.6 GHz + 6 performance up to 3.62 GHz', status: 'confirmed', source: QC_NEWS, note: 'A 4.74 GHz version exists; phone makers set the final clock.' },
    gpu: { value: 'Adreno 840', status: 'rumoured', source: 'https://gadgets.beebom.com/news/qualcomm-snapdragon-8-elite-gen-5-announced', note: 'Qualcomm calls it Adreno without a number.' },
    npu: { value: 'Hexagon NPU', status: 'confirmed', source: QC },
    announced: { value: 'September 2025', status: 'confirmed', source: QC_NEWS },
    aliases: ['SM8850', 'SM8850-AC', 'SM8850-3-AB'],
  },
  'Dimensity 9500': {
    process: { value: '3 nm, TSMC N3P', status: 'confirmed', source: MTK_9500 },
    cpu: { value: '8 cores, all big: 1× C1-Ultra 4.21 GHz + 3× C1-Premium 3.5 GHz + 4× C1-Pro 2.7 GHz', status: 'confirmed', source: MTK_9500 },
    gpu: { value: 'Arm Mali-G1 Ultra MC12', status: 'confirmed', source: 'https://www.fonearena.com/blog/464846/mediatek-dimensity-9500-specifications-features.html' },
    cache: { value: 'L2 2 MB / 1 MB / 512 KB per core type, 16 MB L3, 10 MB SLC', status: 'confirmed', source: MTK_9500 },
    memory: { value: 'LPDDR5X', status: 'confirmed', source: MTK_9500 },
    announced: { value: 'September 2025', status: 'confirmed', source: 'https://www.androidauthority.com/mediatek-dimensity-9500-launch-3598962/' },
    aliases: ['MT6993'],
  },
  'Exynos 2600': {
    process: { value: '2 nm GAA, Samsung Foundry', status: 'confirmed', source: SAMSUNG_2600 },
    cpu: { value: '10 cores, Armv9.3: 1× C1-Ultra 3.8 GHz + 3× C1-Pro 3.25 GHz + 6× C1-Pro 2.75 GHz', status: 'confirmed', source: SAMSUNG_2600_NEWS },
    gpu: { value: 'Samsung Xclipse 960', status: 'confirmed', source: 'https://heise.de/-11121208' },
    memory: { value: 'LPDDR5X, UFS 4.1', status: 'confirmed', source: 'https://www.gsmarena.com/samsung_announces_exynos_2600_the_worlds_first_2nm_mobile_chip-news-70790.php' },
    announced: { value: 'December 2025', status: 'confirmed', source: SAMSUNG_2600_NEWS },
    aliases: ['S5E9965', 's5e9965'],
  },
  'Tensor G5': {
    maker: 'Google',
    process: { value: '3 nm, TSMC (N3E reported)', status: 'confirmed', source: TENSOR_G5_BENCH, note: 'Google confirms TSMC 3 nm; N3E is from reports.' },
    cpu: { value: '8 cores: 1× Cortex-X4 3.78 GHz + 5× Cortex-A725 3.05 GHz + 2× Cortex-A520 2.25 GHz', status: 'rumoured', source: TENSOR_G5_BENCH, note: 'Google confirms the 1 + 5 + 2 layout but hasn\'t named the cores; these come from listings and reports.' },
    gpu: { value: 'Imagination DXT, 2 cores, 1.1 GHz', status: 'rumoured', source: TENSOR_G5 },
    announced: { value: 'August 2025', status: 'confirmed', source: 'https://9to5google.com/2025/08/20/pixel-10-tensor-g5/' },
    aliases: ['GS501', 'laguna'],
  },
  'Helio G85': {
    maker: 'MediaTek',
    process: { value: '12 nm, TSMC', status: 'confirmed', source: G85_NEWS },
    cpu: { value: '8 cores: 2× Cortex-A75 2.0 GHz + 6× Cortex-A55 1.8 GHz, shared L3', status: 'confirmed', source: MTK_G85 },
    gpu: { value: 'Arm Mali-G52 MC2, up to 1 GHz', status: 'confirmed', source: G85_NEWS },
    memory: { value: 'LPDDR4X up to 1800 MHz, up to 8 GB', status: 'confirmed', source: 'https://fonearena.com/blog/?p=311492' },
    announced: { value: 'April 2020', status: 'confirmed', source: G85_NEWS },
    aliases: ['MT6769Z', 'MT6769V/CZ', 'MT6769V/CU', 'MT6769'],
  },
  'A19 Pro': {
    process: { value: '3 nm, TSMC (N3P reported)', status: 'confirmed', source: A19_BEEBOM, note: 'Apple says 3 nm; N3P is from reports.' },
    cpu: { value: '6 cores: 2 performance up to 4.26 GHz + 4 efficiency', status: 'confirmed', source: APPLE_A19 },
    gpu: { value: 'Apple GPU, 6 cores (5 in iPhone Air), Neural Accelerators', status: 'confirmed', source: APPLE_A19 },
    npu: { value: '16-core Neural Engine', status: 'confirmed', source: APPLE_A19 },
    memory: { value: '12 GB LPDDR5X', status: 'rumoured', source: 'https://gori.me/tag/a19pro' },
    announced: { value: 'September 2025', status: 'confirmed', source: APPLE_A19 },
  },
  'Helio G99': {
    maker: 'MediaTek',
    process: { value: '6 nm, TSMC N6', status: 'confirmed', source: 'https://www.mediatek.com/products/tablets/mediatek-helio-g99' },
    cpu: { value: '8 cores: 2× Cortex-A76 2.2 GHz + 6× Cortex-A55 2.0 GHz', status: 'confirmed', source: 'https://www.mediatek.com/products/tablets/mediatek-helio-g99' },
    gpu: { value: 'Arm Mali-G57 MC2', status: 'confirmed', source: 'https://www.mediatek.com/products/smartphones/mediatek-helio-g99' },
    memory: { value: 'LPDDR4X up to 4266 Mbps, UFS 2.2', status: 'confirmed', source: 'https://www.mediatek.com/products/tablets/mediatek-helio-g99' },
    aliases: ['MT6789', 'MT6789V/CD'],
  },
  'Dimensity 6300': {
    maker: 'MediaTek',
    process: { value: '6 nm, TSMC', status: 'confirmed', source: 'https://www.mediatek.com/products/tablets/mediatek-dimensity-6300' },
    cpu: { value: '8 cores: 2× Cortex-A76 2.4 GHz + 6× Cortex-A55 2.0 GHz', status: 'confirmed', source: 'https://www.mediatek.com/products/smartphones/mediatek-dimensity-6300' },
    gpu: { value: 'Arm Mali-G57 MC2', status: 'confirmed', source: 'https://www.gsmarena.com/mediatek_dimensity_6300_chipset_announced-news-62516.php' },
    memory: { value: 'LPDDR4X, UFS 2.2', status: 'confirmed', source: 'https://www.mediatek.com/products/smartphones/mediatek-dimensity-6300' },
    announced: { value: 'April 2024', status: 'confirmed', source: 'https://www.gsmarena.com/mediatek_dimensity_6300_chipset_announced-news-62516.php' },
    aliases: ['MT6835', 'MT6835T'],
  },
  'Unisoc T606': {
    maker: 'Unisoc',
    process: { value: '12 nm, TSMC', status: 'rumoured', source: 'https://www.notebookcheck.net/UNISOC-Tiger-T606-Processor-Benchmarks-and-Specs.582689.0.html' },
    cpu: { value: '8 cores: 2× Cortex-A75 1.6 GHz + 6× Cortex-A55 1.6 GHz', status: 'rumoured', source: 'https://www.notebookcheck.net/Unisoc-Tiger-T7200-T606-Processor-Benchmarks-and-Specs.582689.0.html' },
    gpu: { value: 'Arm Mali-G57 MC1', status: 'rumoured', source: 'https://androidauthority.com/unisoc-processors-guide-848691' },
    memory: { value: 'LPDDR4X', status: 'rumoured', source: 'https://androidauthority.com/unisoc-processors-guide-848691' },
    aliases: ['T606', 'T7200', 'ums9230'],
  },
  'Snapdragon 7s Gen 3': {
    maker: 'Qualcomm',
    process: { value: '4 nm, TSMC', status: 'confirmed', source: 'https://www.qualcomm.com/smartphones/products/7-series/snapdragon-7s-gen-3-mobile-platform' },
    cpu: { value: '8 cores: 1× Cortex-A720 2.5 GHz + 3× Cortex-A720 2.4 GHz + 4× Cortex-A520 1.8 GHz', status: 'confirmed', source: 'https://www.notebookcheck.net/Qualcomm-Snapdragon-7s-Gen-3-Processor-Benchmarks-and-Specs.961224.0.html' },
    gpu: { value: 'Adreno 810', status: 'confirmed', source: 'https://www.notebookcheck.net/Qualcomm-Snapdragon-7s-Gen-3-Processor-Benchmarks-and-Specs.961224.0.html' },
    announced: { value: 'August 2024', status: 'confirmed', source: 'https://www.gsmarena.com/qualcomm_makes_the_snapdragon_7s_gen_3_official-news-64207.php' },
    aliases: ['SM7635'],
  },
};

export type AtlasChip = {
  name: string;
  maker: string;
  benchmarks: { gb6Single: number; gb6Multi: number; antutu11: number } | null;
  efficiency: {
    cpu: { points: { w: number; score: number }[]; protocol: string; source: string } | null;
    gpu: { points: { w: number; score: number }[]; protocol: string; source: string } | null;
  };
  specs: ChipSpecs;
};

function efficiency(name: string): AtlasChip['efficiency'] {
  const cpu = getSocEfficiencyCurve(name, 'geekbench6');
  const gpu = getSocEfficiencyCurve(name, 'steelNomadLight');
  return {
    cpu: cpu ? { points: cpu.points.map(p => ({ w: p.boardPowerW, score: p.benchmarkScore })), protocol: 'Geekbench 6 multi-core', source: cpu.sourceUrl } : null,
    gpu: gpu ? { points: gpu.points.map(p => ({ w: p.boardPowerW, score: p.benchmarkScore })), protocol: '3DMark Steel Nomad Light', source: gpu.sourceUrl } : null,
  };
}

/** Every chip with benchmarks, then chips with checked specs but no benchmark row yet. */
export function atlasChips(): AtlasChip[] {
  const ranked: AtlasChip[] = [...NANOREVIEW_SOC_ROWS]
    .sort((a, b) => b.antutu11 - a.antutu11)
    .map(r => ({
      name: r.soc,
      maker: r.vendor === 'other' ? 'Xiaomi' : r.vendor,
      benchmarks: { gb6Single: r.gb6Single, gb6Multi: r.gb6Multi, antutu11: r.antutu11 },
      efficiency: efficiency(r.soc),
      specs: ATLAS_SPECS[r.soc] ?? {},
    }));
  const listed = new Set(ranked.map(c => c.name));
  const specOnly = Object.entries(ATLAS_SPECS)
    .filter(([name]) => !listed.has(name))
    .map(([name, specs]) => ({ name, maker: specs.maker ?? 'Unknown', benchmarks: null, efficiency: efficiency(name), specs }));
  return [...ranked, ...specOnly];
}

export const ATLAS_SOURCES = {
  benchmarks: NANOREVIEW_SOC_SOURCE,
  efficiency: 'Geekerwan / SoCPK board-power curves (chip power during the benchmark, not whole-phone drain)',
};

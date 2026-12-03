import { estimateBlendedPrice, rawPriceLabel, parameterLabel, textMetadata, detailDate, mergeModelMetadata, selectPriceRecord, scoreUnit, sameVendorModels, primaryDetailScore } from "./detail-presentation.mjs";
import { createTranslator } from "./translation.mjs";
import { matchesModelQuery, createModelQueryMatcher, normalizeModelSearch, articleUrl, loadComparison, saveComparison, historyComparable, loadFavorites, saveFavorites, toggleComparison, safeUrl, modelRegion, boardStatus, comparableEntries, metricExplanation, normalizeSnapshotManifest, manifestMatchesSnapshot, shouldRefreshOnResume, isSha256, compareSnapshotRevisions, isSnapshotOlder, cacheIntegrityMatches, decodeGithubContentsJson, normalizeSnapshotRevision, selectBestSnapshotManifest, snapshotSourcePriority } from "./ranking-core.mjs";
let storage;
try { storage = window.localStorage; } catch { /* private mode / policy */ }
const favorites = loadFavorites(storage);
const numberFormatter = new Intl.NumberFormat("zh-CN");

const SNAPSHOT_URLS = [
  "./leaderboards.json",
  "https://cdn.jsdelivr.net/gh/Aigooz/ai-rankboard@main/leaderboards.json",
  "https://gh-proxy.com/https://raw.githubusercontent.com/Aigooz/ai-rankboard/main/leaderboards.json",
  "https://ghfast.top/https://raw.githubusercontent.com/Aigooz/ai-rankboard/main/leaderboards.json",
  "https://raw.githubusercontent.com/Aigooz/ai-rankboard/main/leaderboards.json",
  "https://api.github.com/repos/Aigooz/ai-rankboard/contents/leaderboards.json?ref=main",
];

const SNAPSHOT_TIMEOUT_MS = 12000;
const MANIFEST_TIMEOUT_MS = 3500;
const MANIFEST_GRACE_MS = 250;
const SNAPSHOT_SOURCE_COOLDOWN_MS = 5 * 60 * 1000;
const RESUME_REFRESH_MINUTES = 15;
const SNAPSHOT_CACHE_NAME = "ai-rankboard-snapshot-v1";
const SNAPSHOT_CACHE_DATA_URL = "https://ai-rankboard.local/leaderboards.json";
const SNAPSHOT_CACHE_META_URL = "https://ai-rankboard.local/snapshot-meta.json";
const SNAPSHOT_MANIFEST_URLS = SNAPSHOT_URLS.map((url) =>
  url.replace(/leaderboards\.json(?=$|\?)/, "leaderboards.manifest.json")
);

let snapshotRefreshPromise = null;
let lastSnapshotCheckAt = 0;
const snapshotSourceHealth = new Map();

const DIMENSIONS = [
  { slug: "overall", name: "综合" },
  { slug: "coding", name: "代码" },
  { slug: "reasoning", name: "推理" },
  { slug: "agent", name: "Agent" },
  { slug: "writing", name: "写作" },
  { slug: "multimodal", name: "多模态" },
  { slug: "search", name: "搜索" },
  { slug: "math", name: "数学" },
  { slug: "instruction", name: "指令遵循" },
  { slug: "analysis", name: "数据分析" },
  { slug: "speed", name: "速度" },
  { slug: "value", name: "性价比" },
];

const SCENARIOS = [
  { dimension: "coding", label: "编程" },
  { dimension: "agent", label: "智能体" },
  { dimension: "writing", label: "写作" },
  { dimension: "math", label: "数学" },
  { dimension: "multimodal", label: "视觉" },
  { dimension: "search", label: "搜索" },
];

const SOURCE_GUIDE = [
  {
    id: "modelsage",
    name: "ModelSage",
    short: "综合能力与场景榜",
    tone: "teal",
    description: "适合先做全局筛选：综合、代码、Agent、搜索、写作、速度与性价比等维度集中在一个入口。",
    bestFor: "快速找候选、看场景差异",
    dimensions: ["综合", "代码", "Agent", "搜索", "写作", "速度"],
    primaryBoard: "overall",
    url: "https://modelsage.cn/",
  },
  {
    id: "arena",
    name: "Arena",
    short: "真实用户盲测偏好",
    tone: "coral",
    description: "用成对盲测反映用户偏好，适合回答‘大家实际更喜欢哪个回答’，不等同于静态题库分数。",
    bestFor: "聊天体验、写作、视觉与搜索偏好",
    dimensions: ["写作", "视觉", "搜索", "图像生成", "视频生成"],
    primaryBoard: "arena-text",
    url: "https://arena.ai/",
  },
  {
    id: "artificial-analysis",
    name: "Artificial Analysis",
    short: "能力、价格与速度",
    tone: "gold",
    description: "适合做采购与工程决策：把质量、延迟、吞吐和成本放在同一张性能地图上，并结合行业资讯。",
    bestFor: "成本、速度、服务商比较",
    dimensions: ["价格", "速度", "综合能力"],
    url: "https://artificialanalysis.ai/",
  },
  {
    id: "livebench",
    name: "LiveBench",
    short: "动态题集与多能力",
    tone: "blue",
    description: "题集持续更新并按能力拆分，适合减少训练污染影响，观察推理、代码、研究和 Agent 的细分表现。",
    bestFor: "严谨评测、分能力诊断",
    dimensions: ["推理", "代码", "研究", "数据分析", "Agent"],
    primaryBoard: "livebench-v2-overall",
    url: "https://livebench.ai/",
  },
  {
    id: "benchlm",
    name: "BenchLM",
    short: "千模千测的基准索引",
    tone: "violet",
    description: "以大量模型、基准与排名成绩做横向索引，并保留来源证据、价格、上下文与正面对比入口。",
    bestFor: "查证据、专项基准、模型横评",
    dimensions: ["基准索引", "来源证据", "价格 / 上下文"],
    url: "https://benchlm.ai/",
  },
  {
    id: "benchleader",
    name: "BenchLeader",
    short: "多维评分与模型横评",
    tone: "indigo",
    description: "把质量、速度、价格以及推理、代码、Agent、知识、多模态和人类偏好放在同一套横评页面里。",
    bestFor: "多维横评、能力与成本权衡",
    dimensions: ["推理", "代码", "Agent", "知识", "多模态", "人类偏好"],
    url: "https://benchleader.com/",
  },
  {
    id: "specialized",
    name: "专项基准集合",
    short: "代码、函数调用与终端 Agent",
    tone: "orange",
    description: "把 Aider、EvalPlus、SWE-bench、BFCL 和 Terminal-Bench 放在一起，适合验证具体工程任务，而不是寻找统一冠军。",
    bestFor: "工程验收、工具调用",
    dimensions: ["代码编辑", "函数调用", "终端 Agent"],
    primaryBoard: "aider-polyglot",
    url: "https://www.swebench.com/",
  },
  {
    id: "openrouter",
    name: "OpenRouter",
    short: "真实调用热度",
    tone: "green",
    description: "观察聚合平台内的 token 使用趋势和周环比，回答‘市场最近在用什么’，不代表模型能力或全球份额。",
    bestFor: "市场热度、生态采用",
    dimensions: ["周 token", "周环比", "模型覆盖"],
    url: "https://openrouter.ai/rankings",
  },
];

const VENDOR_COLORS = [
  { test: (value) => value.startsWith("openai"), color: "#101010", fallback: "OA" },
  { test: (value) => value.startsWith("anthropic"), color: "#CC785C", fallback: "AN" },
  { test: (value) => value.startsWith("google"), color: "#4285F4", fallback: "GG" },
  { test: (value) => value.includes("阿里百炼") || value.startsWith("alibaba") || value.includes("qwen"), color: "#FF6A00", fallback: "AL" },
  { test: (value) => value.startsWith("deepseek"), color: "#4D6BFE", fallback: "DS" },
  { test: (value) => value === "xai" || value === "spacexai", color: "#171717", fallback: "XA" },
  { test: (value) => value.startsWith("mistral"), color: "#FF7000", fallback: "MI" },
  { test: (value) => value.includes("moonshot") || value.includes("kimi"), color: "#1B1B1F", fallback: "MK" },
  { test: (value) => value.includes("zhipu") || value.includes("z.ai"), color: "#2A6AF5", fallback: "Z" },
  { test: (value) => value === "meta" || value.startsWith("meta "), color: "#0866FF", fallback: "ME" },
  { test: (value) => value.startsWith("minimax"), color: "#F23F5D", fallback: "MM" },
  { test: (value) => value.startsWith("xiaomi") || value.includes("小米"), color: "#FF6900", fallback: "XM" },
  { test: (value) => value.includes("tencent") || value.includes("腾讯"), color: "#0052D9", fallback: "TX" },
  { test: (value) => value.startsWith("bytedance") || value.includes("火山引擎") || value.includes("豆包"), color: "#325AB4", fallback: "BD" },
  { test: (value) => value.startsWith("nvidia"), color: "#76B900", fallback: "NV" },
  { test: (value) => value.startsWith("amazon"), color: "#FF9900", fallback: "AM" },
  { test: (value) => value.startsWith("microsoft"), color: "#0078D4", fallback: "MS" },
  { test: (value) => value.startsWith("baidu") || value.includes("百度千帆"), color: "#2932E1", fallback: "BD" },
  { test: (value) => value.startsWith("perplexity"), color: "#20B8CD", fallback: "PP" },
];

const state = {
  snapshot: null,
  error: null,
  loading: true,
  dimension: "overall",
  board: "overall",
  boardTab: "ranking",
  sourceId: "",
  query: "",
  usageQuery: "",
  selectTab: "scenario",
  trendsTab: "usage",
  sort: "rank",
  vendor: "",
  license: "",
  scatterMetric: "overall",
  region: "",
  favoritesOnly: false,
  comparison: loadComparison(storage),
  compareBoard: "overall",
  deviceSection: "phones",
  filtersOpen: false,
  notice: "",
};

const VIEW_META = {
  leaderboard: { name: "发现", eyebrow: "MODEL INTELLIGENCE" },
  select: { name: "选型", eyebrow: "MODEL FINDER" },
  trends: { name: "趋势", eyebrow: "MARKET PULSE" },
  devices: { name: "设备", eyebrow: "MOBILE INTELLIGENCE" },
  sources: { name: "评价视角", eyebrow: "RANKING COMPASS" },
  compare: { name: "模型对比", eyebrow: "SIDE BY SIDE" },
};

const app = document.getElementById("app");
const modal = document.getElementById("model-modal");
const modalContent = document.getElementById("modal-content");
const modalTitle = document.getElementById("modal-title");
const sidebar = document.getElementById("app-sidebar");
const sidebarScrim = document.querySelector(".sidebar-scrim");
const searchOverlay = document.getElementById("search-overlay");
const searchInput = document.getElementById("global-search-input");
const searchResults = document.getElementById("global-search-results");

init();

async function init() {
  if ("scrollRestoration" in history) history.scrollRestoration = "manual";
  initAppShell();
  initGlobalSearch();
  const initialRoute = parseHash();
  let previousView = initialRoute.view;
  if (!initialRoute.slug) window.scrollTo({ top: 0, behavior: "instant" });
  let viewportWidth = window.innerWidth;
  window.addEventListener("hashchange", () => {
    const route = parseHash();
    closeReader();
    closeGlobalSearch(false);
    closeAppNav();
    if (route.view !== previousView) window.scrollTo({ top: 0, behavior: "instant" });
    previousView = route.view;
    if (!route.slug) closeModal();
    render();
  });
  window.addEventListener("resize", () => {
    if (window.innerWidth === viewportWidth) return;
    viewportWidth = window.innerWidth;
    keepActiveDimensionVisible();
  });

  document.querySelectorAll("[data-close-modal]").forEach((node) => {
    node.addEventListener("click", () => {
      closeModal();
      location.hash = "#/";
    });
  });

  initReader();
  document.addEventListener("keydown", (event) => {
    if (event.key === "Escape" && !searchOverlay.hidden) {
      event.preventDefault();
      closeGlobalSearch();
      return;
    }
    if (event.key === "Escape" && sidebar.classList.contains("is-open")) {
      event.preventDefault();
      closeAppNav();
      return;
    }
    if (event.key === "Escape" && !modal.hidden) {
      closeModal();
      location.hash = "#/";
    }
  });

  const cached = await readSnapshotCache();
  if (cached) {
    state.snapshot = cached.snapshot;
    state.loading = false;
    const route = parseHash();
    if (route.slug && findModel(route.slug)) openModal(route.slug);
    render();
    refreshSnapshotInBackground();
  } else {
    try {
      const loaded = await loadSnapshot(null);
      if (loaded) {
        applySnapshot(loaded);
      } else {
        throw new Error("无法加载榜单数据");
      }
    } catch (error) {
      if (!state.snapshot) {
        state.loading = false;
        state.error = error;
        renderError(error);
      }
    }
  }

  lastSnapshotCheckAt = Date.now();
  document.addEventListener("visibilitychange", () => {
    if (
      document.visibilityState === "visible"
      && shouldRefreshOnResume(lastSnapshotCheckAt, Date.now(), RESUME_REFRESH_MINUTES)
    ) {
      refreshSnapshotInBackground();
    }
  });
  if (typeof window.setInterval === "function") {
    window.setInterval(() => {
      if (
        document.visibilityState === "visible"
        && shouldRefreshOnResume(lastSnapshotCheckAt, Date.now(), RESUME_REFRESH_MINUTES)
      ) {
        refreshSnapshotInBackground();
      }
    }, RESUME_REFRESH_MINUTES * 60000);
  }
}

function applySnapshot(loaded) {
  if (loaded.olderThanCurrent) return;
  state.snapshot = loaded.snapshot;
  state.loading = false;
  state.error = null;
  const route = parseHash();
  if (route.slug && findModel(route.slug)) openModal(route.slug);
  render();
}

function refreshSnapshotInBackground() {
  if (snapshotRefreshPromise) return snapshotRefreshPromise;
  snapshotRefreshPromise = (async () => {
    const cached = await readSnapshotCache();
    try {
      const loaded = await loadSnapshot(cached);
      if (loaded && isStrictlyNewerSnapshot(loaded, cached)) {
        applySnapshot(loaded);
      } else if (loaded && !loaded.fromCache && !cached) {
        applySnapshot(loaded);
      }
    } catch {
      // A background check failure must leave the last usable snapshot untouched.
    } finally {
      lastSnapshotCheckAt = Date.now();
      snapshotRefreshPromise = null;
    }
  })();
  return snapshotRefreshPromise;
}

async function loadSnapshot(cached = null) {
  const manifest = await probeLatestManifest();
  if (manifest) {
    if (cached && isSnapshotOlder(manifest.revision, cached.revision, manifest.generatedAt, cached.snapshot.generatedAt)) {
      return {
        snapshot: cached.snapshot,
        revision: cached.revision,
        sha256: cached.sha256,
        manifest: cached.manifest,
        fromCache: true,
        olderThanCurrent: true,
      };
    }
    if (cached?.manifest && manifestMatchesSnapshot(manifest, cached.sha256)) {
      return { snapshot: cached.snapshot, revision: manifest.revision, sha256: cached.sha256, fromCache: true };
    }
    const downloaded = await downloadManifestSnapshot(manifest, cached);
    return newerSnapshotOnly(downloaded, cached);
  }
  const remoteHash = await probeLegacySnapshotHash();
  if (cached) {
    if (remoteHash === cached.sha256) {
      return { ...cached, fromCache: true, manifest: cached.manifest || null };
    }
    if (!remoteHash) {
      return { ...cached, fromCache: true, manifest: cached.manifest || null };
    }
    return newerSnapshotOnly(await loadLegacySnapshot(cached, remoteHash), cached);
  }
  if (!remoteHash) throw new Error("未取得发布哈希，拒绝未校验的整包快照");
  return newerSnapshotOnly(await loadLegacySnapshot(cached, remoteHash), cached);
}

function newerSnapshotOnly(candidate, current) {
  if (!candidate || !current) return candidate;
  const comparison = compareSnapshotRevisions(candidate.revision, current.revision);
  if (comparison < 0) return { ...current, fromCache: true, olderThanCurrent: true };
  if (comparison === 0) {
    const candidateTime = Date.parse(candidate.snapshot?.generatedAt || "");
    const currentTime = Date.parse(current.snapshot?.generatedAt || "");
    if (Number.isFinite(candidateTime) && Number.isFinite(currentTime) && candidateTime < currentTime) {
      return { ...current, fromCache: true, olderThanCurrent: true };
    }
  }
  return candidate;
}

async function probeLatestManifest() {
  const candidates = [];
  let pending = 0;
  let done = false;
  let hardStopTimer = null;
  let graceTimer = null;
  const discovered = new Promise((resolve) => {
    const finish = () => {
      if (!done) {
        done = true;
        clearTimeout(graceTimer);
        resolve();
      }
    };
    const finishIfDone = () => {
      if (pending === 0) finish();
    };
    hardStopTimer = setTimeout(finish, MANIFEST_TIMEOUT_MS + MANIFEST_GRACE_MS);
    for (const url of [...SNAPSHOT_MANIFEST_URLS].sort(
      (left, right) => snapshotSourcePriority(left, location.href)
        - snapshotSourcePriority(right, location.href),
    )) {
      const absoluteUrl = new URL(url, location.href).href;
      const sourceKey = sourceHealthKey(absoluteUrl);
      if (isSourceCoolingDown(sourceKey)) continue;
      pending += 1;
      (async () => {
        try {
          const response = /api\.github\.com/.test(absoluteUrl)
            ? await fetchGithubContentsWithTimeout(absoluteUrl, MANIFEST_TIMEOUT_MS)
            : await fetchJsonWithTimeout(absoluteUrl, MANIFEST_TIMEOUT_MS);
          const manifest = normalizeSnapshotManifest(
            response,
            absoluteUrl.replace(/leaderboards\.manifest\.json(?=$|\?)/, "leaderboards.json"),
          );
          if (!manifest) throw new Error("manifest 格式无效");
          candidates.push({ manifest, url: absoluteUrl });
          markSnapshotSource(sourceKey, true);
          if (snapshotSourcePriority(absoluteUrl, location.href) <= 2) {
            if (graceTimer) clearTimeout(graceTimer);
            graceTimer = setTimeout(finish, MANIFEST_GRACE_MS);
          }
        } catch {
          markSnapshotSource(sourceKey, false);
        } finally {
          pending -= 1;
          finishIfDone();
        }
      })().catch(() => {});
    }
    if (pending === 0) finish();
  });
  await discovered;
  clearTimeout(hardStopTimer);
  clearTimeout(graceTimer);
  return selectBestSnapshotManifest(candidates, location.href);
}

function sourceHealthKey(url) {
  try {
    return new URL(url).origin;
  } catch {
    return String(url || "");
  }
}

function isSourceCoolingDown(key) {
  const entry = snapshotSourceHealth.get(key);
  return !!entry && entry.until > Date.now();
}

function markSnapshotSource(key, ok) {
  snapshotSourceHealth.set(key, {
    until: ok ? 0 : Date.now() + SNAPSHOT_SOURCE_COOLDOWN_MS,
  });
}

async function downloadManifestSnapshot(manifest, cached = null) {
  // Hash verification proves consistency, not publisher identity. When an
  // official manifest is available, do not let mirror payloads replace its
  // bytes even if a mirror reproduces the same digest.
  const errors = [];
  const candidates = snapshotPayloadCandidates(manifest.dataUrl);
  const attempts = candidates.map(async (url) => {
    try {
      const { snapshot, sha256 } = await fetchSnapshotBytes(url);
      if (!sha256) throw new Error("浏览器不支持快照完整性校验");
      if (!cacheIntegrityMatches(sha256, sha256, manifest.dataSha256, manifest)) {
        throw new Error("快照校验失败");
      }
      if (!normalizeSnapshotRevision(snapshot.revision)
          || compareSnapshotRevisions(snapshot.revision, manifest.revision) !== 0) {
        throw new Error("快照修订号与 manifest 不一致");
      }
      if (
        manifest.businessFingerprint
        && snapshot.businessFingerprint
        && String(manifest.businessFingerprint).toLowerCase()
          !== String(snapshot.businessFingerprint).toLowerCase()
      ) {
        throw new Error("快照业务指纹与 manifest 不一致");
      }
      if (isSnapshotOlder(snapshot.revision, manifest.revision, snapshot.generatedAt, manifest.generatedAt)) {
        throw new Error("快照修订号低于 manifest");
      }
      return { snapshot, sha256, url };
    } catch (error) {
      errors.push(error);
      markSnapshotSource(sourceHealthKey(url), false);
      throw error;
    }
  });
  let downloaded;
  try {
    downloaded = await Promise.any(attempts);
  } catch {
    throw errors.at(-1) || new Error("无法下载已校验榜单");
  }
  markSnapshotSource(sourceHealthKey(downloaded.url), true);
  if (cached && isSnapshotOlder(manifest.revision, cached.revision, manifest.generatedAt, cached.snapshot.generatedAt)) {
    return {
      snapshot: cached.snapshot,
      revision: cached.revision,
      sha256: cached.sha256,
      manifest: cached.manifest,
      fromCache: true,
      olderThanCurrent: true,
    };
  }
  const normalized = normalizeSnapshot(downloaded.snapshot);
  await writeSnapshotCache(downloaded.snapshot, normalized, manifest, downloaded.sha256);
  return {
    snapshot: normalized,
    revision: manifest.revision,
    sha256: downloaded.sha256,
    manifest,
    fromCache: false,
  };
}

function snapshotPayloadCandidates(dataUrl) {
  const urls = [];
  const add = (value) => {
    if (value && !urls.includes(value)) urls.push(value);
  };
  add(dataUrl);
  try {
    const parsed = new URL(dataUrl);
    if (parsed.hostname !== "raw.githubusercontent.com") return urls;
    add(`https://gh-proxy.com/${parsed.href}`);
    add(`https://ghfast.top/${parsed.href}`);
    const parts = parsed.pathname.split("/").filter(Boolean);
    if (parts.length >= 4) {
      add(`https://cdn.jsdelivr.net/gh/${parts[0]}/${parts[1]}@${parts[2]}/${parts.slice(3).join("/")}`);
    }
  } catch {
    // The manifest normalizer already rejected unsafe or unresolvable URLs.
  }
  return urls;
}

async function loadLegacySnapshot(cached = null, expectedHash = "") {
  let lastError = null;
  const urls = [...SNAPSHOT_URLS].map((url) => ({
    url,
    priority: snapshotSourcePriority(url, location.href),
  }))
    .filter(({ priority }) => priority <= 2)
    .sort((left, right) => left.priority - right.priority);
  for (const { url } of urls) {
    const sourceKey = sourceHealthKey(url);
    if (isSourceCoolingDown(sourceKey)) continue;
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), SNAPSHOT_TIMEOUT_MS);
    try {
      const response = await fetch(url, {
        cache: "no-store",
        headers: { Accept: "application/vnd.github.raw+json" },
        signal: controller.signal,
      });
      if (!response.ok) throw new Error(`HTTP ${response.status}`);
      const bytes = await response.arrayBuffer();
      const snapshot = JSON.parse(new TextDecoder().decode(bytes));
      if (snapshot?.schemaVersion !== 3 || !snapshot.entriesByBoard) throw new Error("快照格式不支持");
      const sha256 = await sha256Hex(bytes);
      if (!sha256) throw new Error("浏览器不支持快照完整性校验");
      if (!expectedHash) throw new Error("未取得发布哈希，拒绝未校验的整包快照");
      if (sha256 !== expectedHash) throw new Error("快照校验失败");
      const sameSourceHash = await probeLegacySnapshotHashFor(url);
      if (!sameSourceHash) throw new Error("未取得同源发布哈希");
      if (sameSourceHash !== sha256) throw new Error("快照校验失败");
      if (cached && isSnapshotOlder(snapshot.revision, cached.revision, snapshot.generatedAt, cached.snapshot.generatedAt)) {
        return {
          snapshot: cached.snapshot,
          revision: cached.revision,
          sha256: cached.sha256,
          manifest: cached.manifest,
          fromCache: true,
          olderThanCurrent: true,
        };
      }
      const normalized = normalizeSnapshot(snapshot);
      await writeSnapshotCache(snapshot, normalized, null, sha256);
      markSnapshotSource(sourceKey, true);
      return { snapshot: normalized, revision: snapshot.revision || snapshot.generatedAt || "", sha256, manifest: null, fromCache: false };
    } catch (error) {
      lastError = error;
      markSnapshotSource(sourceKey, false);
    } finally {
      clearTimeout(timer);
    }
  }
  throw lastError || new Error("无法加载榜单数据");
}

async function fetchJsonWithTimeout(url, timeoutMs) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const response = await fetch(url, {
      cache: "no-store",
      headers: { Accept: "application/json" },
      signal: controller.signal,
    });
    if (!response.ok) throw new Error(`HTTP ${response.status}`);
    return await response.json();
  } finally {
    clearTimeout(timer);
  }
}

async function fetchGithubContentsWithTimeout(url, timeoutMs) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const response = await fetch(url, {
      cache: "no-store",
      headers: { Accept: "application/vnd.github.raw+json" },
      signal: controller.signal,
    });
    if (!response.ok) throw new Error(`HTTP ${response.status}`);
    return decodeGithubContentsJson(await response.json());
  } finally {
    clearTimeout(timer);
  }
}

async function probeLegacySnapshotHashFor(snapshotUrl) {
  try {
    const response = await fetchTextWithTimeout(
      snapshotUrl.replace(/leaderboards\.json(?=$|\?)/, "leaderboards.json.sha256"),
      MANIFEST_TIMEOUT_MS,
      { Accept: "text/plain, application/vnd.github.raw" },
    );
    const hash = String(response || "").trim().split(/\s+/)[0].toLowerCase();
    return isSha256(hash) ? hash : "";
  } catch {
    return "";
  }
}

async function probeLegacySnapshotHash() {
  const ordered = [...SNAPSHOT_URLS].map((url) => ({
    url,
    priority: snapshotSourcePriority(url, location.href),
  }))
    .filter(({ priority }) => priority <= 2)
    .sort((left, right) => left.priority - right.priority);
  for (const { url } of ordered) {
    const sourceKey = sourceHealthKey(url);
    if (isSourceCoolingDown(sourceKey)) continue;
    try {
      const response = await fetchTextWithTimeout(
        url.replace(/leaderboards\.json(?=$|\?)/, "leaderboards.json.sha256"),
        MANIFEST_TIMEOUT_MS,
        { Accept: "text/plain, application/vnd.github.raw" },
      );
      const hash = String(response || "").trim().split(/\s+/)[0].toLowerCase();
      if (!isSha256(hash)) {
        markSnapshotSource(sourceKey, false);
        continue;
      }
      markSnapshotSource(sourceKey, true);
      return hash;
    } catch {
      markSnapshotSource(sourceKey, false);
      continue;
    }
  }
  return "";
}

async function fetchTextWithTimeout(url, timeoutMs, headers = {}) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const response = await fetch(url, {
      cache: "no-store",
      headers,
      signal: controller.signal,
    });
    if (!response.ok) throw new Error(`HTTP ${response.status}`);
    return await response.text();
  } finally {
    clearTimeout(timer);
  }
}

async function fetchSnapshotBytes(url) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), SNAPSHOT_TIMEOUT_MS);
  try {
    const response = await fetch(url, {
      cache: "no-store",
      headers: { Accept: "application/vnd.github.raw+json" },
      signal: controller.signal,
    });
    if (!response.ok) throw new Error(`HTTP ${response.status}`);
    const bytes = await response.arrayBuffer();
    const snapshot = JSON.parse(new TextDecoder().decode(bytes));
    if (snapshot?.schemaVersion !== 3 || !snapshot.entriesByBoard) throw new Error("快照格式不支持");
    return { snapshot, sha256: await sha256Hex(bytes) };
  } finally {
    clearTimeout(timer);
  }
}

async function sha256Hex(bytes) {
  if (!globalThis.crypto?.subtle) return "";
  const digest = await crypto.subtle.digest("SHA-256", bytes);
  return [...new Uint8Array(digest)].map((value) => value.toString(16).padStart(2, "0")).join("");
}

function cacheStorageAvailable() {
  return typeof caches !== "undefined" && typeof Response !== "undefined";
}

async function readSnapshotCache() {
  if (!cacheStorageAvailable()) return null;
  try {
    const cache = await caches.open(SNAPSHOT_CACHE_NAME);
    const [dataResponse, metaResponse] = await Promise.all([
      cache.match(SNAPSHOT_CACHE_DATA_URL),
      cache.match(SNAPSHOT_CACHE_META_URL),
    ]);
    if (!dataResponse || !metaResponse) return null;
    const meta = await metaResponse.json();
    // Clone before consuming the body: Response.clone() is only valid while the
    // original body is still unread.
    const cachedBytes = await dataResponse.clone().arrayBuffer();
    const snapshot = JSON.parse(new TextDecoder().decode(cachedBytes));
    if (snapshot?.schemaVersion !== 3 || !snapshot.entriesByBoard || !isSha256(meta.sha256)) return null;
    const cachedHash = await sha256Hex(cachedBytes);
    const sourceSha256 = String(meta.sourceSha256 || meta.sha256).trim().toLowerCase();
    const manifest = normalizeSnapshotManifest(meta.manifest);
    if (!cacheIntegrityMatches(cachedHash, meta.sha256, sourceSha256, manifest)) return null;
    return {
      snapshot: normalizeSnapshot(snapshot),
      sha256: sourceSha256,
      revision: manifest?.revision || snapshot.revision || snapshot.generatedAt || "",
      manifest,
    };
  } catch {
    return null;
  }
}

async function writeSnapshotCache(snapshot, normalized, manifest, sha256) {
  if (!cacheStorageAvailable() || !isSha256(sha256)) return;
  try {
    const cache = await caches.open(SNAPSHOT_CACHE_NAME);
    const serialized = JSON.stringify(normalized);
    const serializedHash = await sha256Hex(new TextEncoder().encode(serialized));
    if (!serializedHash) return;
    const metadata = new Response(JSON.stringify({
      sha256: serializedHash,
      sourceSha256: sha256,
      manifest,
      revision: manifest?.revision || normalized.generatedAt || "",
      cachedAt: new Date().toISOString(),
    }), {
      headers: { "Content-Type": "application/json; charset=utf-8" },
    });
    // Delete metadata before replacing the bytes, then write it last. A tab
    // interrupted between puts therefore sees an incomplete pair on next read
    // rather than a new payload paired with stale metadata.
    await cache.delete(SNAPSHOT_CACHE_META_URL);
    await cache.put(SNAPSHOT_CACHE_DATA_URL, new Response(serialized, {
      headers: { "Content-Type": "application/json; charset=utf-8" },
    }));
    await cache.put(SNAPSHOT_CACHE_META_URL, metadata);
  } catch {
    // Cache Storage can be unavailable in private mode or full quota. The live
    // snapshot remains usable even when persistence fails.
  }
}

function isStrictlyNewerSnapshot(candidate, current) {
  if (!candidate) return false;
  if (!current) return true;
  if (candidate.olderThanCurrent) return false;
  const comparison = compareSnapshotRevisions(candidate.revision, current.revision);
  if (comparison !== 0) return comparison > 0;
  const candidateTime = Date.parse(candidate.snapshot?.generatedAt || "");
  const currentTime = Date.parse(current.snapshot?.generatedAt || "");
  return Number.isFinite(candidateTime) && Number.isFinite(currentTime)
    && candidateTime > currentTime;
}

function normalizeSnapshot(snapshot) {
  const entriesByBoard = Object.fromEntries(
    Object.entries(snapshot.entriesByBoard || {}).map(([slug, entries]) => [
      slug,
      entries.map(normalizeEntry),
    ]),
  );
  const models = Object.fromEntries(
    Object.entries(snapshot.models || {}).map(([slug, model]) => [
      slug,
      normalizeModel(model),
    ]),
  );

  const normalized = {
    ...snapshot,
    boards: (snapshot.boards || []).map((board) => ({
      ...board,
      sourceId: board.source_id || board.sourceId,
      scoreType: board.score_type || board.scoreType,
      kind: board.kind,
      category: board.category,
      release: board.release,
      lastSuccessAt: board.last_success_at || board.lastSuccessAt,
      modelCount: board.model_count,
      upstreamUpdatedAt: board.evaluation?.upstreamUpdatedAt || null,
    })),
    entriesByBoard,
    models,
    usageRanking: snapshot.usageRanking ? {
      ...snapshot.usageRanking,
      weekLabel: snapshot.usageRanking.week_label,
      totalTokens: snapshot.usageRanking.total_tokens,
      platformWow: snapshot.usageRanking.platform_wow,
      generatedAt: snapshot.usageRanking.generated_at,
      entries: (snapshot.usageRanking.entries || []).map((entry) => ({
        ...entry,
        modelUrl: entry.model_url,
      })),
    } : null,
    news: snapshot.news ? {
      ...snapshot.news,
      generatedAt: snapshot.news.generated_at,
      articles: (snapshot.news.articles || []).map((article) => ({
        ...article,
        publishedAt: article.published_at,
      })),
    } : null,
    hardware: snapshot.hardware || null,
  };
  normalized.boardBySlug = Object.fromEntries(normalized.boards.map((board) => [board.slug, board]));
  normalized.scoreRanges = Object.fromEntries(Object.entries(entriesByBoard).map(([slug, entries]) => {
    const scores = entries.map((entry) => entry.score).filter(Number.isFinite);
    return [slug, scores.length ? { min: Math.min(...scores), max: Math.max(...scores) } : { min: null, max: null }];
  }));
  normalized.entriesByModel = Object.create(null);
  for (const [boardSlug, entries] of Object.entries(entriesByBoard)) {
    for (const entry of entries) {
      entry.searchFields = [entry.displayName, entry.vendor, entry.slug].map(normalizeModelSearch);
      entry.searchText = [entry.displayName, entry.vendor, entry.slug].map(value => String(value || "").toLowerCase());
      (normalized.entriesByModel[entry.slug] ||= []).push({ boardSlug, entry });
    }
  }
  normalized.modelCatalog = Object.values(models);
  normalized.boardEntries = Object.fromEntries(Object.entries(entriesByBoard).map(([slug, entries]) => [slug, {
    entries,
    vendors: [...new Set(entries.map(entry => entry.vendor).filter(Boolean))].sort(),
    licenses: [...new Set(entries.map(entry => entry.license).filter(Boolean))].sort(),
  }]));
  return normalized;
}

function normalizeEntry(entry) {
  return {
    ...entry,
    displayName: entry.display_name || entry.displayName || entry.slug,
    paramsB: entry.params_b,
    contextWindow: entry.context_window,
    releaseDate: entry.release_date,
    priceIn: entry.price_in,
    priceOut: entry.price_out,
    sourceUrl: entry.source_url,
    fetchedAt: entry.fetched_at,
  };
}

function normalizeModel(model) {
  return {
    ...model,
    displayName: model.display_name || model.displayName || model.slug,
    paramsB: model.params_b,
    contextWindow: model.context_window,
    sourceUrl: model.source_url,
    fetchedAt: model.fetched_at,
    releaseDate: model.release_date,
    releaseDateSourceUrl: model.release_date_source_url,
    priceIn: model.price_in ?? model.priceIn,
    priceOut: model.price_out ?? model.priceOut,
  };
}

function parseHash() {
  const hash = location.hash.replace(/^#\/?/, "");
  const [path, slug] = hash.split("/");
  if (path === "trends") return { view: "trends" };
  if (path === "devices") return { view: "devices" };
  if (path === "select") return { view: "select" };
  if (path === "sources") return { view: "sources" };
  if (path === "compare") return { view: "compare" };
  if (path === "model" && slug) return { view: "leaderboard", slug: decodeURIComponent(slug) };
  return { view: "leaderboard" };
}

function render() {
  if (state.loading || !state.snapshot) return;
  const route = parseHash();
  markActiveNavigation(route.view);
  renderDataMeta();
  if (route.slug && findModel(route.slug)) openModal(route.slug);
  if (route.view === "compare") {
    closeModal();
    app.innerHTML = comparisonTemplate();
    bindComparison();
    return;
  }

  if (route.view === "trends") {
    app.innerHTML = trendsTemplate();
    bindTrends();
    return;
  }

  if (route.view === "devices") {
    app.innerHTML = devicesTemplate();
    bindDevices();
    return;
  }

  if (route.view === "select") {
    app.innerHTML = selectTemplate();
    bindSelect();
    return;
  }

  if (route.view === "sources") {
    app.innerHTML = sourcesTemplate();
    bindSources();
    return;
  }

  app.innerHTML = leaderboardTemplate();
  bindLeaderboard();
}

function markActiveNavigation(view) {
  const active = view === "leaderboard" ? "leaderboard" : view;
  const dimensions = Object.fromEntries(DIMENSIONS.map((dimension) => [dimension.slug, dimension.name]));
  if (["leaderboard", "select", "trends", "devices", "sources", "compare"].includes(active)) {
    const name = VIEW_META[active]?.name || VIEW_META.leaderboard.name;
    const eyebrow = active === "leaderboard"
      ? `DISCOVER / ${dimensions[state.dimension] || "综合"}`
      : VIEW_META[active]?.eyebrow || VIEW_META.leaderboard.eyebrow;
    const currentName = document.getElementById("current-view-name");
    const currentEyebrow = document.getElementById("current-view-eyebrow");
    if (currentName) currentName.textContent = name;
    if (currentEyebrow) currentEyebrow.textContent = eyebrow;
  }
  document.querySelectorAll("[data-view]").forEach((node) => {
    node.classList.toggle("active", node.dataset.view === active);
    if (node.closest("nav")) {
      if (node.dataset.view === active) node.setAttribute("aria-current", "page");
      else node.removeAttribute("aria-current");
    }
  });
  document.body.dataset.view = active;
  renderCompareTray();
}

function initAppShell() {
  document.querySelectorAll("[data-nav-open]").forEach((node) => {
    node.addEventListener("click", openAppNav);
  });
  document.querySelectorAll("[data-nav-close]").forEach((node) => {
    node.addEventListener("click", closeAppNav);
  });
  document.querySelector("[data-clear-compare]")?.addEventListener("click", () => {
    state.comparison = [];
    state.notice = "";
    saveComparison(storage, state.comparison);
    renderCompareTray();
    if (parseHash().view === "compare") render();
  });
  renderCompareTray();
}

function openAppNav() {
  sidebar.classList.add("is-open");
  document.body.classList.add("nav-open");
  const trigger = document.querySelector("[data-nav-open]");
  trigger?.setAttribute("aria-expanded", "true");
  sidebar.querySelector(".sidebar-close")?.focus();
}

function closeAppNav() {
  sidebar.classList.remove("is-open");
  document.body.classList.remove("nav-open");
  document.querySelectorAll("[data-nav-open]").forEach((node) => node.setAttribute("aria-expanded", "false"));
}

function initGlobalSearch() {
  document.querySelectorAll("[data-search-open]").forEach((node) => {
    node.addEventListener("click", openGlobalSearch);
  });
  document.querySelectorAll("[data-search-close]").forEach((node) => {
    node.addEventListener("click", () => closeGlobalSearch());
  });
  searchInput.addEventListener("input", () => renderGlobalSearch(searchInput.value));
  searchInput.addEventListener("keydown", (event) => {
    if (event.key === "ArrowDown") {
      event.preventDefault();
      focusSearchResult(1);
    }
    if (event.key === "Enter") {
      event.preventDefault();
      const first = searchResults.querySelector("[data-search-model]");
      if (first) openSearchModel(first.dataset.searchModel);
    }
    if (event.key === "Escape") {
      event.preventDefault();
      closeGlobalSearch();
    }
  });
  searchOverlay.addEventListener("keydown", (event) => {
    if (event.key !== "Tab") return;
    const focusable = [...searchOverlay.querySelectorAll("input, button, [data-search-model]")]
      .filter((node) => !node.disabled && node.offsetParent !== null);
    if (!focusable.length) return;
    const first = focusable[0];
    const last = focusable.at(-1);
    if (event.shiftKey && document.activeElement === first) {
      event.preventDefault();
      last.focus();
    } else if (!event.shiftKey && document.activeElement === last) {
      event.preventDefault();
      first.focus();
    }
  });
  document.addEventListener("keydown", (event) => {
    if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === "k") {
      event.preventDefault();
      openGlobalSearch();
    }
  });
}

function openGlobalSearch() {
  searchOverlay.hidden = false;
  document.body.style.overflow = "hidden";
  closeAppNav();
  renderGlobalSearch(searchInput.value);
  requestAnimationFrame(() => searchInput.focus());
}

function closeGlobalSearch(restoreFocus = true) {
  if (searchOverlay.hidden) return;
  searchOverlay.hidden = true;
  document.body.style.overflow = modal.hidden ? "" : "hidden";
  if (restoreFocus) document.querySelector("[data-search-open]")?.focus({ preventScroll: true });
}

function renderGlobalSearch(query = "") {
  if (!state.snapshot) {
    searchResults.innerHTML = `<p class="search-empty">正在加载模型数据…</p>`;
    return;
  }
  const matcher = createModelQueryMatcher(query);
  const seen = new Set();
  const models = [...Object.values(state.snapshot.models), ...state.snapshot.modelCatalog]
    .filter((model) => model?.slug && !seen.has(model.slug) && seen.add(model.slug))
    .filter((model) => matcher(String(model.displayName || model.display_name || model.slug), model.vendor, model.slug))
    .sort((a, b) => [
      String(b.displayName || b.display_name || "").localeCompare(String(a.displayName || a.display_name || ""), "zh-CN"),
    ])
    .slice(0, 12);
  if (!models.length) {
    searchResults.innerHTML = `<p class="search-empty">没有找到匹配的模型。<small>可以试试模型全名、厂商或 slug。</small></p>`;
    return;
  }
  searchResults.innerHTML = models.map((model) => {
    const record = state.snapshot.entriesByModel[model.slug]?.[0]?.entry;
    const displayName = model.displayName || model.display_name || record?.displayName || model.slug;
    const vendor = model.vendor || record?.vendor || "厂商未提供";
    const score = primaryDetailScore((state.snapshot.entriesByModel[model.slug] || []).map(({ boardSlug, entry }) => {
      const board = state.snapshot.boardBySlug[boardSlug];
      const range = state.snapshot.scoreRanges[boardSlug] || {};
      return {
        boardSlug,
        dimension: board?.dimension || boardSlug,
        boardName: board?.name || boardSlug,
        rank: entry.rank,
        score: Number.isFinite(entry.score) ? entry.score : null,
        unit: scoreUnit(board),
        scoreMin: range.min,
        scoreMax: range.max,
      };
    }));
    return `
      <button class="global-search-result" type="button" role="option" data-search-model="${escapeAttr(model.slug)}">
        ${vendorIcon(vendor)}
        <span class="search-result-copy"><strong>${escapeHtml(displayName)}</strong><small>${escapeHtml(vendor)}</small></span>
        <span class="search-result-score">${score ? `<b>${escapeHtml(score.score ?? "—")}</b><small>${escapeHtml(score.boardName || "本榜")}</small>` : `<b>OPEN</b><small>查看资料</small>`}</span>
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M5 12h14"/><path d="m13 6 6 6-6 6"/></svg>
      </button>
    `;
  }).join("");
  searchResults.querySelectorAll("[data-search-model]").forEach((node) => {
    node.addEventListener("click", () => openSearchModel(node.dataset.searchModel));
    node.addEventListener("keydown", (event) => {
      if (event.key === "Enter" || event.key === " ") {
        event.preventDefault();
        openSearchModel(node.dataset.searchModel);
      }
    });
  });
}

function focusSearchResult(direction) {
  const items = [...searchResults.querySelectorAll("[data-search-model]")];
  if (items.length) items[direction > 0 ? 0 : items.length - 1].focus();
}

function openSearchModel(slug) {
  if (!slug) return;
  closeGlobalSearch(false);
  location.hash = `#/model/${encodeURIComponent(slug)}`;
  openModal(slug);
}

function renderCompareTray() {
  const tray = document.getElementById("compare-tray");
  if (!tray) return;
  const selected = state.comparison || [];
  tray.hidden = selected.length === 0 || state.loading || !state.snapshot;
  document.documentElement.classList.toggle("has-saved-comparison", !tray.hidden);
  document.getElementById("compare-tray-count").textContent = `${selected.length}/4`;
  document.getElementById("sidebar-compare-count").textContent = String(selected.length);
  document.getElementById("compare-tray-models").innerHTML = selected.map((slug) => {
    const record = state.snapshot?.entriesByModel?.[slug]?.[0]?.entry;
    const model = state.snapshot?.models?.[slug];
    const name = model?.displayName || record?.displayName || slug;
    return `<span title="${escapeAttr(name)}">${escapeHtml(name)}</span>`;
  }).join("");
}

function renderDataMeta() {
  const generated = formatDate(state.snapshot.generatedAt);
  const sourceNames = (state.snapshot.sources || []).map(x => x.name || x.id).filter(Boolean);
  document.getElementById("data-meta").textContent = `快照生成：${generated} · 来源：${sourceNames.join(" / ") || state.snapshot.source?.name || "见各榜单"}`;
  const date = document.getElementById("sidebar-date");
  const sources = document.getElementById("sidebar-source-count");
  const topbar = document.getElementById("topbar-snapshot");
  if (date) date.textContent = `数据更新 ${generated}`;
  if (sources) sources.textContent = `${formatNumber(state.snapshot.boards?.length || 0)} 个榜单 · ${formatNumber(sourceNames.length)} 个来源`;
  if (topbar) topbar.textContent = `快照 ${generated}`;
  renderCompareTray();
}

function uniqueSnapshotModelCount() {
  return new Set([
    ...Object.keys(state.snapshot.models || {}),
    ...Object.keys(state.snapshot.entriesByModel || {}),
  ]).size;
}

function vendorIcon(vendor) {
  const raw = String(vendor || "").trim();
  const key = raw.toLowerCase();
  const spec = VENDOR_COLORS.find((item) => item.test(key)) || {};
  const fallback = spec.fallback || fallbackVendorLabel(raw);
  const color = spec.color || "#5B6472";
  return `<span class="vendor-icon" style="--vendor-color:${color}" aria-hidden="true">${escapeHtml(fallback)}</span>`;
}

function fallbackVendorLabel(vendor) {
  const letters = String(vendor || "").match(/[a-zA-Z]+/g) || [];
  const label = letters.slice(0, 2).map((part) => part[0].toUpperCase()).join("");
  if (label) return label;
  return String(vendor || "").trim().slice(0, 1) || "AI";
}

function scoreColor(score, minScore = 0, maxScore = 100) {
  if (score == null || Number.isNaN(score)) return "#5D6675";
  if (minScore == null || maxScore == null || maxScore <= minScore) return "#5D6675";
  return `rgb(${rgbForScoreRatio(scoreRatio(score, minScore, maxScore)).join(" ")})`;
}

function scoreRatio(score, minScore = 0, maxScore = 100) {
  if (score == null || Number.isNaN(score) || minScore == null || maxScore == null || maxScore <= minScore) return 0;
  return Math.min(Math.max((Number(score) - minScore) / (maxScore - minScore), 0), 1);
}

function rgbForScoreRatio(ratio) {
  const low = [239, 68, 68];
  const mid = [245, 158, 11];
  const high = [34, 197, 94];
  const mix = (from, to, amount) => from.map((value, index) => Math.round(value + (to[index] - value) * amount));
  return ratio < .5 ? mix(low, mid, ratio * 2) : mix(mid, high, (ratio - .5) * 2);
}

function rankColor(rank) {
  if (rank === 1) return "#D97706";
  if (rank === 2) return "#64748B";
  if (rank === 3) return "#B45309";
  return null;
}

function renderError(error) {
  app.innerHTML = `
    <section class="panel error-state">
      <h1>榜单加载失败</h1>
      <p>${escapeHtml(error.message || "网络请求失败")}。请检查网络后重试，或直接访问开放仓库。</p>
      <button class="retry-button" type="button" onclick="location.reload()">重新加载</button>
    </section>
  `;
}

function leaderboardTemplate() {
  const boards = boardsForDimension(state.dimension);
  if (!boards.some((board) => board.slug === state.board)) {
    state.board = boards[0]?.slug || state.board;
  }
  const entries = filteredEntries();
  const generated = formatDate(state.snapshot.generatedAt);
  const overview = leaderboardOverview();
  const currentBoard = state.snapshot.boardBySlug[state.board] || {};
  const currentSource = currentBoard.source
    || (state.snapshot.sources || []).find((source) => source.id === currentBoard.sourceId)
    || {};
  const currentMetric = currentBoard.metric || {};
  const currentHealth = currentBoard.health || {};
  const currentVersion = currentBoard.evaluation?.version || currentBoard.release;
  const currentSuccess = currentHealth.lastSuccessAt || currentBoard.lastSuccessAt;
  const currentStatus = boardStatus(currentBoard);
  const hasActiveFilters = state.query || state.vendor || state.license || state.region || state.favoritesOnly;
  const activeDimension = DIMENSIONS.find((item) => item.slug === state.dimension);
  const boardTab = ["ranking", "context", "history", "analysis"].includes(state.boardTab)
    ? state.boardTab
    : "ranking";

  return `
    <header class="workspace-head discovery-head">
      <div class="workspace-head-copy">
        <span class="workspace-eyebrow">DISCOVER / ${escapeHtml(activeDimension?.name || "模型")}</span>
        <h1>模型情报，先看清尺子</h1>
        <p>同一榜内比较能力、成本与速度；不把不同来源的分数压成一个总分。</p>
      </div>
      <div class="workspace-head-meta">
        <span><b>${formatNumber(state.snapshot.boards?.length || 0)}</b> 个榜单</span>
        <span><b>${formatNumber(uniqueSnapshotModelCount())}</b> 个模型</span>
        <span>快照 ${escapeHtml(generated)}</span>
      </div>
    </header>

    <div class="discovery-layout">
      <aside class="discovery-rail" aria-label="榜单浏览">
        <div class="rail-heading">
          <span>发现方式</span>
          <button class="rail-filter-button" type="button" data-filter-toggle aria-label="打开筛选" aria-expanded="${state.filtersOpen}">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4 6h16"/><path d="M7 12h10"/><path d="M10 18h4"/></svg>
            <span>筛选</span>
            ${hasActiveFilters ? `<i aria-hidden="true"></i>` : ""}
          </button>
        </div>
        <div class="dimension-nav" role="tablist" aria-label="榜单维度">
          ${DIMENSIONS.map((dimension) => {
            const count = state.snapshot.boards.filter((board) => board.dimension === dimension.slug && !board.historical).length;
            return `
              <button class="${dimension.slug === state.dimension ? "active" : ""}" type="button" role="tab" aria-selected="${dimension.slug === state.dimension}" data-dimension="${dimension.slug}">
                <span>${escapeHtml(dimension.name)}</span>
                <b>${formatNumber(count)}</b>
              </button>
            `;
          }).join("")}
        </div>
        <div class="rail-divider"></div>
        <div class="rail-source-head">
          <span>数据来源</span>
          <small>${boards.length} 个可用榜单</small>
        </div>
        ${sourceOptions(state.snapshot.boards.filter((board) => board.dimension === state.dimension))}
        <div class="rail-board-list" role="listbox" aria-label="当前维度榜单">
          ${boards.map((board) => `
            <button class="${board.slug === state.board ? "active" : ""}" type="button" role="option" aria-selected="${board.slug === state.board}" data-board="${escapeAttr(board.slug)}">
              <span>${escapeHtml(board.name)}</span>
              <small>${formatNumber(state.snapshot.entriesByBoard[board.slug]?.length || 0)}</small>
            </button>
          `).join("")}
        </div>
        <div class="rail-guide-card">
          <span>不知道怎么选？</span>
          <strong>先选评价视角</strong>
          <p>盲测偏好、动态题集、专项代码与真实使用热度各有用途。</p>
          <a href="#/sources">查看榜单指南 <span aria-hidden="true">→</span></a>
        </div>
      </aside>

      <section class="discovery-workbench">
        <div class="board-toolbar">
          <div class="board-toolbar-copy">
            <span class="board-toolbar-source">${escapeHtml(currentSource.name || currentBoard.sourceId || "来源未分类")}</span>
            <h2>${escapeHtml(currentBoard.name || state.board)}</h2>
            <div class="board-toolbar-facts">
              <span>单位 <b>${escapeHtml(currentMetric.unit || "未定义")}</b></span>
              <span>抓取 <b>${escapeHtml(currentSuccess ? formatDate(currentSuccess) : "未提供")}</b></span>
              ${currentStatus.stale || !currentSuccess ? `<span class="status-badge">${escapeHtml(!currentSuccess ? "抓取时间未知" : "缓存可能过期")}</span>` : ""}
              ${currentHealth.latestAttemptStatus === "error" ? `<span class="status-badge status-badge-failed">最近抓取失败</span>` : ""}
            </div>
          </div>
          <div class="board-toolbar-actions">
            <button class="outline-action" type="button" data-board-tab-shortcut="context">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="9"/><path d="M12 11v5"/><path d="M12 8h.01"/></svg>
              评测口径
            </button>
            <button class="icon-action" type="button" data-filter-toggle aria-label="打开筛选" aria-expanded="${state.filtersOpen}">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4 6h16"/><path d="M7 12h10"/><path d="M10 18h4"/></svg>
            </button>
          </div>
        </div>

        <div class="board-tabs" role="tablist" aria-label="当前榜单内容">
          ${[
            ["ranking", "排名", `${entries.length}`],
            ["context", "口径", currentVersion || "来源"],
            ["history", "历史", String(state.snapshot.historyByBoard?.[state.board]?.length || 0)],
            ["analysis", "分析", "图表"],
          ].map(([id, label, meta]) => `
            <button class="${boardTab === id ? "active" : ""}" type="button" role="tab" aria-selected="${boardTab === id}" data-board-tab="${id}">
              <span>${escapeHtml(label)}</span><small>${escapeHtml(meta)}</small>
            </button>
          `).join("")}
        </div>

        <div class="ranking-controls" ${boardTab === "ranking" ? "" : "hidden"}>
          <div class="ranking-search-row">
            <label class="search-field table-search-field">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="11" cy="11" r="7"/><path d="m21 21-4.35-4.35"/></svg>
              <input id="search-input" type="search" value="${escapeAttr(state.query)}" aria-label="搜索当前榜单模型" placeholder="在当前榜单搜索模型、厂商或 slug" autocomplete="off">
            </label>
            <label class="compact-select">排序
              <select id="sort-select" aria-label="排序方式">
                <option value="rank" ${state.sort === "rank" ? "selected" : ""}>按名次</option>
                <option value="score" ${state.sort === "score" ? "selected" : ""}>按分数</option>
                <option value="price" ${state.sort === "price" ? "selected" : ""}>按价格</option>
                <option value="release" ${state.sort === "release" ? "selected" : ""}>按上新</option>
              </select>
            </label>
            <span class="ranking-result-summary" id="result-summary" aria-live="polite">${formatNumber(entries.length)} / ${formatNumber(state.snapshot.entriesByBoard[state.board]?.length || 0)} 条</span>
            <button class="favorite-filter" type="button" data-favorites-toggle aria-pressed="${state.favoritesOnly}">
              <svg viewBox="0 0 24 24" fill="${state.favoritesOnly ? "currentColor" : "none"}" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m12 3 2.8 5.7 6.2.9-4.5 4.4 1.1 6.2L12 17.3l-5.6 2.9 1.1-6.2L3 9.6l6.2-.9L12 3Z"/></svg>
              收藏 <span>${favorites.size}</span>
            </button>
          </div>
          <div class="active-filter-bar" ${state.filtersOpen ? "" : "hidden"}>
            <label>厂商
              <select id="vendor-select" aria-label="厂商筛选">${vendorOptions()}</select>
            </label>
            <label>归属
              <select id="region-select" aria-label="开发者归属筛选"><option value="">全部归属</option><option value="domestic" ${state.region === "domestic" ? "selected" : ""}>国内</option><option value="international" ${state.region === "international" ? "selected" : ""}>国外</option><option value="unknown" ${state.region === "unknown" ? "selected" : ""}>归属未知</option></select>
            </label>
            <label>许可
              <select id="license-select" aria-label="许可筛选">${licenseOptions()}</select>
            </label>
            <button class="clear-filter-action" type="button" id="clear-filters" ${hasActiveFilters ? "" : "disabled"}>清除筛选</button>
            <p><span aria-hidden="true">i</span> 归属按开发者厂商识别，不代表 API 部署位置。</p>
          </div>
          ${state.notice ? `<p class="ranking-notice" role="status">${escapeHtml(state.notice)}</p>` : ""}
        </div>

        <section class="board-tab-panel ranking-panel" data-board-panel="ranking" ${boardTab === "ranking" ? "" : "hidden"}>
          <div class="ranking-table-shell">
            <div class="table-scroll" tabindex="0" role="region" aria-label="模型榜单，可横向滚动">
              <table class="data-table">
                <thead>
                  <tr>
                    <th>名次</th><th>模型</th><th>本榜成绩${currentMetric.unit ? `（${escapeAttr(currentMetric.unit)}）` : ""}</th><th>混合价 / 1M</th><th>上下文</th><th>发布</th><th>收藏 / 对比</th>
                  </tr>
                </thead>
                <tbody id="table-body">${tableRows(entries)}</tbody>
              </table>
            </div>
            <div id="results-empty" class="empty-state" ${entries.length ? "hidden" : ""}>没有符合条件的模型。</div>
          </div>
          <p class="table-footnote"><span>价格口径</span> 混合价按 (输入 ×3 + 输出) ÷4 估算；USD 暂按 7.2 换算人民币。收藏与对比只保存在当前浏览器。</p>
        </section>

        <section class="board-tab-panel context-panel" data-board-panel="context" ${boardTab === "context" ? "" : "hidden"}>
          <section class="board-context compact-board-context" aria-label="当前榜单信息">
            <div class="board-context-heading">
              <div>
                <h2>${escapeHtml(currentBoard.name || state.board)}</h2>
                <div class="board-context-quick">
                  <span>${escapeHtml(currentSource.name || currentBoard.sourceId || "来源未分类")}</span>
                  <span>单位 <strong>${escapeHtml(currentMetric.unit || "未定义")}</strong></span>
                  <span>抓取 <strong>${escapeHtml(currentSuccess ? formatDate(currentSuccess) : "未提供")}</strong></span>
                </div>
              </div>
              <details class="board-context-details">
                <summary>评测版本与指标口径</summary>
                <dl class="board-context-facts">
                  <div><dt>评测版本</dt><dd>${escapeHtml(currentVersion || "未提供")}</dd></div>
                  <div><dt>榜单记录</dt><dd>${formatNumber(state.snapshot.entriesByBoard[state.board]?.length || 0)}</dd></div>
                  <div><dt>最近成功抓取</dt><dd>${escapeHtml(currentSuccess ? fullTime(currentSuccess) : "未提供")}</dd></div>
                </dl>
                <p class="board-context-note"><strong>指标口径：</strong>${escapeHtml(metricExplanation(currentBoard))} <span>抓取时间只表示本应用取得数据的时间，不代表上游刚刚更新。</span></p>
              </details>
            </div>
          </section>
          ${boardInfo(state.board)}
          ${benchmarkReferenceTemplate(state.board)}
          ${disclosure("筛选与价格说明", "归属按开发者厂商别名识别，不代表 API 部署位置；未识别厂商保留为未知。价格仅作估算，USD 暂按 7.2 换算人民币。")}
        </section>

        <section class="board-tab-panel history-panel-wrap" data-board-panel="history" ${boardTab === "history" ? "" : "hidden"}>
          ${historyTemplate(state.board) || `<div class="tab-empty-state"><strong>暂无历史快照</strong><p>当前榜单只有一次记录，尚不能计算真实历史变化。</p></div>`}
          <p class="tab-context-note">历史变化只使用真实成功抓取记录；评测版本变化时不推断名次升降。</p>
        </section>

        <section class="board-tab-panel analysis-panel" data-board-panel="analysis" ${boardTab === "analysis" ? "" : "hidden"}>
          <div class="metric-grid">
            ${overview.cards.map((item) => `
              <article class="metric-card" style="--metric-color:${item.color}">
                <span>${item.label}</span>
                <strong>${item.value}</strong>
                <small>${item.detail}</small>
              </article>
            `).join("")}
          </div>
          <div class="insight-grid">
            <section class="panel chart-panel">
              <div class="panel-head"><div><h2>价格分布</h2><p class="panel-sub">按当前榜混合价分层</p></div></div>
              <div class="panel-body">${priceDistribution(overview.priced)}</div>
            </section>
            <section class="panel chart-panel">
              <div class="panel-head"><div><h2>厂商集中度</h2><p class="panel-sub">上榜模型数量前 8 名</p></div></div>
              <div class="panel-body">${vendorDistribution(overview.vendorCounts)}</div>
            </section>
            <section class="panel chart-panel">
              <div class="panel-head"><div><h2>能力分布</h2><p class="panel-sub">当前榜成绩按 20 分一段分层</p></div></div>
              <div class="panel-body">${scoreDistribution(overview.scored)}</div>
            </section>
          </div>
          ${livebenchMatrix()}
        </section>

        <div class="board-pagination-note">
          <span>当前维度 <b>${escapeHtml(activeDimension?.name || "")}</b></span>
          <span>榜单来源 <b>${escapeHtml(currentSource.name || currentBoard.sourceId || "未提供")}</b></span>
          <a href="#/sources">怎么读这些成绩 <span aria-hidden="true">→</span></a>
        </div>
      </section>
    </div>
  `;
}

function leaderboardOverview() {
  const entries = filteredEntries();
  const scored = entries.filter((entry) => entry.score != null);
  const priced = entries.filter((entry) => entry.score != null && blendedPrice(entry) != null);
  const prices = priced.map((entry) => blendedPrice(entry)).sort((a, b) => a - b);
  const averageScore = scored.length ? scored.reduce((total, entry) => total + entry.score, 0) / scored.length : 0;
  const medianPrice = percentile(prices, .5);
  const latestDate = state.snapshot.generatedAt ? new Date(state.snapshot.generatedAt) : new Date();
  const cutoff = new Date(latestDate);
  cutoff.setDate(cutoff.getDate() - 30);
  const newCount = entries.filter((entry) => {
    const date = new Date(entry.releaseDate || "");
    return !Number.isNaN(date.getTime()) && date >= cutoff;
  }).length;
  const vendorCounts = Object.entries(
    entries.reduce((counts, entry) => {
      const vendor = entry.vendor || "未知厂商";
      counts[vendor] = (counts[vendor] || 0) + 1;
      return counts;
    }, {}),
  ).sort((a, b) => b[1] - a[1]);

  return {
    scored,
    priced,
    vendorCounts,
    cards: [
      { label: "当前榜模型样本", value: formatNumber(entries.length), detail: `${formatNumber(scored.length)} 个本榜已评分`, color: "#0EA5E9" },
      { label: "当前榜平均成绩", value: averageScore.toFixed(1), detail: `${formatNumber(scored.length)} 个样本；只属于当前榜`, color: "#22C55E" },
      { label: "混合价中位数", value: formatPrice(medianPrice), detail: "(输入 ×3 + 输出) ÷4", color: "#F59E0B" },
      { label: "近 30 日发布", value: formatNumber(newCount), detail: "按快照日期筛选当前榜", color: "#EC4899" },
    ],
  };
}

const LIVEBENCH_MATRIX_COLUMNS = [
  { slug: "livebench-overall", label: "综合" },
  { slug: "livebench-reasoning", label: "推理" },
  { slug: "livebench-coding", label: "代码" },
  { slug: "livebench-agentic-coding", label: "Agent 代码" },
  { slug: "livebench-math", label: "数学" },
  { slug: "livebench-data-analysis", label: "数据分析" },
  { slug: "livebench-writing", label: "语言" },
  { slug: "livebench-instruction-following", label: "指令遵循" },
];

function isLiveBenchBoard(board) {
  return ["livebench", "livebench_v2"].includes(board?.kind) || ["livebench", "livebench_v2"].includes(board?.scoreType);
}

function livebenchReleaseLabel() {
  const release = state.snapshot.benchmarkMeta?.livebench?.release;
  if (release) return release;
  return state.snapshot.boards.find(isLiveBenchBoard)?.release || "";
}

function livebenchMatrix() {
  const currentColumns = state.snapshot.boardBySlug["livebench-v2-overall"] ? [
    {slug:"livebench-v2-overall",label:"综合"},
    {slug:"livebench-v2-agent",label:"长期 Agent"},
    {slug:"livebench-v2-reasoning",label:"推理"},
    {slug:"livebench-v2-coding",label:"代码"},
    {slug:"livebench-v2-browser",label:"浏览器"},
    {slug:"livebench-v2-data-analysis",label:"数据分析"},
    {slug:"livebench-v2-research",label:"研究"},
    {slug:"livebench-v2-design",label:"设计"},
  ] : LIVEBENCH_MATRIX_COLUMNS;
  const available = currentColumns
    .map((column) => ({ ...column, board: state.snapshot.boards.find((board) => board.slug === column.slug) }))
    .filter((column) => column.board && (state.snapshot.entriesByBoard[column.slug] || []).length);
  const overall = available.find((column) => column.slug === "livebench-v2-overall" || column.slug === "livebench-overall");
  if (!overall || available.length < 2) return "";

  const entries = (state.snapshot.entriesByBoard[overall.slug] || []).slice().sort((a, b) => (a.rank || 999) - (b.rank || 999)).slice(0, 10);
  const byBoard = Object.fromEntries(available.map((column) => [column.slug, new Map(
    (state.snapshot.entriesByBoard[column.slug] || []).map((entry) => [entry.slug, entry]),
  )]));
  const ranges = Object.fromEntries(available.map((column) => {
    const values = (state.snapshot.entriesByBoard[column.slug] || []).map((entry) => entry.score).filter((score) => score != null);
    return [column.slug, { min: values.length ? Math.min(...values) : 0, max: values.length ? Math.max(...values) : 100 }];
  }));
  const release = livebenchReleaseLabel();
  const updated = formatDate(state.snapshot.generatedAt);

  return `
    <section class="panel livebench-matrix-panel">
      <div class="panel-head livebench-matrix-head">
        <div>
          <div class="eyebrow">LiveBench 多维评测</div>
          <h2>能力矩阵</h2>
          <p class="panel-sub">按综合榜前 10 名横向比较各能力，颜色越亮代表该分类内相对表现越强。列间不作统一尺度比较。</p>
        </div>
        <div class="benchmark-meta">
          <strong>${escapeHtml(release || "—")}</strong>
          <span>${available.length} 个分类 · 快照生成于 ${escapeHtml(updated)}</span>
        </div>
      </div>
      <div class="matrix-scroll">
        <table class="livebench-matrix">
          <thead>
            <tr>
              <th>模型</th>
              ${available.map((column) => `<th title="${escapeAttr(column.board.name)}">${escapeHtml(column.label)}</th>`).join("")}
            </tr>
          </thead>
          <tbody>
            ${entries.map((entry) => `
              <tr tabindex="0" data-slug="${escapeAttr(entry.slug)}">
                <th scope="row">
                  <span class="matrix-rank">#${entry.rank || "—"}</span>
                  <span class="matrix-model">${escapeHtml(entry.displayName)}</span>
                  <span class="matrix-vendor">${escapeHtml(entry.vendor || "未知厂商")}</span>
                </th>
                ${available.map((column) => {
                  const cell = byBoard[column.slug].get(entry.slug);
                  const range = ranges[column.slug];
                  const ratio = cell?.score == null ? 0 : scoreRatio(cell.score, range.min, range.max);
                  const color = cell?.score == null ? "#94A3B8" : scoreColor(cell.score, range.min, range.max);
                  return `<td class="matrix-score" style="--matrix-color:${color};--matrix-ratio:${(ratio * 100).toFixed(1)}%">${cell?.score == null ? "—" : cell.score.toFixed(1)}<span></span></td>`;
                }).join("")}
              </tr>
            `).join("")}
          </tbody>
        </table>
      </div>
    </section>
  `;
}

function percentile(sortedValues, ratio) {
  if (!sortedValues.length) return null;
  const position = (sortedValues.length - 1) * ratio;
  const lower = Math.floor(position);
  const upper = Math.ceil(position);
  if (lower === upper) return sortedValues[lower];
  return sortedValues[lower] + (sortedValues[upper] - sortedValues[lower]) * (position - lower);
}

function priceDistribution(entries) {
  const bands = [
    { label: "免费", test: (price) => price === 0 },
    { label: "≤¥1", test: (price) => price > 0 && price <= 1 },
    { label: "¥1-5", test: (price) => price > 1 && price <= 5 },
    { label: "¥5-20", test: (price) => price > 5 && price <= 20 },
    { label: ">¥20", test: (price) => price > 20 },
  ];
  const priced = entries.filter((entry) => blendedPrice(entry) != null);
  const max = Math.max(...bands.map((band) => priced.filter((entry) => band.test(blendedPrice(entry))).length), 1);
  return `
    <div class="distribution-list">
      ${bands.map((band, index) => {
        const count = priced.filter((entry) => band.test(blendedPrice(entry))).length;
        return `
          <div class="distribution-row">
            <span>${band.label}</span>
            <span class="distribution-bar"><i style="width:${Math.max((count / max) * 100, count ? 2 : 0)}%;--bar-delay:${index * 65}ms"></i></span>
            <strong>${count}</strong>
          </div>
        `;
      }).join("")}
    </div>
  `;
}

function vendorDistribution(counts) {
  const items = counts.slice(0, 8);
  const max = Math.max(...items.map(([, count]) => count), 1);
  return `
    <div class="distribution-list">
      ${items.map(([vendor, count], index) => `
        <div class="distribution-row">
          <span class="distribution-name" title="${escapeAttr(vendor)}">${escapeHtml(vendor)}</span>
          <span class="distribution-bar"><i style="width:${Math.max((count / max) * 100, 4)}%;--bar-delay:${index * 55}ms"></i></span>
          <strong>${count}</strong>
        </div>
      `).join("")}
    </div>
  `;
}

function tableRows(entries) {
  const scoredCount = entries.filter((entry) => entry.score != null).length;
  return entries.map((entry, index) => {
    const price = blendedPrice(entry);
    const rank = entry.rank || index + 1;
    const rankColorValue = rankColor(rank);
    const board = state.snapshot.boardBySlug[state.board] || {};
    const metric = board.metric || {};
    return `
      <tr tabindex="0" data-slug="${escapeAttr(entry.slug)}">
        <td class="rank-cell">
          <span class="rank-badge" ${rankColorValue ? `style="--rank-color:${rankColorValue}"` : ""}>${rank}</span>
        </td>
        <td>
          <div class="model-cell">
            ${vendorIcon(entry.vendor)}
            <span class="model-info">
              <span class="model-name">${escapeHtml(entry.displayName)}</span>
              <span class="model-vendor">${escapeHtml(entry.vendor || "未知厂商")}${entry.releaseDate ? ` · 发布 ${escapeHtml(formatDate(entry.releaseDate))}` : ""}</span>
            </span>
          </div>
        </td>
        <td class="score-cell">${scoreCell(entry, scoredCount, metric)}</td>
        <td class="num">${formatPrice(price)}</td>
        <td class="num">${escapeHtml(entry.contextWindow || "—")}</td>
        <td class="num">${escapeHtml(entry.releaseDate || "—")}</td>
        <td>${modelActions(entry.slug)}</td>
      </tr>
    `;
  }).join("");
}

function usageBoardTemplate() {
  const boards = state.snapshot.boards.filter((board) => board.dimension === "usage");
  const board = boards[0];
  if (!board) {
    return `<div class="empty-state">OpenRouter 使用趋势榜暂未提供。</div>`;
  }
  const allEntries = state.snapshot.entriesByBoard[board.slug] || [];
  const entries = allEntries
    .filter((entry) => matchesModelQuery(state.usageQuery, entry.displayName, entry.vendor, entry.slug))
    .sort((a, b) => (a.rank || 9999) - (b.rank || 9999));
  const source = board.source || (state.snapshot.sources || []).find((item) => item.id === board.sourceId) || {};
  const status = boardStatus(board);
  const upstream = upstreamDateLabel(board);
  const maxTokens = Math.max(...entries.map((entry) => entry.score || 0), 1);
  const changeBySlug = Object.fromEntries(allEntries.map((entry) => [entry.slug, entry.weekly_change || "—"]));
  return `
    <section class="board-context" aria-label="当前榜单信息">
      <div class="board-context-heading">
        <div>
          <span class="board-context-eyebrow">当前榜单</span>
          <h2>${escapeHtml(board.name)}</h2>
        </div>
        <div class="board-context-source">
          <span>${escapeHtml(source.name || board.sourceId || "OpenRouter")}</span>
          ${status.stale || !status.success ? `<span class="status-badge">${escapeHtml(!status.success ? "抓取时间未知" : "缓存可能过期")}</span>` : ""}
          ${status.health.latestAttemptStatus === "error" ? `<span class="status-badge status-badge-failed">最近抓取失败</span>` : ""}
        </div>
      </div>
      <dl class="board-context-facts">
        <div><dt>统计周期</dt><dd>最近一周</dd></div>
        <div><dt>上游更新时间</dt><dd>${escapeHtml(upstream)}</dd></div>
        <div><dt>指标单位</dt><dd>${escapeHtml(board.metric?.unit || "万亿 tokens/周")}</dd></div>
        <div><dt>最近成功抓取</dt><dd>${escapeHtml(status.success ? fullTime(status.success) : "未提供")}</dd></div>
      </dl>
      <p class="board-context-note"><strong>指标口径：</strong>${escapeHtml(metricExplanation(board))} <span>OpenRouter 聚合平台内的使用量变化不等于模型能力排名。</span></p>
      ${status.health.latestAttemptStatus === "error" ? `<p class="board-context-warning" role="status"><strong>最近一次抓取失败。</strong> 当前仍展示 ${escapeHtml(status.success ? fullTime(status.success) : "上次成功时间未知")} 的成功数据，上游页面日期为 ${escapeHtml(upstream)}；请以原页为准。</p>` : ""}
    </section>
    ${boardInfo(board.slug)}
    <div class="control-panel usage-control-panel">
      <label class="search-field">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="11" cy="11" r="7"/><path d="m21 21-4.35-4.35"/></svg>
        <input id="usage-search-input" type="search" value="${escapeAttr(state.usageQuery)}" aria-label="搜索用量榜模型或作者" placeholder="搜索用量榜模型或作者" autocomplete="off">
      </label>
    </div>
    <section class="panel usage-board-panel" aria-label="OpenRouter 周 token 使用趋势">
      <div class="panel-head usage-board-head">
        <div>
          <h2>${escapeHtml(board.name)}</h2>
          <p class="panel-sub" id="usage-summary" aria-live="polite">显示 ${entries.length} / ${allEntries.length} 个模型 · 万亿 tokens/周</p>
        </div>
        <div class="usage-period">上游 ${escapeHtml(upstream)}</div>
      </div>
      <div class="panel-body">
        <ol class="usage-ranking-list" id="usage-list">
          ${usageRankingRows(entries, maxTokens, changeBySlug)}
        </ol>
      </div>
      <div id="usage-empty" class="empty-state" ${entries.length ? "hidden" : ""}>没有符合条件的模型。</div>
    </section>
    ${historyTemplate(board.slug)}
  `;
}

function usageRankingRows(entries, maxTokens, changeBySlug = {}) {
  return entries.map((entry) => {
    const change = String(entry.weekly_change || changeBySlug[entry.slug] || "—");
    const changeClass = change.startsWith("+") ? "up" : change.startsWith("-") ? "down" : "";
    const ratio = Math.max((entry.score || 0) / maxTokens * 100, 1.5);
    return `
      <li class="usage-rank-row" tabindex="0" data-slug="${escapeAttr(entry.slug)}">
        <span class="rank-badge usage-rank-badge">${entry.rank || "—"}</span>
        <span class="usage-rank-model">
          ${vendorIcon(entry.vendor)}
          <span class="usage-rank-copy">
            <span class="model-name">${escapeHtml(entry.displayName)}</span>
            <span class="model-vendor">${escapeHtml(entry.vendor || "作者未提供")}</span>
          </span>
        </span>
        <span class="usage-rank-value">${formatNumber(entry.score)}<small>万亿 tokens/周</small></span>
        <span class="usage-change ${changeClass}">${escapeHtml(change || "—")}</span>
        <span class="usage-rank-bar" aria-hidden="true"><i style="width:${ratio.toFixed(1)}%"></i></span>
      </li>
    `;
  }).join("");
}

function upstreamDateLabel(board = {}) {
  const value = board.evaluation?.upstreamUpdatedAt || board.upstreamUpdatedAt;
  const date = detailDate(value);
  if (date === "未获取") return "未提供";
  const observed = new Date(`${date}T00:00:00Z`);
  const today = new Date();
  const todayUtc = new Date(`${today.toISOString().slice(0, 10)}T00:00:00Z`);
  const days = Math.max(Math.round((todayUtc - observed) / 86400000), 0);
  return `${date}（${days} 天前）`;
}

function scoreCell(entry, scoredCount, metric = {}) {
  if (entry.score == null) {
    return `
      <span class="score-pill" style="--score-color:#5D6675">—</span>
      <span class="score-meter" style="--score-ratio:0%"><i></i></span>
    `;
  }
  const { min, max } = state.snapshot.scoreRanges[state.board] || { min: entry.score, max: entry.score };
  const ratio = scoreRatio(entry.score, min, max) * 100;
  const percentile = topPercentile(entry.rank, scoredCount);
  const confidenceValue = entry.score_ci ?? entry.confidence_interval ?? entry.confidenceInterval;
  const confidence = confidenceValue != null
    ? `± ${formatNumber(confidenceValue)}${metric.unit ? ` ${metric.unit}` : ""}`
    : "";
  return `
    <span class="score-pill" style="--score-color:${scoreColor(entry.score, min, max)}">${entry.score.toFixed(1)}</span>
    <span class="score-meter" style="--score-color:${scoreColor(entry.score, min, max)};--score-ratio:${ratio.toFixed(1)}%"><i></i></span>
    <small>${[percentile, confidence].filter(Boolean).join(" · ") || "本榜相对位置"}</small>
  `;
}

function scoreMeter(score, minScore = 0, maxScore = 100, className = "") {
  if (score == null) {
    return `<span class="score-meter${className ? ` ${className}` : ""}" style="--score-ratio:0%"><i></i></span>`;
  }
  const ratio = scoreRatio(score, minScore, maxScore) * 100;
  return `<span class="score-meter${className ? ` ${className}` : ""}" style="--score-color:${scoreColor(score, minScore, maxScore)};--score-ratio:${ratio.toFixed(1)}%"><i></i></span>`;
}

function topPercentile(rank, total) {
  if (!rank || !total) return "";
  if (rank > total) return "";
  const ratio = Math.min(Math.max(((rank - .5) / total) * 100, .1), 100);
  return `前 ${ratio.toFixed(1)}%`;
}

function scoreDistribution(entries) {
  const scored = entries.filter((entry) => entry.score != null);
  const bands = [
    { label: "0-20", value: 10 },
    { label: "20-40", value: 30 },
    { label: "40-60", value: 50 },
    { label: "60-80", value: 70 },
    { label: "80-100", value: 90 },
  ];
  const counts = bands.map((band) => scored.filter((entry) => entry.score >= band.value - 10 && entry.score < band.value + 10).length);
  const max = Math.max(...counts, 1);
  return `
    <div class="distribution-list">
      ${bands.map((band, index) => `
        <div class="distribution-row">
          <span>${band.label}</span>
          <span class="distribution-bar"><i style="width:${Math.max((counts[index] / max) * 100, counts[index] ? 3 : 0)}%;--bar-delay:${index * 55}ms;--bar-color:${scoreColor(band.value)}"></i></span>
          <strong>${counts[index]}</strong>
        </div>
      `).join("")}
    </div>
  `;
}

function trendsTemplate() {
  const usage = state.snapshot.usageRanking;
  const news = state.snapshot.news;
  const maxShare = Math.max(...(usage?.entries || []).map((entry) => entry.share || 0), 1);

  return `
    <div class="view-header">
      <div>
        <h1>行业趋势</h1>
      </div>
      <div class="freshness">快照生成时间<strong>${formatDate(state.snapshot.generatedAt)}</strong></div>
    </div>
    ${usageBoardTemplate()}
    <div class="trend-grid">
      <details class="trend-notes"><summary>ModelSage 周度用量归档 · ${escapeHtml(usage?.weekLabel || "周期未提供")}</summary>
      <section class="panel">
        <div class="panel-head">
          <div>
            <h2>ModelSage 周度用量</h2>
            <p class="panel-sub">${escapeHtml(usage?.weekLabel || "")} · 总调用量 ${escapeHtml(usage?.totalTokens || "—")} · 环比 ${escapeHtml(usage?.platformWow || "—")}</p>
          </div>
        </div>
        <div class="panel-body">
          <div class="usage-list">
          ${(usage?.entries || []).map((entry) => {
            const slug = modelSlugForName(entry.name);
            const changeClass = (entry.wow || "").startsWith("+") ? "up" : (entry.wow || "").startsWith("-") ? "down" : "";
            return `
              <button class="usage-item" type="button" data-slug="${escapeAttr(slug || "")}" data-clickable="${slug ? "true" : "false"}">
                <span class="usage-position">${entry.position}</span>
                <span class="model-cell">${vendorIcon(entry.name)}<span class="usage-name">${escapeHtml(entry.name)}</span></span>
                <span class="usage-tokens">${escapeHtml(entry.tokens)}<span class="usage-change ${changeClass}">${escapeHtml(entry.wow || "")}</span></span>
                <span class="usage-bar" aria-hidden="true"><span style="width:${Math.max((entry.share / maxShare) * 100, 2)}%"></span></span>
              </button>
            `;
          }).join("")}
          </div>
        </div>
      </section></details>
      <section class="panel">
        <div class="panel-head">
          <div>
            <h2>行业资讯</h2>
            <p class="panel-sub">Artificial Analysis 原文 · 应用内阅读</p>
          </div>
        </div>
        <div class="panel-body">
          <div class="news-list">
          ${(news?.articles || []).slice(0, 10).map((article) => `
            <button class="news-item" type="button" data-article="${escapeAttr(articleUrl(article.url))}" ${articleUrl(article.url) ? "" : "disabled"}>
              <h3>${escapeHtml(article.title)}</h3>
              <span>${formatDate(article.publishedAt)}${articleUrl(article.url) ? " · 阅读原文" : " · 原文地址不可用"}</span>
            </button>
          `).join("")}
          </div>
        </div>
      </section>
    </div>
    <details class="trend-notes"><summary>数据来源与历史记录</summary><div class="disclosure-body"><p>近期使用榜直接采集自 OpenRouter 官方，周度归档来自 ModelSage。两者统计周期不同，不合并计算；均不代表能力排名或全球调用量。资讯来自 Artificial Analysis。周度归档采集：${escapeHtml(fullTime(usage?.generatedAt))}；资讯采集：${escapeHtml(fullTime(news?.generatedAt))}。</p>${state.snapshot.boards.filter(board => board.dimension !== "usage").map(board => historyTemplate(board.slug)).filter(Boolean).join("") || "<p>暂无可用历史记录。</p>"}</div></details>
  `;
}

function sourceGuideStats(guide) {
  const boards = state.snapshot.boards || [];
  const matches = boards.filter((board) => {
    const sourceId = board.sourceId || board.source_id || board.source?.id || "";
    if (guide.id === "modelsage") return sourceId === "modelsage" && !String(board.slug || "").startsWith("arena-");
    if (guide.id === "arena") return String(board.slug || "").startsWith("arena-");
    if (guide.id === "artificial-analysis") return sourceId === "artificial-analysis" || sourceId === "artificial_analysis";
    if (guide.id === "livebench") return sourceId === "livebench" || board.kind === "livebench" || board.kind === "livebench_v2";
    if (guide.id === "benchlm") return sourceId === "benchlm";
    if (guide.id === "benchleader") return sourceId === "benchleader";
    if (guide.id === "specialized") return ["aider", "evalplus", "swebench", "terminal_bench", "bfcl"].includes(sourceId);
    if (guide.id === "openrouter") return board.dimension === "usage" || sourceId === "openrouter";
    return false;
  });
  const modelSlugs = new Set(matches.flatMap((board) => (state.snapshot.entriesByBoard[board.slug] || []).map((entry) => entry.slug)));
  const articleCount = guide.id === "artificial-analysis" ? (state.snapshot.news?.articles || []).length : 0;
  return { boards: matches, modelCount: modelSlugs.size, articleCount };
}

function guideBoardFor(guide) {
  const stats = sourceGuideStats(guide);
  return stats.boards.find((board) => board.slug === guide.primaryBoard)
    || stats.boards.find((board) => board.dimension === "overall" && !board.historical)
    || stats.boards.find((board) => board.dimension === "overall")
    || stats.boards.find((board) => board.dimension === "coding")
    || stats.boards[0]
    || null;
}

function sourceGuideAction(guide, board) {
  if (guide.id === "openrouter") return `<a class="guide-action" href="#/trends">查看使用趋势 <span aria-hidden="true">→</span></a>`;
  if (!board) return `<a class="guide-action is-muted" href="${escapeAttr(guide.url)}" target="_blank" rel="noreferrer">访问来源 <span aria-hidden="true">↗</span></a>`;
  return `<button class="guide-action" type="button" data-guide-board="${escapeAttr(board.slug)}" data-guide-dimension="${escapeAttr(board.dimension)}">打开${escapeHtml(board.name)} <span aria-hidden="true">→</span></button>`;
}

function sourcesTemplate() {
  const guideStats = SOURCE_GUIDE.map((guide) => ({ guide, stats: sourceGuideStats(guide), board: guideBoardFor(guide) }));
  const totalBoards = new Set(guideStats.flatMap(({ stats }) => stats.boards.map((board) => board.slug))).size;
  const totalModels = new Set(guideStats.flatMap(({ stats }) => stats.boards.flatMap((board) => (state.snapshot.entriesByBoard[board.slug] || []).map((entry) => entry.slug)))).size;
  const available = guideStats.filter(({ stats }) => stats.boards.length || stats.articleCount);
  return `
    <div class="view-header guide-view-header">
      <div>
        <span class="eyebrow">RANKING COMPASS</span>
        <h1>榜单指南</h1>
        <p>不同榜单回答不同问题。先选评价视角，再打开对应的原始榜单。</p>
      </div>
      <div class="freshness guide-freshness"><span>${SOURCE_GUIDE.length} 个评价视角</span><strong>${available.length} 个已接数据 · ${totalBoards} 个榜单 · ${formatNumber(totalModels)} 个模型</strong></div>
    </div>
    <section class="guide-hero" aria-label="选榜决策提示">
      <div class="guide-hero-copy">
        <span class="guide-hero-label">HOW TO READ THE RANKINGS</span>
        <h2>别把不同尺子压成一个总分</h2>
        <p>盲测偏好、动态题集、专项基准、成本速度和真实调用热度各有用途。这里保留每个来源的口径，让选择更接近真实任务。</p>
      </div>
      <div class="guide-hero-steps">
        <span><b>01</b> 明确任务</span>
        <span><b>02</b> 选择证据</span>
        <span><b>03</b> 回到原始榜</span>
      </div>
    </section>
    <div class="guide-grid">
      ${guideStats.map(({ guide, stats, board }) => `
        <article class="guide-card guide-card-${guide.tone}">
          <div class="guide-card-top">
            <div><span class="guide-index">${String(SOURCE_GUIDE.indexOf(guide) + 1).padStart(2, "0")}</span><h2>${escapeHtml(guide.name)}</h2></div>
            <span class="guide-count">${stats.boards.length ? `${stats.boards.length} 个榜单` : stats.articleCount ? `${stats.articleCount} 篇资讯` : "来源入口"}</span>
          </div>
          <p class="guide-short">${escapeHtml(guide.short)}</p>
          <p class="guide-description">${escapeHtml(guide.description)}</p>
          <div class="guide-meta"><span>适合：${escapeHtml(guide.bestFor)}</span><span>${stats.modelCount ? `${formatNumber(stats.modelCount)} 个模型` : stats.articleCount ? `${stats.articleCount} 篇资讯` : "待结构化接入"}</span></div>
          <div class="guide-tags">${guide.dimensions.map((item) => `<span>${escapeHtml(item)}</span>`).join("")}</div>
          <div class="guide-card-actions">${sourceGuideAction(guide, board)}<a class="guide-source-link" href="${escapeAttr(guide.url)}" target="_blank" rel="noreferrer">来源 ↗</a></div>
        </article>
      `).join("")}
    </div>
    <section class="guide-workbench" aria-label="按任务选择榜单">
      <div class="panel-head"><div><span class="eyebrow">DECISION SHORTCUTS</span><h2>按任务找榜单</h2><p class="panel-sub">快捷入口只负责定位榜单，不会把不同来源的分数混合。</p></div></div>
      <div class="guide-task-grid">
        ${[
          ["写作与对话", "看真实用户偏好", "arena-text", "writing"],
          ["代码交付", "看代码榜与专项基准", "arena-code", "coding"],
          ["复杂推理", "看动态题集表现", "livebench-v2-reasoning", "reasoning"],
          ["Agent 工作流", "看长期任务与工具调用", "livebench-v2-agent", "agent"],
          ["采购与成本", "看价格、速度和性价比", "value", "value"],
          ["市场热度", "看 OpenRouter 周 token", "", ""],
        ].map(([title, note, boardSlug, dimension]) => `
          <button class="guide-task" type="button" data-guide-board="${escapeAttr(boardSlug)}" data-guide-dimension="${escapeAttr(dimension)}" data-guide-trends="${title === "市场热度" ? "true" : "false"}">
            <span class="guide-task-title">${escapeHtml(title)}</span><span class="guide-task-note">${escapeHtml(note)}</span><span class="guide-task-arrow" aria-hidden="true">→</span>
          </button>
        `).join("")}
      </div>
    </section>
    <details class="guide-boundary"><summary>阅读边界与数据来源</summary><div class="disclosure-body"><p>本页是导航和口径说明，不产生跨榜总分。榜单成绩、抓取时间和评测版本仍以各自榜单详情为准；OpenRouter 的使用量只表示聚合平台内的趋势。</p><p>当前快照已接入 ${available.map(({ guide }) => guide.name).join("、")}；暂无结构化成绩的来源仍保留外部入口，待后端接入后会自动出现榜单数量与样本。</p></div></details>
  `;
}

function selectTemplate() {
  const overallEntries = state.snapshot.entriesByBoard.overall || [];
  const priced = overallEntries.filter((entry) => entry.score != null && blendedPrice(entry) != null);
  const valuePicks = [...priced]
    .sort((a, b) => (b.score / Math.max(blendedPrice(b), .5)) - (a.score / Math.max(blendedPrice(a), .5)))
    .slice(0, 6);
  const tiers = tierPicks(priced);
  const scenarioPicks = SCENARIOS.flatMap((scenario) => boardsForDimension(scenario.dimension).map((board) => {
    const ranked = [...(state.snapshot.entriesByBoard[board.slug] || [])].filter(x => x.score != null).sort((a,b) => (a.rank || 9999) - (b.rank || 9999));
    return { ...scenario, label: `${scenario.label} · ${board.name}`, total: ranked.length, entries: ranked.slice(0,2).map(x => ({ ...x, boardName: board.name })) };
  })).filter(x => x.entries.length);
  const latest = overallEntries
    .filter((entry) => entry.releaseDate)
    .sort((a, b) => String(b.releaseDate).localeCompare(String(a.releaseDate)))
    .slice(0, 8);

  return `
    <div class="view-header">
      <div>
        <h1>智能选型</h1>
        <p>各榜内选型参考，不跨榜合并评分或选出统一冠军</p>
      </div>
      <div class="freshness">样本规模<strong>${formatNumber(overallEntries.length)} 个模型</strong></div>
    </div>
    <section class="panel chart-panel">
      <div class="panel-head">
        <div>
          <h2>能力-价格全景</h2>
          <p class="panel-sub">气泡越大响应越快 · 左上角性价比越高</p>
        </div>
      </div>
      <div class="panel-body">
        <div class="dimension-tabs scatter-tabs">
          ${["overall", "coding", "agent", "writing", "math", "speed"].map((slug) => {
            const dimension = DIMENSIONS.find((item) => item.slug === slug);
            return `<button class="chip ${slug === state.scatterMetric ? "active" : ""}" type="button" data-scatter-metric="${slug}">${dimension?.name || slug}</button>`;
          }).join("")}
        </div>
        ${scatterChart(state.scatterMetric, overallEntries)}
      </div>
    </section>
    <div class="select-grid">
      <section class="panel">
        <div class="panel-head">
          <div>
            <h2>性价比首选</h2>
            ${disclosure("估算规则", "仅综合榜内的分数/价格启发式排序，价格分母最低按 ¥0.5；非官方性价比指标，不代表实际任务效果。")}
          </div>
        </div>
        <div class="panel-body">
          <div class="selection-list">
            ${valuePicks.map((entry, index) => `
              <button class="selection-row" type="button" data-slug="${escapeAttr(entry.slug)}">
                <span class="selection-leading">${index + 1}</span>
                ${vendorIcon(entry.vendor)}
                <span class="selection-info">
                  <span class="selection-model">${escapeHtml(entry.displayName)}</span>
                  <span class="selection-meta">${escapeHtml(entry.vendor || "未知厂商")} · 能力 ${entry.score.toFixed(1)} · 综合 #${entry.rank || "—"}</span>
                  ${scoreMeter(entry.score)}
                </span>
                <span class="selection-right">
                  <span class="selection-price">${formatPrice(blendedPrice(entry))}</span>
                  <span class="selection-badge">估算比值 ${(entry.score / Math.max(blendedPrice(entry), .5)).toFixed(1)}</span>
                </span>
              </button>
            `).join("")}
          </div>
        </div>
      </section>
      <section class="panel">
        <div class="panel-head">
          <div>
            <h2>同档更优</h2>
            <p class="panel-sub">混合价按 (输入 ×3 + 输出) ÷4 计算</p>
          </div>
        </div>
        <div class="panel-body">
          <div class="tier-grid">
            ${tiers.map((tier) => `
              <div class="tier-item">
                <div class="tier-label">${tier.label}</div>
                <div class="tier-model">${tier.model ? `<button class="model-chip" type="button" data-slug="${escapeAttr(tier.model.slug)}">${escapeHtml(tier.model.displayName)}</button>` : "暂无"}</div>
                <span class="tier-detail">${tier.model ? `能力 ${tier.model.score.toFixed(1)} · ${formatPrice(blendedPrice(tier.model))}` : ""}</span>
                ${tier.model ? scoreMeter(tier.model.score) : ""}
              </div>
            `).join("")}
          </div>
        </div>
      </section>
    </div>

    <section class="panel" style="margin-top:16px">
      <div class="panel-head">
        <div>
          <h2>按需求选模型</h2>
          <p class="panel-sub">按独立榜单展示前两名；不同来源不合并评分，不代表实际任务必然更优</p>
        </div>
      </div>
      <div class="panel-body">
        <div class="recommend-grid">
          ${scenarioPicks.map((scenario) => `
            <article class="recommend-card">
              <div class="recommend-label"><span>${scenario.label}</span><span>${scenario.total} 个模型</span></div>
              ${scenario.entries.map((entry, index) => `
                <div class="recommend-model">
                  <button class="model-chip" type="button" data-slug="${escapeAttr(entry.slug)}">${escapeHtml(entry.displayName)}</button>
                  <span class="score-pill" style="--score-color:${scoreColor(entry.score)}">${entry.score.toFixed(1)}</span>
                </div>
                <span class="recommend-detail">${escapeHtml(entry.vendor || "未知厂商")} · ${formatPrice(blendedPrice(entry))} · ${escapeHtml(entry.boardName)} #${entry.rank || "—"}</span>
                ${scoreMeter(entry.score)}
              `).join("")}
            </article>
          `).join("")}
        </div>
      </div>
    </section>

    <section class="panel" style="margin-top:16px">
      <div class="panel-head">
        <div>
          <h2>最新模型</h2>
          <p class="panel-sub">按发布时间排序，适合关注新模型上线节奏</p>
        </div>
      </div>
      <div class="panel-body">
        <div class="latest-list">
          ${latest.map((entry) => `
            <button class="latest-row" type="button" data-slug="${escapeAttr(entry.slug)}">
              ${vendorIcon(entry.vendor)}
              <span class="selection-info">
                <span class="selection-model">${escapeHtml(entry.displayName)}</span>
                <span class="latest-meta">${escapeHtml(entry.vendor || "未知厂商")} · ${formatDate(entry.releaseDate)} · 综合 #${entry.rank || "—"}</span>
              </span>
              <span class="latest-score">
                <strong>${entry.score == null ? "-" : entry.score.toFixed(1)}</strong>
                ${scoreMeter(entry.score)}
              </span>
            </button>
          `).join("")}
        </div>
      </div>
    </section>
  `;
}

const DEVICE_SECTIONS = [
  { id: "phones", label: "手机" },
  { id: "chips", label: "芯片" },
  { id: "upcoming", label: "新品雷达" },
  { id: "reviews", label: "第三方评测" },
];

const HARDWARE_FIELD_ORDER = [
  "soc", "process", "cpu_name", "cpu_cores", "cpu_clock", "gpu", "npu",
  "neural_cores", "display_type", "display_size", "resolution", "refresh_rate",
  "touch_sampling", "pwm_dimming", "peak_brightness", "screen_material", "ram", "ram_type",
  "storage", "storage_type", "storage_card", "battery", "battery_life",
  "charging_power", "wireless_charging", "wireless_reverse", "charging_protocols",
  "weight", "dimensions", "thickness",
  "water_resistance", "rear_camera", "front_camera", "os", "wifi", "bluetooth",
  "nfc", "usb", "sim", "modem", "satellite", "uwb", "memory",
];

const HARDWARE_STATUS_LABELS = {
  verified: "官方核验",
  third_party_only: "第三方仅参考",
  conflicted: "冲突，主值暂不采用",
};

function devicesTemplate() {
  const hardware = state.snapshot.hardware;
  if (!hardware || !Array.isArray(hardware.products)) {
    return `
      <div class="view-header">
        <div>
          <h1>移动设备与芯片</h1>
          <p>当前快照未包含设备目录；不根据旧榜单推断手机规格。</p>
        </div>
      </div>
      <section class="panel device-empty">
        <div class="empty-state">
          <strong>设备资料暂未提供</strong>
          <p>本页只展示带来源和核验日期的设备事实。快照更新后会自动出现。</p>
        </div>
      </section>
    `;
  }

  const section = DEVICE_SECTIONS.some(item => item.id === state.deviceSection)
    ? state.deviceSection
    : "phones";
  const status = hardware.dataStatus || {};
  const phones = (hardware.products || []).filter(product => product.kind === "phone");
  const chips = (hardware.products || []).filter(product => product.kind === "chip");
  const reviews = collectHardwareReviews(hardware);
  const upcoming = hardware.upcomingSignals || {};
  const upcomingSignals = Array.isArray(upcoming.signals) ? upcoming.signals : [];
  const counts = {
    phones: phones.length,
    chips: chips.length,
    upcoming: upcomingSignals.length,
    reviews: reviews.length,
  };
  const sectionContent = section === "chips"
    ? chipCatalogTemplate(hardware)
    : section === "upcoming"
      ? upcomingRadarTemplate(hardware)
      : section === "reviews"
        ? hardwareReviewTemplate(hardware)
        : phoneCatalogTemplate(hardware);
  const verifiedClaims = status.curatedClaims ?? status.verifiedClaims ?? 0;
  const radarStatus = upcomingStatusMeta(upcoming.status);

  return `
    <section class="device-intel-hero" aria-label="移动设备情报概览">
      <div class="device-intel-copy">
        <span class="device-intel-kicker">MOBILE INTELLIGENCE</span>
        <h1>移动设备情报台</h1>
        <p>官方规格、在途新品与第三方评测入口，各自标注证据层级。</p>
      </div>
      <div class="device-intel-kpis">
        <div class="device-intel-kpi is-verified">
          <strong>${formatNumber(verifiedClaims)}</strong>
          <span>官方参数</span>
        </div>
        <div class="device-intel-kpi is-radar">
          <strong>${formatNumber(upcomingSignals.length)}</strong>
          <span>在途线索</span>
        </div>
        <div class="device-intel-kpi is-sources">
          <strong>${formatNumber((hardware.sources || []).length)}</strong>
          <span>可追溯来源</span>
        </div>
      </div>
      <div class="device-intel-footer">
        <span><i class="intel-dot ${radarStatus.tone}" aria-hidden="true"></i>${escapeHtml(radarStatus.label)}</span>
        <span>规格核验 ${escapeHtml(formatDate(hardware.observedAt))}</span>
      </div>
    </section>
    <section class="hardware-summary" aria-label="设备目录状态">
      <span><strong>${formatNumber(phones.length)}</strong> 台手机</span>
      <span><strong>${formatNumber(chips.length)}</strong> 颗芯片</span>
      <span><strong>${formatNumber(upcomingSignals.length)}</strong> 条在途线索</span>
      <span><strong>${formatNumber(status.linkOnlySources ?? 0)}</strong> 个仅链接来源</span>
      <span class="hardware-status">${escapeHtml(status.collectionMode === "curated" ? "人工核验目录" : "状态未提供")}</span>
    </section>
    <div class="dimension-tabs device-tabs" role="tablist" aria-label="设备资料分类">
      ${DEVICE_SECTIONS.map(item => `
        <button class="chip ${item.id === section ? "active" : ""}" type="button" data-device-section="${item.id}">
          <span>${item.label}</span><b>${formatNumber(counts[item.id] || 0)}</b>
        </button>
      `).join("")}
    </div>
    ${sectionContent}
    <details class="hardware-policy">
      <summary>来源与边界说明</summary>
      <div class="disclosure-body">
        <p>官方规格仅在来源页面明确披露时录入；缺失值显示“未获取”，不以抓取日期代替发布时间，也不以商品页推断规格。</p>
        <p>新品雷达只展示新闻、厂商预热与官宣线索，传闻不等于规格或发布日期。没有公开时间时显示“官方未公布”，不从抓取日期推断。</p>
        <p>京东、淘宝仅提供搜索购买入口，价格保留为空。安兔兔、DXOMARK、SOCPK、极客湾只提供第三方原页入口；第三方分数不同口径，不与官方规格或 AI 模型榜混合评分。</p>
        <p>核验日期：${escapeHtml(fullTime(hardware.observedAt))}。目录版本：${escapeHtml(hardware.version ?? "未提供")}。</p>
      </div>
    </details>
  `;
}

function phoneCatalogTemplate(hardware) {
  const products = (hardware.products || []).filter(product => product.kind === "phone");
  if (!products.length) return deviceSectionEmpty("暂无手机资料");
  return `
    <section class="panel hardware-panel" aria-label="手机规格目录">
      <div class="panel-head">
        <div>
          <h2>手机</h2>
          <p class="panel-sub">展开行查看全部已核验参数；入口与价格不作为规格证据。</p>
        </div>
        <span class="panel-count">${products.length} 款</span>
      </div>
      <div class="hardware-table-scroll">
        <table class="hardware-table phone-hardware-table">
          <thead>
            <tr>
              <th>品牌 / 型号</th><th>SoC</th><th>屏幕</th><th>重量</th><th>电池</th><th>充电</th><th>核验状态</th><th>官方与购买</th>
            </tr>
          </thead>
          <tbody>
            ${products.map(product => phoneHardwareRow(product, hardware)).join("")}
          </tbody>
        </table>
      </div>
    </section>
  `;
}

function phoneHardwareRow(product, hardware) {
  const specs = hardware.resolvedSpecsByProduct?.[product.slug] || {};
  const officialCount = Object.values(specs).filter(item => item.status === "verified").length;
  const conflictCount = Object.values(specs).filter(item => item.status === "conflicted").length;
  const display = [
    hardwareSpecText(specs.display_size),
    hardwareSpecText(specs.resolution),
    hardwareSpecText(specs.display_type),
    hardwareSpecText(specs.refresh_rate),
  ].filter(value => value !== "未获取");
  const battery = specs.battery?.value != null
    ? hardwareSpecText(specs.battery)
    : specs.battery_life?.value != null
      ? `${shortHardwareLabel(specs.battery_life.label)}续航 ${hardwareSpecText(specs.battery_life)}`
      : hardwareSpecText(specs.battery);
  const charging = [
    specs.charging_power?.value != null
      ? `${shortHardwareLabel(specs.charging_power.label || "充电")} ${hardwareSpecText(specs.charging_power)}`
      : "",
    specs.wireless_charging?.value != null
      ? `${shortHardwareLabel(specs.wireless_charging.label || "无线充电")} ${hardwareSpecText(specs.wireless_charging)}`
      : "",
  ].filter(Boolean);
  const offers = (hardware.offersByProduct?.[product.slug] || [])
    .filter(offer => offer && Number.isFinite(offer.price) === false);
  const official = hardwareLink(product.source_url, "官方规格");
  const jd = offers.find(offer => offer.channel_id === "jd" || offer.channel === "京东");
  const taobao = offers.find(offer => offer.channel_id === "taobao" || offer.channel === "淘宝");
  return `
    <tr class="hardware-product-row ${conflictCount ? "is-conflicted" : "is-verified"}">
      <td class="hardware-product-cell">
        <span class="hardware-brand"><span class="hardware-brand-mark">${escapeHtml(hardwareBrandInitial(product.brand))}</span>${escapeHtml(product.brand || "品牌未提供")}</span>
        <strong>${escapeHtml(product.display_name || product.slug)}</strong>
        <small>${escapeHtml(product.model_code || "型号代码未获取")}</small>
      </td>
      <td>${escapeHtml(hardwareSpecText(specs.soc))}</td>
      <td>${display.length ? display.map(value => `<span class="hardware-stack-line">${escapeHtml(value)}</span>`).join("") : escapeHtml("未获取")}</td>
      <td class="num">${escapeHtml(hardwareSpecText(specs.weight))}</td>
      <td class="num">${escapeHtml(battery)}</td>
      <td>${charging.length ? charging.map(value => `<span class="hardware-stack-line">${escapeHtml(value)}</span>`).join("") : escapeHtml("未获取")}</td>
      <td>
        <span class="hardware-verification ${conflictCount ? "is-conflicted" : "is-verified"}">${conflictCount ? "存在冲突" : "官方核验"}</span>
        <small class="hardware-count">${officialCount} 项主值 · ${conflictCount} 项冲突</small>
      </td>
      <td>
        <div class="hardware-link-list">
          ${official || ""}
          ${hardwareOfferLink(jd, "京东")}
          ${hardwareOfferLink(taobao, "淘宝")}
        </div>
      </td>
    </tr>
    <tr class="hardware-detail-row">
      <td colspan="8">
        <details class="hardware-row-details">
          <summary>全部规格与来源 · ${escapeHtml(product.display_name || product.slug)}</summary>
          ${hardwareSpecDetails(specs, product)}
        </details>
      </td>
    </tr>
  `;
}

function chipCatalogTemplate(hardware) {
  const products = (hardware.products || []).filter(product => product.kind === "chip");
  if (!products.length) return deviceSectionEmpty("暂无芯片资料");
  const phones = (hardware.products || []).filter(product => product.kind === "phone");
  const thirdPartySources = hardwareThirdPartySources(hardware, ["antutu", "socpk", "geekerwan"]);
  return `
    <section class="panel hardware-panel" aria-label="芯片规格目录">
      <div class="panel-head">
        <div>
          <h2>芯片</h2>
          <p class="panel-sub">芯片参数来自厂商页面；第三方入口不改写官方主值。</p>
        </div>
        <span class="panel-count">${products.length} 颗</span>
      </div>
      <div class="hardware-table-scroll">
        <table class="hardware-table chip-hardware-table">
          <thead>
            <tr>
              <th>厂商 / 芯片</th><th>制程</th><th>CPU</th><th>GPU</th><th>NPU</th><th>最高频率</th><th>搭载设备</th><th>来源</th>
            </tr>
          </thead>
          <tbody>
            ${products.map(product => chipHardwareRow(product, hardware, phones, thirdPartySources)).join("")}
          </tbody>
        </table>
      </div>
    </section>
  `;
}

function chipHardwareRow(product, hardware, phones, thirdPartySources) {
  const specs = hardware.resolvedSpecsByProduct?.[product.slug] || {};
  const carriers = phones.filter(phone => phone.soc_slug === product.slug);
  const conflictCount = Object.values(specs).filter(item => item.status === "conflicted").length;
  return `
    <tr class="hardware-product-row ${conflictCount ? "is-conflicted" : "is-verified"}">
      <td class="hardware-product-cell">
        <span class="hardware-brand"><span class="hardware-brand-mark is-chip">${escapeHtml(hardwareBrandInitial(product.brand))}</span>${escapeHtml(product.brand || "厂商未提供")}</span>
        <strong>${escapeHtml(product.display_name || product.slug)}</strong>
        <small>${escapeHtml(product.model_code || "型号代码未获取")}</small>
      </td>
      <td>${escapeHtml(hardwareSpecText(specs.process))}</td>
      <td>${escapeHtml([hardwareSpecText(specs.cpu_name), hardwareSpecText(specs.cpu_cores)].filter(value => value !== "未获取").join(" · ") || "未获取")}</td>
      <td>${escapeHtml(hardwareSpecText(specs.gpu))}</td>
      <td>${escapeHtml(hardwareSpecText(specs.npu || specs.neural_cores))}</td>
      <td class="num">${escapeHtml(hardwareSpecText(specs.cpu_clock))}</td>
      <td>${carriers.length ? carriers.map(phone => `<span class="hardware-stack-line">${escapeHtml(phone.display_name || phone.slug)}</span>`).join("") : escapeHtml("未关联")}</td>
      <td>
        <div class="hardware-link-list">
          ${hardwareLink(product.source_url, "官方") || ""}
          ${thirdPartySources.map(source => hardwareLink(source.url, shortHardwareSourceName(source))).join("")}
        </div>
        ${conflictCount ? `<small class="hardware-count is-conflicted">${conflictCount} 项冲突</small>` : ""}
      </td>
    </tr>
    <tr class="hardware-detail-row">
      <td colspan="8">
        <details class="hardware-row-details">
          <summary>全部规格与来源 · ${escapeHtml(product.display_name || product.slug)}</summary>
          ${hardwareSpecDetails(specs, product)}
        </details>
      </td>
    </tr>
  `;
}

function hardwareReviewTemplate(hardware) {
  const reviews = collectHardwareReviews(hardware);
  const sourceRows = reviews.length
    ? reviews
    : hardwareThirdPartySources(hardware, ["antutu", "dxomark", "socpk", "geekerwan"])
      .filter(source => safeHardwareUrl(source.url))
      .map(hardwareReviewFromSource);
  if (!sourceRows.length) return deviceSectionEmpty("暂无第三方评测入口");
  return `
    <section class="panel hardware-panel" aria-label="第三方评测与排行榜入口">
      <div class="panel-head">
        <div>
          <h2>第三方评测</h2>
          <p class="panel-sub">只保留来源入口和核验日期，不镜像名次、分数或受限制数据。</p>
        </div>
        <span class="panel-count">${sourceRows.length} 个入口</span>
      </div>
      <div class="hardware-table-scroll">
        <table class="hardware-table review-hardware-table">
          <thead>
            <tr><th>来源</th><th>标题 / 资料</th><th>类型</th><th>核验日期</th><th>采集模式</th><th>原页入口</th></tr>
          </thead>
          <tbody>
            ${sourceRows.map(review => {
              const source = hardwareSource(hardware, review.source_id);
              return `
                <tr>
                  <td><strong>${escapeHtml(source?.name || review.source_id || "来源未提供")}</strong></td>
                  <td>
                    <span class="hardware-review-title">${escapeHtml(review.title || source?.name || "第三方入口")}</span>
                    ${review.methodology || review.note ? `<small>${escapeHtml(review.methodology || review.note)}</small>` : ""}
                  </td>
                  <td>${escapeHtml(hardwareSourceKind(source?.kind))}</td>
                  <td class="num">${escapeHtml(formatDate(review.observed_at))}</td>
                  <td><span class="collection-mode">${escapeHtml(review.collection_mode === "curated" ? "人工核验" : "仅链接，未自动采集")}</span></td>
                  <td>${hardwareLink(review.url || source?.url, "打开原页") || "<span class=\"muted\">链接未提供</span>"}</td>
                </tr>
              `;
            }).join("")}
          </tbody>
        </table>
      </div>
    </section>
    <section class="hardware-note-band">
      <strong>第三方仅参考</strong>
      <span>安兔兔、DXOMARK、SOCPK、极客湾的测试协议和版本可能随时间变化；不同榜单之间不可直接混比。</span>
    </section>
  `;
}

const UPCOMING_EVIDENCE = {
  rumor: { label: "传闻", className: "is-rumor", rank: 0 },
  reported: { label: "媒体报道", className: "is-reported", rank: 1 },
  teased: { label: "官方预热", className: "is-teased", rank: 2 },
  announced: { label: "官方已官宣", className: "is-announced", rank: 3 },
};

function upcomingRadarTemplate(hardware) {
  const upcoming = hardware.upcomingSignals || {};
  const signals = (Array.isArray(upcoming.signals) ? upcoming.signals : [])
    .filter(signal => signal && typeof signal === "object" && safeHardwareUrl(signal.url))
    .sort((left, right) =>
      String(right.publishedAt || "").localeCompare(String(left.publishedAt || ""))
    );
  const sources = Array.isArray(upcoming.sources) ? upcoming.sources : [];
  const status = upcomingStatusMeta(upcoming.status);
  const evidenceCounts = Object.keys(UPCOMING_EVIDENCE).reduce((result, key) => {
    result[key] = signals.filter(signal => signal.evidenceLevel === key).length;
    return result;
  }, {});
  const healthySources = sources.filter(source => source.status === "ok").length;
  const sourceHealth = upcomingSourceHealthTemplate(sources);

  if (!signals.length) {
    return `
      <section class="upcoming-radar-shell">
        <div class="upcoming-radar-head">
          <div>
            <span class="radar-eyebrow">LAUNCH SIGNALS</span>
            <h2>新品雷达</h2>
            <p>只收录仍处有效期、且能回到原始报道的手机与芯片线索。</p>
          </div>
          <span class="radar-health ${status.tone}"><i aria-hidden="true"></i>${escapeHtml(status.label)}</span>
        </div>
        <div class="radar-empty-state">
          <strong>当前没有通过时效与型号校验的在途线索</strong>
          <p>这不代表没有新品，只表示最近公开来源中暂无足够明确的手机或芯片消息。官方参数不会用新闻补齐。</p>
        </div>
        ${sourceHealth}
      </section>
    `;
  }

  return `
    <section class="upcoming-radar-shell" aria-label="新品雷达">
      <div class="upcoming-radar-head">
        <div>
          <span class="radar-eyebrow">LAUNCH SIGNALS</span>
          <h2>新品雷达</h2>
          <p>线索保留来源与证据等级；预期窗口只复述原文，不推测发布日期。</p>
        </div>
        <span class="radar-health ${status.tone}"><i aria-hidden="true"></i>${escapeHtml(status.label)}</span>
      </div>
      <div class="radar-evidence-strip" aria-label="线索证据分布">
        <span class="is-rumor"><b>${formatNumber(evidenceCounts.rumor)}</b> 传闻</span>
        <span class="is-reported"><b>${formatNumber(evidenceCounts.reported)}</b> 媒体报道</span>
        <span class="is-teased"><b>${formatNumber(evidenceCounts.teased)}</b> 官方预热</span>
        <span class="is-announced"><b>${formatNumber(evidenceCounts.announced)}</b> 官方官宣</span>
        <span class="radar-source-count">${formatNumber(healthySources)}/${formatNumber(sources.length)} 来源正常</span>
      </div>
      <div class="upcoming-signal-grid">
        ${signals.map(signal => upcomingSignalCard(signal)).join("")}
      </div>
      ${sourceHealth}
      <div class="radar-boundary-note">
        <strong>证据边界</strong>
        <span>传闻、媒体报道、官方预热和官宣分开显示。页面上没有公开的价格、参数或发布日期时，不根据传闻补齐。</span>
      </div>
    </section>
  `;
}

function upcomingSignalCard(signal) {
  const evidence = UPCOMING_EVIDENCE[signal.evidenceLevel] || {
    label: "待核验",
    className: "is-reported",
    rank: 0,
  };
  const sourceUrl = safeHardwareUrl(signal.sourceUrl);
  const signalUrl = safeHardwareUrl(signal.url);
  const product = [signal.brand, signal.productHint]
    .filter((value, index, values) =>
      value && values.indexOf(value) === index
    )
    .join(" · ");
  const freshness = upcomingFreshnessLabel(signal.freshness);
  const age = upcomingAgeLabel(signal.publishedAt);
  const sourceLinkMarkup = sourceUrl
    ? `<a class="signal-source-link" href="${escapeAttr(sourceUrl)}" target="_blank" rel="noopener noreferrer">${escapeHtml(signal.sourceName || signal.sourceId || "来源")} ↗</a>`
    : `<span>${escapeHtml(signal.sourceName || signal.sourceId || "来源未标注")}</span>`;
  return `
    <article class="upcoming-signal-card ${evidence.className}${signal.freshness === "stale" ? " is-stale" : ""}">
      <div class="signal-card-head">
        <span class="evidence-badge ${evidence.className}"><i aria-hidden="true"></i>${escapeHtml(evidence.label)}</span>
        <span>${escapeHtml(age)}</span>
      </div>
      <div class="signal-product-line">
        <span>${escapeHtml(upcomingCategoryLabel(signal.category))}</span>
        <strong>${escapeHtml(product || "产品型号待确认")}</strong>
      </div>
      <h3>
        <a href="${escapeAttr(signalUrl)}" target="_blank" rel="noopener noreferrer">${escapeHtml(signal.title || "未提供标题")}</a>
      </h3>
      <dl class="signal-facts">
        <div>
          <dt>公开窗口</dt>
          <dd>${signal.expectedWindow ? escapeHtml(signal.expectedWindow) : "官方未公布"}</dd>
        </div>
        <div>
          <dt>来源</dt>
          <dd>${sourceLinkMarkup}</dd>
        </div>
      </dl>
      <div class="signal-card-foot">
        <span>${escapeHtml(upcomingTierLabel(signal.sourceTier))}</span>
        <span class="freshness-chip">${escapeHtml(freshness)}</span>
      </div>
    </article>
  `;
}

function upcomingSourceHealthTemplate(sources) {
  if (!sources.length) return "";
  return `
    <div class="radar-source-health" aria-label="新品来源状态">
      <span class="radar-source-title">来源状态</span>
      ${sources.map(source => {
        const ok = source.status === "ok";
        const safe = safeHardwareUrl(source.url);
        const name = escapeHtml(source.name || source.id || "来源");
        const itemCount = Number.isFinite(Number(source.itemCount)) ? Number(source.itemCount) : 0;
        return `
          <span class="radar-source ${ok ? "is-ok" : "is-error"}">
            <i aria-hidden="true"></i>
            ${safe ? `<a href="${escapeAttr(safe)}" target="_blank" rel="noopener noreferrer">${name}</a>` : name}
            <small>${ok ? `${formatNumber(itemCount)} 条` : escapeHtml(source.error || "暂不可用")}</small>
          </span>
        `;
      }).join("")}
    </div>
  `;
}

function upcomingStatusMeta(status) {
  const labels = {
    live: { label: "雷达在线", tone: "is-live" },
    degraded: { label: "部分来源降级", tone: "is-degraded" },
    stale: { label: "显示缓存线索", tone: "is-stale" },
    empty: { label: "暂无在途线索", tone: "is-idle" },
    unavailable: { label: "来源暂不可用", tone: "is-error" },
  };
  return labels[status] || { label: "状态待确认", tone: "is-idle" };
}

function upcomingEvidenceRank(level) {
  return UPCOMING_EVIDENCE[level]?.rank ?? -1;
}

function upcomingCategoryLabel(category) {
  return category === "chip" ? "芯片" : category === "phone" ? "手机" : "移动设备";
}

function upcomingTierLabel(tier) {
  return tier === "S0" ? "厂商官方" : tier === "S2" ? "专业媒体" : "公开来源";
}

function upcomingFreshnessLabel(freshness) {
  const labels = {
    new: "新线索",
    recent: "近期线索",
    aging: "线索渐旧",
    stale: "缓存线索",
  };
  return labels[freshness] || "时效待确认";
}

function upcomingAgeLabel(value) {
  const timestamp = Date.parse(value);
  if (!Number.isFinite(timestamp)) return "发布时间未提供";
  const hours = Math.max(0, Math.floor((Date.now() - timestamp) / 3_600_000));
  if (hours < 1) return "刚刚更新";
  if (hours < 24) return `${hours} 小时前`;
  const days = Math.floor(hours / 24);
  return days === 1 ? "1 天前" : `${days} 天前`;
}

function hardwareBrandInitial(value) {
  const normalized = String(value || "?").trim();
  return normalized ? Array.from(normalized)[0] : "?";
}

function hardwareSpecDetails(specs, product) {
  const entries = Object.entries(specs || {}).sort((left, right) => {
    const a = HARDWARE_FIELD_ORDER.indexOf(left[0]);
    const b = HARDWARE_FIELD_ORDER.indexOf(right[0]);
    return (a < 0 ? 999 : a) - (b < 0 ? 999 : b);
  });
  if (!entries.length) return `<p class="muted">暂无可展示的已核验参数。</p>`;
  return `
    <dl class="hardware-spec-grid">
      ${entries.map(([fieldKey, spec]) => {
        const label = spec.label || fieldKey;
        const value = hardwareSpecText(spec);
        const source = hardwareLink(spec.source_url, "来源");
        const conflictClaims = spec.status === "conflicted"
          ? hardwareConflictClaimList(spec.claims)
          : "";
        return `
          <div class="hardware-spec-item ${spec.status === "conflicted" ? "is-conflicted" : ""}">
            <dt>${escapeHtml(label)}</dt>
            <dd>${escapeHtml(value)}</dd>
            <small><span>${escapeHtml(HARDWARE_STATUS_LABELS[spec.status] || "状态未提供")}</span>${source || ""}</small>
            ${conflictClaims}
            ${spec.observed_at ? `<small class="hardware-observed">核验 ${escapeHtml(formatDate(spec.observed_at))}</small>` : ""}
          </div>
        `;
      }).join("")}
    </dl>
    <p class="hardware-detail-source">${hardwareLink(product.source_url, "查看该产品官方规格") || "官方来源链接未提供"} · 缺失参数不补零，不根据零售页推断。</p>
  `;
}

function hardwareSpecText(spec) {
  if (spec?.status === "conflicted") return "冲突，主值暂不采用";
  if (!spec || spec.value == null || spec.value === "") {
    return "未获取";
  }
  const value = String(spec.value);
  if (!spec.unit) return value;
  return value.includes(spec.unit) ? value : `${value} ${spec.unit}`;
}

function shortHardwareLabel(label) {
  const text = String(label || "");
  if (text.includes("无线")) return "无线";
  if (text.includes("适配器") || text.includes("测试条件")) return "适配器条件";
  if (text.includes("视频")) return "视频";
  return "有线";
}

function hardwareConflictClaimList(claims) {
  const rows = (Array.isArray(claims) ? claims : [])
    .filter(claim => claim && claim.value != null && claim.value !== "")
    .map(claim => {
      const value = hardwareSpecText({ ...claim, status: claim.status || "verified" });
      const source = hardwareLink(claim.source_url, claim.source_id || "来源");
      return `<li><span>${escapeHtml(value)}</span><small>${source || "来源链接未提供"}</small></li>`;
    });
  return rows.length
    ? `<ul class="hardware-conflict-list">${rows.join("")}</ul>`
    : "";
}

function hardwareLink(value, label) {
  const safe = safeHardwareUrl(value);
  return safe
    ? `<a class="hardware-link" href="${escapeAttr(safe)}" target="_blank" rel="noopener noreferrer">${escapeHtml(label)} ↗</a>`
    : "";
}

function hardwareOfferLink(offer, fallbackLabel) {
  if (!offer || offer.price != null) return "";
  return hardwareLink(offer.url, offer.channel || fallbackLabel);
}

function safeHardwareUrl(value) {
  try {
    const url = new URL(String(value || ""));
    return url.protocol === "https:" && url.username === "" && url.password === "" ? url.href : "";
  } catch {
    return "";
  }
}

function hardwareSource(hardware, sourceId) {
  return (hardware.sources || []).find(source => source.id === sourceId) || null;
}

function hardwareThirdPartySources(hardware, sourceIds) {
  return (hardware.sources || []).filter(source =>
    sourceIds.includes(source.id)
    && source.collection_mode === "link_only"
  );
}

function collectHardwareReviews(hardware) {
  const flat = Array.isArray(hardware.reviews) ? hardware.reviews : [];
  const nested = Object.values(hardware.reviewsByProduct || {})
    .flatMap(value => Array.isArray(value) ? value : []);
  const reviews = [...flat, ...nested].filter(review =>
    review && typeof review === "object" && !Array.isArray(review)
  );
  const unique = new Map();
  let anonymousIndex = 0;
  for (const review of reviews) {
    const id = String(review.id || "").trim();
    const key = id
      ? `id:${id}`
      : `anonymous:${review.source_id || ""}|${review.title || ""}|${review.url || ""}|${anonymousIndex++}`;
    if (!unique.has(key)) unique.set(key, review);
  }
  return [...unique.values()]
    .filter(review => safeHardwareUrl(review.url))
    .sort((left, right) =>
      String(right.observed_at || "").localeCompare(String(left.observed_at || ""))
      || String(left.title || "").localeCompare(String(right.title || ""), "zh-CN")
    );
}

function hardwareReviewFromSource(source) {
  return {
    id: `source-${source.id}`,
    source_id: source.id,
    title: source.name || "第三方入口",
    url: source.url,
    observed_at: null,
    collection_mode: source.collection_mode || "link_only",
    methodology: source.note || "",
  };
}

function hardwareSourceKind(kind) {
  const labels = {
    independent_benchmark: "独立性能榜",
    independent_review: "独立评测",
    independent_database: "芯片资料库",
    manufacturer: "厂商官方",
    chipset_manufacturer: "芯片厂商",
    retail: "零售渠道",
  };
  return labels[kind] || kind || "来源类型未提供";
}

function shortHardwareSourceName(source) {
  return source.id === "geekerwan" ? "极客湾" : source.id === "socpk" ? "SOCPK" : source.id === "antutu" ? "安兔兔" : source.name;
}

function deviceSectionEmpty(message) {
  return `<section class="panel device-empty"><div class="empty-state">${escapeHtml(message)}</div></section>`;
}

function bindDevices() {
  document.querySelectorAll("[data-device-section]").forEach(node => {
    node.addEventListener("click", () => {
      state.deviceSection = node.dataset.deviceSection;
      render();
      requestAnimationFrame(() => {
        const tabs = document.querySelector(".device-tabs");
        if (!tabs) return;
        const headerHeight = document.querySelector(".app-topbar")?.getBoundingClientRect().height || 0;
        const tabsTop = tabs.getBoundingClientRect().top + window.scrollY;
        const target = Math.max(0, tabsTop - headerHeight - 8);
        if (window.scrollY > target) {
          window.scrollTo({ top: target, behavior: "instant" });
        }
      });
    });
  });
}

function bindLeaderboard() {
  const searchInput = document.getElementById("search-input");
  const sortSelect = document.getElementById("sort-select");
  const vendorSelect = document.getElementById("vendor-select");
  const licenseSelect = document.getElementById("license-select");
  const filterDisclosure = document.querySelector?.(".filter-disclosure");
  filterDisclosure?.addEventListener("toggle", () => {
    state.filtersOpen = filterDisclosure.open;
  });
  keepActiveDimensionVisible();

  document.querySelectorAll("[data-dimension]").forEach((node) => {
    node.addEventListener("click", () => {
      state.dimension = node.dataset.dimension;
      state.sourceId = "";
      const boards = boardsForDimension(state.dimension);
      state.board = boards[0]?.slug || "overall";
      render();
    });
  });

  document.querySelectorAll("[data-board]").forEach((node) => {
    node.addEventListener("click", () => {
      state.board = node.dataset.board;
      state.query = ""; state.vendor = ""; state.license = "";
      render();
    });
  });

  document.querySelectorAll("[data-board-tab]").forEach((node) => {
    node.addEventListener("click", () => {
      const tab = node.dataset.boardTab;
      if (!["ranking", "context", "history", "analysis"].includes(tab)) return;
      state.boardTab = tab;
      render();
      requestAnimationFrame(() => {
        const tabs = document.querySelector(".board-tabs");
        const active = tabs?.querySelector("[data-board-tab].active");
        if (!tabs || !active) return;
        active.scrollIntoView({ behavior: "smooth", block: "nearest", inline: "center" });
      });
    });
  });

  document.querySelectorAll("[data-board-tab-shortcut]").forEach((node) => {
    node.addEventListener("click", () => {
      const tab = node.dataset.boardTabShortcut;
      if (!["ranking", "context", "history", "analysis"].includes(tab)) return;
      state.boardTab = tab;
      render();
    });
  });

  document.querySelectorAll("[data-filter-toggle]").forEach((node) => {
    node.addEventListener("click", () => {
      state.filtersOpen = !state.filtersOpen;
      render();
    });
  });

  document.querySelectorAll("[data-favorites-toggle]").forEach((node) => {
    node.addEventListener("click", () => {
      state.favoritesOnly = !state.favoritesOnly;
      render();
    });
  });

  let searchTimer;
  searchInput.addEventListener("input", () => {
    state.query = searchInput.value;
    clearTimeout(searchTimer);
    searchTimer = setTimeout(renderLeaderboardResults, 120);
  });
  sortSelect?.addEventListener("change", () => { state.sort = sortSelect.value; renderLeaderboardResults(); });
  vendorSelect?.addEventListener("change", () => { state.vendor = vendorSelect.value; renderLeaderboardResults(); });
  licenseSelect?.addEventListener("change", () => { state.license = licenseSelect.value; renderLeaderboardResults(); });
  document.getElementById("region-select")?.addEventListener("change", event => { state.region = event.target.value; renderLeaderboardResults(); });
  document.getElementById("source-select")?.addEventListener("change", (event) => {
    state.sourceId = event.target.value;
    const next = boardsForDimension(state.dimension);
    if (!next.some((board) => board.slug === state.board)) state.board = next[0]?.slug || state.board;
    state.query = ""; state.vendor = ""; state.license = "";
    render();
  });
  document.getElementById("clear-filters")?.addEventListener("click", () => {
    state.query = ""; state.vendor = ""; state.license = ""; state.region = ""; state.favoritesOnly = false;
    render();
  });
  bindActions();
  bindModelRows();
}

function keepActiveDimensionVisible() {
  document.querySelectorAll?.(".dimension-tabs, .dimension-nav, .rail-board-list, .device-tabs")?.forEach((strip) => {
    const node = strip.querySelector(".chip.active, [data-dimension].active, [data-board].active, [data-device-section].active");
    if (!node) return;
    const itemRect = node.getBoundingClientRect();
    const stripRect = strip.getBoundingClientRect();
    if (itemRect.left < stripRect.left || itemRect.right > stripRect.right) {
      strip.scrollTo({
        left: strip.scrollLeft + itemRect.left - stripRect.left
          - (stripRect.width - itemRect.width) / 2,
        behavior: "auto",
      });
    }
  });
}

function renderLeaderboardResults() {
  const body = document.getElementById("table-body");
  if (!body) return;
  const entries = filteredEntries();
  body.innerHTML = tableRows(entries);
  const empty = document.getElementById("results-empty");
  if (empty) empty.hidden = entries.length > 0;
  const summary = document.getElementById("result-summary");
  if (summary) summary.textContent = `显示 ${formatNumber(entries.length)} 个模型 · ${formatNumber(state.snapshot.entriesByBoard[state.board]?.length || 0)} 条榜单记录`;
  bindActions(body);
  bindModelRows(body);
}

function bindTrends() {
  document.querySelectorAll("[data-article]").forEach(node => node.addEventListener("click", () => openReader(node.dataset.article)));
  document.getElementById("usage-search-input")?.addEventListener("input", event => {
    state.usageQuery = event.target.value;
    const board = state.snapshot.boards.find(item => item.dimension === "usage");
    const all = state.snapshot.entriesByBoard[board?.slug] || [];
    const matches = createModelQueryMatcher(state.usageQuery);
    const entries = all.filter(entry => matches(entry.displayName, entry.vendor, entry.slug));
    const body = document.getElementById("usage-list");
    body.innerHTML = usageRankingRows(entries, Math.max(...all.map(entry => entry.score || 0), 1));
    document.getElementById("usage-empty").hidden = entries.length > 0;
    document.getElementById("usage-summary").textContent = `显示 ${entries.length} / ${all.length} 个模型 · 万亿 tokens/周`;
    bindModelRows(body);
  });
  bindModelRows();
}

function bindSources() {
  document.querySelectorAll("[data-guide-board]").forEach((node) => {
    node.addEventListener("click", () => {
      if (node.dataset.guideTrends === "true") {
        location.hash = "#/trends";
        return;
      }
      const dimension = node.dataset.guideDimension || "overall";
      const requested = node.dataset.guideBoard;
      const board = requested && state.snapshot.boardBySlug?.[requested]
        ? state.snapshot.boardBySlug[requested]
        : boardsForDimension(dimension)[0];
      if (!board) {
        location.hash = "#/";
        return;
      }
      state.dimension = board.dimension || dimension;
      state.board = board.slug;
      state.sourceId = "";
      state.query = "";
      state.vendor = "";
      state.license = "";
      location.hash = "#/";
    });
  });
}

function bindSelect() {
  document.querySelectorAll("[data-slug]").forEach((node) => {
    node.addEventListener("click", () => {
      if (!node.dataset.slug) return;
      location.hash = `#/model/${encodeURIComponent(node.dataset.slug)}`;
      openModal(node.dataset.slug);
    });
  });
  document.querySelectorAll("[data-scatter-metric]").forEach((node) => {
    node.addEventListener("click", () => {
      state.scatterMetric = node.dataset.scatterMetric;
      render();
    });
  });
  document.querySelectorAll("[data-scatter-chart]").forEach((svg) => {
    svg.addEventListener("click", (event) => {
      const rect = svg.getBoundingClientRect();
      const x = (event.clientX - rect.left) / rect.width * 920;
      const y = (event.clientY - rect.top) / rect.height * 330;
      const nearest = [...svg.querySelectorAll(".scatter-hit")]
        .map((hit) => ({
          hit,
          distance: Math.hypot(hit.cx.baseVal.value - x, hit.cy.baseVal.value - y),
        }))
        .sort((a, b) => a.distance - b.distance)[0];
      const slug = nearest?.hit.dataset.slug;
      if (nearest && nearest.distance <= 28 && slug) {
        location.hash = `#/model/${encodeURIComponent(slug)}`;
        openModal(slug);
      }
    });
  });
}

function scatterChart(metric, baseEntries) {
  const boards = boardsForDimension(metric).slice(0, 1);
  const scoreBySlug = new Map();
  boards.forEach((board) => {
    (state.snapshot.entriesByBoard[board.slug] || []).forEach((entry) => {
      if (entry.score == null || Number.isNaN(entry.score)) return;
      scoreBySlug.set(entry.slug, entry.score);
    });
  });
  const points = baseEntries
    .filter((entry) => entry.priceIn != null || entry.priceOut != null)
    .map((entry) => {
      const price = blendedPrice(entry);
      const score = scoreBySlug.get(entry.slug);
      return price != null && price > 0 && score != null ? { ...entry, price, score } : null;
    })
    .filter(Boolean);
  if (points.length < 2) return `<div class="chart-empty">当前维度样本不足。</div>`;

  const speedScores = new Map();
  boardsForDimension("speed").forEach((board) => {
    (state.snapshot.entriesByBoard[board.slug] || []).forEach((entry) => {
      if (entry.score != null) speedScores.set(entry.slug, entry.score);
    });
  });
  const speedValues = points.map((point) => speedScores.get(point.slug)).filter((value) => value != null);
  const speedMin = Math.min(...(speedValues.length ? speedValues : [0]));
  const speedMax = Math.max(...(speedValues.length ? speedValues : [1]));
  const minLog = Math.log10(Math.min(...points.map((point) => point.price)));
  const maxLog = Math.log10(Math.max(...points.map((point) => point.price)));
  const plotLeft = 58;
  const plotTop = 22;
  const plotWidth = 842;
  const plotHeight = 268;
  const normalizeX = (price) => (Math.log10(price) - minLog) / Math.max(maxLog - minLog, .01);
  const scoreMin = Math.floor(Math.min(...points.map((point) => point.score)) / 10) * 10;
  const scoreMax = Math.max(Math.ceil(Math.max(...points.map((point) => point.score)) / 10) * 10, scoreMin + 10);
  const normalizeY = (score) => 1 - (score - scoreMin) / (scoreMax - scoreMin);
  const xFor = (price) => plotLeft + normalizeX(price) * plotWidth;
  const yFor = (score) => plotTop + normalizeY(score) * plotHeight;
  const gridValues = [-2, -1, 0, 1, 2, 3, 4].filter((decade) => decade >= minLog - .01 && decade <= maxLog + .01);
  const labels = { [-2]: "¥0.01", [-1]: "¥0.1", 0: "¥1", 1: "¥10", 2: "¥100", 3: "¥1000", 4: "¥1万" };
  const scoreLines = [scoreMin, (scoreMin + scoreMax) / 2, scoreMax];

  return `
    ${disclosure(`评分来源：${boards[0]?.name || "未提供"}`, "仅该榜内比较，价格为综合榜记录。气泡速度来自独立速度榜，不参与评分。")}
    <div class="scatter-wrap">
      <svg viewBox="0 0 920 330" role="img" aria-label="能力价格散点图" data-scatter-chart>
        <defs>
          <linearGradient id="scatter-bg" x1="0" y1="0" x2="1" y2="1">
            <stop offset="0%" stop-color="#6366F1" stop-opacity=".09"/>
            <stop offset="52%" stop-color="#0EA5E9" stop-opacity=".05"/>
            <stop offset="100%" stop-color="#F97316" stop-opacity=".08"/>
          </linearGradient>
          <linearGradient id="scatter-axis" x1="0" y1="0" x2="1" y2="0">
            <stop offset="0%" stop-color="#6366F1" stop-opacity=".65"/>
            <stop offset="100%" stop-color="#0EA5E9" stop-opacity=".65"/>
          </linearGradient>
        </defs>
        <rect x="${plotLeft}" y="${plotTop}" width="${plotWidth}" height="${plotHeight}" rx="18" fill="url(#scatter-bg)"/>
        ${scoreLines.map((score) => `
          <line x1="${plotLeft}" y1="${yFor(score)}" x2="${plotLeft + plotWidth}" y2="${yFor(score)}" stroke="currentColor" stroke-opacity=".08"/>
          <text x="${plotLeft - 10}" y="${yFor(score) + 4}" text-anchor="end" class="scatter-label">${score.toFixed(0)}</text>
        `).join("")}
        ${gridValues.map((decade) => {
          const ratio = Math.min(Math.max((decade - minLog) / Math.max(maxLog - minLog, .01), 0), 1);
          return `
            <line x1="${plotLeft + ratio * plotWidth}" y1="${plotTop}" x2="${plotLeft + ratio * plotWidth}" y2="${plotTop + plotHeight}" stroke="currentColor" stroke-opacity=".07"/>
            <text x="${plotLeft + ratio * plotWidth}" y="${plotTop + plotHeight + 20}" text-anchor="middle" class="scatter-label">${labels[decade]}</text>
          `;
        }).join("")}
        <line x1="${plotLeft}" y1="${plotTop + plotHeight}" x2="${plotLeft + plotWidth}" y2="${plotTop + plotHeight}" stroke="url(#scatter-axis)" stroke-width="1.6"/>
        ${points.map((point) => {
          const x = plotLeft + normalizeX(point.price) * plotWidth;
          const y = plotTop + normalizeY(point.score) * plotHeight;
          const speed = speedScores.get(point.slug);
          const speedRatio = speedValues.length && speed != null ? Math.min(Math.max((speed - speedMin) / Math.max(speedMax - speedMin, .01), 0), 1) : .35;
          const radius = 4 + speedRatio * 6;
          const color = scoreColor(point.score);
          const label = `${point.displayName} · ${metricLabel(metric)} ${point.score.toFixed(1)} · ${formatPrice(point.price)}`;
          return `
            <circle cx="${x.toFixed(1)}" cy="${y.toFixed(1)}" r="${(radius * 1.8).toFixed(1)}" fill="${color}" opacity=".12"/>
            <circle cx="${x.toFixed(1)}" cy="${y.toFixed(1)}" r="${radius.toFixed(1)}" fill="${color}" fill-opacity=".86"/>
            <circle class="scatter-hit" cx="${x.toFixed(1)}" cy="${y.toFixed(1)}" r="7" fill="rgba(0,0,0,0)" pointer-events="all" data-slug="${escapeAttr(point.slug)}"><title>${escapeHtml(label)}</title></circle>
          `;
        }).join("")}
      </svg>
    </div>
  `;
}

function metricLabel(slug) {
  return DIMENSIONS.find((dimension) => dimension.slug === slug)?.name || "能力";
}

function bindModelRows(root = document) {
  root.querySelectorAll("[data-slug]").forEach((node) => {
    const slug = node.dataset.slug;
    if (!slug) return;
    const open = () => {
      location.hash = `#/model/${encodeURIComponent(slug)}`;
      openModal(slug);
    };
    node.addEventListener("click", event => { if (!event.target.closest("button, a, input, select")) open(); });
    node.addEventListener("keydown", (event) => {
      if (event.target === node && (event.key === "Enter" || event.key === " ")) {
        event.preventDefault();
        open();
      }
    });
  });
}

function openModal(slug) {
  const detail = modelDetail(slug);
  if (!detail) return;
  modalTitle.textContent = detail.model.displayName;
  modalContent.innerHTML = detailTemplate(detail);
  bindActions(modalContent);
  modalContent.querySelectorAll("[data-related-model]").forEach(node => node.addEventListener("click", () => {
    location.hash = `#/model/${encodeURIComponent(node.dataset.relatedModel)}`;
    openModal(node.dataset.relatedModel);
  }));
  modalContent.scrollTop = 0;
  modal.hidden = false;
  document.body.style.overflow = "hidden";
  modal.querySelector("[data-close-modal].icon-button")?.focus();
}

function closeModal() {
  modal.hidden = true;
  modalContent.innerHTML = "";
  document.body.style.overflow = "";
}

function detailTemplate({ model, scores }) {
  const primary = primaryDetailScore(scores);
  const radarScores = selectRadarScores(scores);
  const related = sameVendorModels(model, [...Object.values(state.snapshot.models), ...Object.values(state.snapshot.entriesByBoard).flat().map(entry => ({...mergeModelMetadata(entry, state.snapshot.models[entry.slug]), slug:entry.slug}))]);
  const stat = (label, value) => `<div class="detail-spec"><dt>${label}</dt><dd>${escapeHtml(value)}</dd></div>`;
  const specs = [["上下文", textMetadata(model.contextWindow)], ["参数量", parameterLabel(model.paramsB)], ["许可", textMetadata(model.license)], ["发布日期", detailDate(model.releaseDate)]];
  const known = specs.filter(([,value]) => value !== "未获取");
  const missing = specs.filter(([,value]) => value === "未获取");
  const valueText = score => Number.isFinite(score.score) ? `${score.score}${score.unit ? ` ${score.unit}` : ""}` : "成绩未获取";
  const rankText = score => Number.isInteger(score.rank) && score.rank > 0 ? `#${score.rank}` : "名次未获取";
  return `
    <div class="detail-intro"><span>${escapeHtml(textMetadata(model.vendor))}</span><span>${scores.length} 个榜单记录</span></div>
    <section class="detail-primary" aria-label="主要榜单成绩">${primary ? `<div><span>${escapeHtml(primary.boardName)}</span><strong>${escapeHtml(valueText(primary))}</strong><small>${rankText(primary)} · 仅此榜排名</small></div><p>${sourceLink(primary.sourceUrl, "成绩来源")} · 抓取 ${escapeHtml(detailDate(primary.fetchedAt))}</p>` : `<p>暂无可展示的榜单成绩</p>`}</section>
    ${modelActions(model.slug)}
    ${known.length ? `<dl class="detail-specs" aria-label="已知模型规格">${known.map(([label,value]) => stat(label,value)).join("")}</dl>` : ""}
    <section class="detail-pricing" aria-label="模型价格"><h3>每百万 tokens 价格</h3><dl class="detail-price-grid">${stat("输入", rawPriceLabel(model.priceIn,model.currency))}${stat("输出",rawPriceLabel(model.priceOut,model.currency))}</dl></section>
    <details class="detail-extra"><summary>资料与价格出处${missing.length ? ` · ${missing.length} 项资料未获取` : ""}</summary><div class="disclosure-body">
      ${missing.length ? `<p>${missing.map(([label]) => label).join("、")}：未获取，不用抓取日期代替发布日期。</p>` : ""}
      ${model.releaseDateSourceUrl ? `<p>${sourceLink(model.releaseDateSourceUrl,"发布日期出处")}</p>` : ""}
      <p>${sourceLink(model.sourceUrl,"模型记录来源（非必然官网）")}</p><p>价格记录：${escapeHtml(model.priceBoardName)} · 抓取 ${escapeHtml(fullTime(model.priceFetchedAt))}</p><p>${sourceLink(model.priceSourceUrl,"价格来源")}。原币种展示，不混合不同来源价格；缺失不按零计算。</p>
    </div></details>
    <details class="detail-results"><summary>全部榜单成绩 · ${scores.length} 条</summary><div class="disclosure-body"><p class="detail-caution">不同榜单不是统一量尺，请逐榜查看。</p>
      ${scores.length ? `<div class="detail-score-list">${groupScoresByDimension(scores).map(group => `<section class="detail-score-group"><h2>${escapeHtml(metricLabel(group.dimension))}<span>${group.scores.length} 个榜单</span></h2>${group.scores.map(score => { const usage = (score.dimension || score.boardSlug) === "usage"; return `<article class="detail-score${usage ? " detail-score-usage" : ""}"><div class="detail-score-heading"><h3>${escapeHtml(score.boardName)}</h3><strong>${escapeHtml(valueText(score))}</strong><span>${rankText(score)}</span></div><details><summary>来源与评测说明</summary><p>${sourceLink(score.sourceUrl,"榜单来源")} · ${escapeHtml(score.board?.metric?.name || score.board?.scoreType || "指标未提供")}</p><p>成功抓取：${escapeHtml(fullTime(score.fetchedAt))} · 评测版本：${escapeHtml(score.board?.evaluation?.version || score.board?.release || "未获取")}</p>${usage ? `<p>仅表示 OpenRouter 聚合平台内的使用趋势，不代表模型能力、质量、市场份额或全球调用量；不进入能力雷达。</p>` : ""}</details></article>`; }).join("")}</section>`).join("")}</div>` : `<p class="muted">暂无榜单成绩，缺失不作为零分。</p>`}
    </div></details>
    ${radarScores.length >= 3 ? `<details class="detail-radar"><summary>相对位置雷达</summary><p class="muted">各榜内 min-max 相对位置，不是统一能力分数；每维取首个有效榜，不跨榜汇总。</p>${radarChart(radarScores)}</details>` : ""}
    ${related.length ? `<details class="detail-related"><summary>同厂商其他模型 · ${related.length}</summary><div class="related-model-list">${related.map(item => `<button type="button" class="chip" data-related-model="${escapeAttr(item.slug)}">${escapeHtml(item.displayName || item.slug)}</button>`).join("")}</div></details>` : ""}
  `;
}
function groupScoresByDimension(scores) {
  const groups = new Map();
  for (const score of scores) {
    const dimension = score.dimension || score.boardSlug;
    if (!groups.has(dimension)) groups.set(dimension, []);
    groups.get(dimension).push(score);
  }
  return [...groups].map(([dimension, values]) => ({ dimension, scores: values }));
}
function selectRadarScores(scores) {
  const priority = ["overall", "coding", "writing", "multimodal", "agent", "math", "search", "speed", "value"];
  const groups = scores
    .filter((score) => (score.dimension || score.boardSlug) !== "usage"
      && Number.isFinite(score.score)
      && Number.isFinite(score.scoreMin)
      && Number.isFinite(score.scoreMax)
      && score.scoreMax > score.scoreMin)
    .reduce((groups, score) => {
      const dimension = score.dimension || score.boardSlug;
      if (!groups.has(dimension)) groups.set(dimension, score);
      return groups;
    }, new Map());
  return Array.from(groups.values())
    .sort((a, b) => {
      const left = priority.indexOf(a.dimension || a.boardSlug);
      const right = priority.indexOf(b.dimension || b.boardSlug);
      if (left !== right) return (left < 0 ? 999 : left) - (right < 0 ? 999 : right);
      return radarRatio(b) - radarRatio(a);
    })
    .slice(0, 6);
}

function radarRatio(score) {
  return scoreRatio(score.score, score.scoreMin, score.scoreMax);
}

function radarChart(scores) {
  const width = 620;
  const height = 430;
  const centerX = width / 2;
  const centerY = height / 2 + 4;
  const radius = 142;
  const angleStep = (Math.PI * 2) / scores.length;
  const startAngle = -Math.PI / 2;
  const pointFor = (index, ratio) => {
    const angle = startAngle + index * angleStep;
    return {
      x: centerX + Math.cos(angle) * radius * ratio,
      y: centerY + Math.sin(angle) * radius * ratio,
    };
  };
  const polygon = (ratio) => scores.map((_, index) => {
    const point = pointFor(index, ratio);
    return `${index === 0 ? "M" : "L"}${point.x.toFixed(1)} ${point.y.toFixed(1)}`;
  }).join(" ") + " Z";
  const dataPoints = scores.map((score, index) => pointFor(index, radarRatio(score)));
  const dataPath = dataPoints.map((point, index) => `${index === 0 ? "M" : "L"}${point.x.toFixed(1)} ${point.y.toFixed(1)}`).join(" ") + " Z";

  return `
    <section class="panel radar-panel">
      <div class="panel-head">
        <div>
          <h2>能力雷达</h2>
          <p class="panel-sub">各榜样本内 min-max 相对位置（非百分位）；不计算跨榜均值</p>
        </div>
        <div class="radar-summary">
          <strong>${scores.length} 维</strong>
          <span>不同轴不可当作统一尺度</span>
        </div>
      </div>
      <div class="panel-body">
        <div class="radar-wrap">
          <svg viewBox="0 0 ${width} ${height}" role="img" aria-label="模型能力雷达图">
            <defs>
              <linearGradient id="radar-fill" x1="0" y1="0" x2="1" y2="1">
                <stop offset="0%" stop-color="#6366F1" stop-opacity=".42"/>
                <stop offset="55%" stop-color="#0EA5E9" stop-opacity=".22"/>
                <stop offset="100%" stop-color="#F97316" stop-opacity=".10"/>
              </linearGradient>
              <linearGradient id="radar-stroke" x1="0" y1="0" x2="1" y2="1">
                <stop offset="0%" stop-color="#6366F1"/>
                <stop offset="50%" stop-color="#0EA5E9"/>
                <stop offset="100%" stop-color="#F97316"/>
              </linearGradient>
            </defs>
            ${[.25, .5, .75, 1].map((ratio) => `
              <path d="${polygon(ratio)}" fill="${ratio === 1 ? "transparent" : "currentColor"}" fill-opacity="${ratio === 1 ? 0 : .03}" stroke="currentColor" stroke-opacity="${ratio === 1 ? .14 : .08}"/>
            `).join("")}
            ${scores.map((_, index) => {
              const point = pointFor(index, 1);
              return `<line x1="${centerX}" y1="${centerY}" x2="${point.x}" y2="${point.y}" stroke="currentColor" stroke-opacity=".07"/>`;
            }).join("")}
            <path d="${dataPath}" fill="url(#radar-fill)" stroke="url(#radar-stroke)" stroke-width="2.4" stroke-linejoin="round"/>
            ${dataPoints.map((point) => `
              <circle cx="${point.x.toFixed(1)}" cy="${point.y.toFixed(1)}" r="5.4" fill="#fff"/>
              <circle cx="${point.x.toFixed(1)}" cy="${point.y.toFixed(1)}" r="3.4" fill="url(#radar-stroke)"/>
            `).join("")}
            ${scores.map((score, index) => {
              const angle = startAngle + index * angleStep;
              const anchor = {
                x: centerX + Math.cos(angle) * (radius + 42),
                y: centerY + Math.sin(angle) * (radius + 34),
              };
              const label = axisLabel(score);
              const value = `${Math.round(radarRatio(score) * 100)}% ${score.rank ? `#${score.rank}` : ""}`;
              const anchorX = Math.cos(angle) < -.25 ? "end" : Math.cos(angle) > .25 ? "start" : "middle";
              return `
                <text x="${anchor.x}" y="${anchor.y - 4}" text-anchor="${anchorX}" class="radar-label">${escapeHtml(label)}</text>
                <text x="${anchor.x}" y="${anchor.y + 18}" text-anchor="${anchorX}" class="radar-value">${escapeHtml(value)}</text>
              `;
            }).join("")}
          </svg>
        </div>
      </div>
    </section>
  `;
}

function axisLabel(score) {
  const labels = {
    overall: "综合", coding: "代码", writing: "写作", multimodal: "多模态",
    agent: "Agent", search: "搜索", speed: "速度", value: "性价比", math: "数学",
    reasoning: "推理", instruction: "指令遵循", analysis: "数据分析",
  };
  const dimension = score.dimension || score.boardSlug;
  return labels[dimension] || score.boardName?.split(" ")[0] || dimension;
}

function filteredEntries() {
  const boardData = state.snapshot.boardEntries?.[state.board];
  const entries = [...(boardData?.entries || state.snapshot.entriesByBoard[state.board] || [])];
  const matches = createModelQueryMatcher(state.query);
  const filtered = entries.filter((entry) => {
    const matchesKeyword = entry.searchFields
      ? matchesSearchFields(matches, entry.searchText, entry.searchFields)
      : matches(entry.displayName, entry.vendor, entry.slug);
    const matchesVendor = !state.vendor || entry.vendor === state.vendor;
    const matchesLicense = !state.license || (entry.license || "") === state.license;
    return matchesKeyword && matchesVendor && matchesLicense
      && (!state.region || modelRegion(entry.vendor || state.snapshot.models[entry.slug]?.vendor) === state.region)
      && (!state.favoritesOnly || favorites.has(entry.slug));
  });

  const sorters = {
    rank: (a, b) => (a.rank || 9999) - (b.rank || 9999),
    score: (a, b) => (b.score ?? -1) - (a.score ?? -1),
    price: (a, b) => (blendedPrice(a) ?? 999999) - (blendedPrice(b) ?? 999999),
    release: (a, b) => (b.releaseDate || "").localeCompare(a.releaseDate || ""),
  };
  return filtered.sort(sorters[state.sort] || sorters.rank);
}

function vendorOptions() {
  const values = state.snapshot.boardEntries?.[state.board]?.vendors
    || [...new Set((state.snapshot.entriesByBoard[state.board] || []).map((entry) => entry.vendor).filter(Boolean))].sort();
  return `<option value="">全部厂商</option>${values.map((value) => `<option value="${escapeAttr(value)}" ${value === state.vendor ? "selected" : ""}>${escapeHtml(value)}</option>`).join("")}`;
}

function licenseOptions() {
  const values = state.snapshot.boardEntries?.[state.board]?.licenses
    || [...new Set((state.snapshot.entriesByBoard[state.board] || []).map((entry) => entry.license).filter(Boolean))].sort();
  return `<option value="">全部许可</option>${values.map((value) => `<option value="${escapeAttr(value)}" ${value === state.license ? "selected" : ""}>${escapeHtml(value)}</option>`).join("")}`;
}

function boardsForDimension(dimension) {
  return state.snapshot.boards
    .filter((board) => board.dimension === dimension
      && (!state.sourceId || (board.sourceId || board.source?.id || "") === state.sourceId))
    .sort((a, b) => Number(!!a.historical) - Number(!!b.historical)
      || String(a.name || "").localeCompare(String(b.name || ""), "zh-CN")
      || String(a.slug || "").localeCompare(String(b.slug || ""), "zh-CN"));
}

function sourceOptions(boards) {
  const sources = [...new Map(boards.map((board) => {
    const id = board.sourceId || board.source?.id || "";
    const name = board.source?.name || state.snapshot.sources?.find((source) => source.id === id)?.name || id || "来源未分类";
    return [id, { id, name }];
  })).values()];
  if (sources.length < 2) return "";
  const activeCount = state.snapshot.boards.filter((board) => board.dimension === state.dimension && (!state.sourceId || (board.sourceId || board.source?.id || "") === state.sourceId)).length;
  return `<label class="board-source-filter">榜单来源 <select id="source-select" aria-label="按来源筛选榜单"><option value="">全部来源 (${boards.length})</option>${sources.filter((source) => source.id).map((source) => `<option value="${escapeAttr(source.id)}" ${source.id === state.sourceId ? "selected" : ""}>${escapeHtml(source.name)} · ${boards.filter((board) => (board.sourceId || board.source?.id || "") === source.id).length}</option>`).join("")}</select><span class="source-board-count">当前 ${activeCount} 个榜单</span></label>`;
}

function findModel(slug) {
  return !!state.snapshot.models[slug] || !!state.snapshot.entriesByModel[slug]?.length;
}

function modelDetail(slug) {
  const modelEntries = state.snapshot.entriesByModel[slug] || [];
  const firstEntry = modelEntries[0]?.entry;
  const stored = state.snapshot.models[slug];
  if (!firstEntry && !stored) return null;
  const selectedPrice = selectPriceRecord(state.snapshot.entriesByBoard, slug);
  const priceRecord = selectedPrice?.entry || (stored?.priceIn != null || stored?.priceOut != null ? stored : null);
  const priceBoard = selectedPrice?.boardSlug;
  const model = { ...mergeModelMetadata(firstEntry, stored), priceIn:priceRecord?.priceIn, priceOut:priceRecord?.priceOut, currency:priceRecord?.currency, slug,
    priceBoardName: state.snapshot.boards.find(board => board.slug === priceBoard)?.name || "模型元数据记录",
    priceFetchedAt: priceRecord?.fetchedAt,
    priceSourceUrl: priceRecord?.sourceUrl || state.snapshot.boards.find(board => board.slug === priceBoard)?.url,
  };
  const scores = modelEntries.map(({ boardSlug, entry }) => {
    const board = state.snapshot.boardBySlug[boardSlug];
    const range = state.snapshot.scoreRanges[boardSlug] || {};
    return {
      boardSlug,
      dimension: board?.dimension || boardSlug,
      boardName: board?.name || boardSlug,
      rank: entry.rank,
      score: Number.isFinite(entry.score) ? entry.score : null,
      board,
      sourceUrl: entry.sourceUrl || board?.url || board?.source?.url,
      fetchedAt: entry.fetchedAt || board?.health?.lastSuccessAt || board?.lastSuccessAt,
      unit: scoreUnit(board),
      scoreMin: range.min,
      scoreMax: range.max,
    };
  });
  return { model, scores };
}

function modelSlugForName(name) {
  const overall = state.snapshot.entriesByBoard.overall || [];
  const exact = overall.find((entry) => entry.displayName === name);
  if (exact) return exact.slug;
  const key = normalizeModelName(name);
  const match = overall.find((entry) => normalizeModelName(entry.displayName) === key);
  return match?.slug || null;
}

function normalizeModelName(name) {
  return textBefore(name.toLowerCase(), "(")
    .replace(/[-_]/g, " ")
    .replace(/\s+/g, " ")
    .trim();
}

function textBefore(text, separator) {
  const index = text.indexOf(separator);
  return index === -1 ? text : text.slice(0, index);
}

function tierPicks(entries) {
  const tierRules = [
    { label: "免费", test: (price) => price === 0 },
    { label: "入门 ≤¥1", test: (price) => price > 0 && price <= 1 },
    { label: "主力 ≤¥5", test: (price) => price > 1 && price <= 5 },
    { label: "旗舰 >¥5", test: (price) => price > 5 },
  ];
  return tierRules.map((rule) => {
    const model = entries.filter((entry) => rule.test(blendedPrice(entry))).sort((a, b) => b.score - a.score)[0];
    return { ...rule, model };
  });
}

function blendedPrice(entry) {
  return estimateBlendedPrice(entry);
}

function formatPrice(price) {
  if (price == null) return "—";
  return `¥${price.toFixed(2)}`;
}

function formatDate(value) {
  if (!value) return "—";
  return String(value).slice(0, 10);
}

function formatNumber(value) {
  return numberFormatter.format(value);
}

function matchesSearchFields(matcher, rawFields, normalizedFields) {
  return rawFields.some(value => value.includes(matcher.raw))
    || (matcher.normalized.length > 0 && normalizedFields.some(value => value.includes(matcher.normalized)));
}

function escapeHtml(value) {
  return String(value ?? "").replace(/[&<>"']/g, (char) => ({
    "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;",
  })[char]);
}

function escapeAttr(value) {
  return escapeHtml(value);
}

function sourceLink(url, label = "榜单来源") {
  const safe = safeUrl(url);
  return safe ? `<a href="${escapeAttr(safe)}" target="_blank" rel="noopener noreferrer">${escapeHtml(label)} ↗</a>` : `<span class="muted">来源链接未提供</span>`;
}
function fullTime(value) {
  if (!value || !Number.isFinite(Date.parse(value))) return "未提供";
  return new Date(value).toLocaleString("zh-CN", { timeZoneName: "short" });
}
function boardInfo(slug) {
  const board = state.snapshot.boards.find(x => x.slug === slug) || {};
  const { success, stale, missing, health } = boardStatus(board);
  const evaluation = board.evaluation || {};
  const version = evaluation.version || board.release;
  const noEntries = !(state.snapshot.entriesByBoard[slug] || []).length;
  const source = board.source || (state.snapshot.sources || []).find(x => x.id === board.sourceId) || {};
  const badges = [noEntries && "数据缺失", stale && "缓存过期", missing && "抓取时间未知", (health.error || health.latestAttemptStatus === "error") && "抓取失败", health.anomalies?.length && "变化提醒"].filter(Boolean);
  return `<details class="board-info" aria-label="数据来源与状态">
    <summary><span class="provenance-label">${escapeHtml(source.name || board.sourceId || board.name || slug)}</span><span class="provenance-time">抓取 ${escapeHtml(success ? formatDate(success) : "时间未知")}</span>${badges.map(x => `<span class="status-badge">${escapeHtml(x)}</span>`).join("")}<span class="disclosure-label">来源与指标说明</span></summary>
    <div class="disclosure-body"><h2>${escapeHtml(board.name || slug)} · ${sourceLink(board.url || source.url, "查看原始榜单")}</h2>
    <p class="muted">跨榜分数不可直接比较，本应用不计算跨榜综合分。</p>
    <p>${escapeHtml(metricExplanation(board))}</p>
    <dl class="time-grid"><div><dt>快照生成时间</dt><dd>${escapeHtml(fullTime(state.snapshot.generatedAt))}</dd></div><div><dt>本榜成功抓取时间</dt><dd>${escapeHtml(fullTime(success))}</dd></div><div><dt>上游评测版本 / 更新时间</dt><dd>${escapeHtml(version || "版本未提供")} / ${escapeHtml(upstreamDateLabel(board))}</dd></div></dl>
    <p class="${stale || missing || noEntries ? "warning" : "muted"}">${noEntries ? "本榜数据缺失。" : ""}${missing ? "成功抓取时间缺失，无法判断缓存年龄。" : stale ? `抓取缓存已超过 ${health.staleAfterHours || 48} 小时，可能过期。` : "抓取缓存未超过过期阈值。"} 抓取成功不等于上游更新；版本号不是抓取时间。</p>
    ${health.latestAttemptAt ? `<p class="muted">最近尝试：${escapeHtml(fullTime(health.latestAttemptAt))} · ${escapeHtml(health.latestAttemptStatus || "未知")}</p>` : ""}
    ${health.error ? `<p class="warning">抓取异常：${escapeHtml(health.error)}；保留已有可用数据。</p>` : ""}
    ${(health.anomalies || []).map(x => `<p class="warning">变化提示：${escapeHtml(x.message || x.code || "未知异常")}（不代表已确认的数据错误）</p>`).join("")}
  </div></details>`;
}
function modelActions(slug) {
  const favorite = favorites.has(slug), selected = state.comparison.includes(slug);
  return `<span class="model-actions"><button type="button" class="chip" data-favorite="${escapeAttr(slug)}" aria-pressed="${favorite}" aria-label="${favorite ? "取消收藏" : "收藏"} ${escapeAttr(slug)}">${favorite ? "★ 已收藏" : "☆ 收藏"}</button><button type="button" class="chip" data-compare="${escapeAttr(slug)}" aria-pressed="${selected}">${selected ? "移出对比" : "加入对比"}</button></span>`;
}
function selectionToolbar() {
  return `<div class="selection-toolbar"><label><input type="checkbox" id="favorites-only" ${state.favoritesOnly ? "checked" : ""}> 只看收藏（${favorites.size}）</label><a href="#/compare">独立对比（${state.comparison.length}/4）</a><span class="selection-toolbar-note">收藏仅存当前浏览器</span></div><p role="status" class="warning">${escapeHtml(state.notice)}</p>`;
}
function bindActions(root = app) {
  root.querySelectorAll("[data-favorite]").forEach(node => node.addEventListener("click", event => {
    event.stopPropagation();
    const slug = node.dataset.favorite;
    if (favorites.has(slug)) favorites.delete(slug); else favorites.add(slug);
    state.notice = saveFavorites(storage, favorites) ? "" : "浏览器不允许保存，收藏仅在本次页面会话有效。";
    render();
    if (!modal.hidden) openModal(slug);
  }));
  root.querySelectorAll("[data-compare]").forEach(node => node.addEventListener("click", event => {
    event.stopPropagation();
    const result = toggleComparison(state.comparison, node.dataset.compare);
    state.comparison = result.selected; state.notice = result.error;
    if (!saveComparison(storage, state.comparison) && !state.notice) state.notice = "浏览器不允许保存，对比选择仅在本次会话有效。";
    render();
    if (!modal.hidden) openModal(node.dataset.compare);
  }));
  root.querySelector("#favorites-only")?.addEventListener("change", event => { state.favoritesOnly = event.target.checked; render(); });
}
function comparisonTemplate() {
  const board = state.snapshot.boards.find(x => x.slug === state.compareBoard) || state.snapshot.boards[0];
  if (!board) return `<div class="empty-state">暂无可对比榜单</div>`;
  state.compareBoard = board.slug;
  const columns = comparableEntries(state.snapshot.entriesByBoard, board.slug, state.comparison);
  return `<div class="view-header"><div><h1>独立模型对比</h1><p>最多 4 个模型 · 同榜原始成绩对比</p></div><a href="#/">返回榜单添加模型</a></div>
    <p role="status" class="warning">${escapeHtml(state.notice)}</p>
    <label class="compare-selector">对比榜单 <select id="compare-board">${state.snapshot.boards.map(x => `<option value="${escapeAttr(x.slug)}" ${x.slug === board.slug ? "selected" : ""}>${escapeHtml(x.name)}</option>`).join("")}</select></label>
    ${boardInfo(board.slug)}
    ${columns.length ? `<div class="panel comparison-scroll" tabindex="0" role="region" aria-label="同榜模型对比，可横向滚动"><table class="comparison-table"><thead><tr><th>同榜指标</th>${columns.map(({slug,entry}) => `<th>${escapeHtml(entry?.displayName || state.snapshot.models[slug]?.displayName || slug)}<br><button class="chip" data-compare="${escapeAttr(slug)}">移除</button></th>`).join("")}</tr></thead><tbody>${[
      ["名次", x => x ? `#${x.rank || "—"}` : "本榜未收录"],
      ["原始成绩", x => x?.score == null ? "未提供（不补零）" : String(x.score)],
      ["开发者", x => x?.vendor || "未提供"],
      ["估算混合价 / 1M", x => x ? formatPrice(blendedPrice(x)) : "未提供"],
      ["上下文", x => x?.contextWindow || "未提供"],
      ["模型发布日期", x => x?.releaseDate || "未提供"],
    ].map(([label, value]) => `<tr><th scope="row">${label}</th>${columns.map(({entry}) => `<td>${escapeHtml(value(entry))}</td>`).join("")}</tr>`).join("")}</tbody></table></div>` : `<div class="empty-state">尚未选择模型。回到排行榜点击“加入对比”。</div>`}
    ${disclosure("价格与可比性说明", "价格按 (输入 ×3 + 输出) ÷4 估算，USD 固定按 7.2 换算；缺失项不作为免费或零分。不同模型配置仍可能影响可比性。")}`;
}
function bindComparison() {
  document.getElementById("compare-board")?.addEventListener("change", event => { state.compareBoard = event.target.value; render(); });
  bindActions();
}
function historyTemplate(slug) {
  const raw = state.snapshot.historyByBoard?.[slug];
  const history = (Array.isArray(raw) ? raw : []).filter(x => x && Number.isFinite(Date.parse(x.fetchedAt))).slice().sort((a,b) => Date.parse(a.fetchedAt) - Date.parse(b.fetchedAt));
  const previous = history.length > 1 ? history[history.length - 2] : null;
  const latest = history.at(-1);
  const canCompare = historyComparable(previous, latest);
  const changes = canCompare ? (latest.entries || []).flatMap(entry => {
    const old = (previous.entries || []).find(x => x.slug === entry.slug);
    if (!old || (old.rank === entry.rank && old.score === entry.score)) return [];
    return [{ entry, old }];
  }) : [];
  if (!history.length) return "";
  return `<details class="history-panel"><summary>历史变化 · ${history.length} 次记录${canCompare && changes.length ? ` · ${changes.length} 项变化` : ""}</summary><div class="disclosure-body"><p class="muted">仅展示真实成功抓取记录；抓取时间不是上游评测发布时间，评测版本变化可能导致成绩不可比。历史可能只保留 Top 100，缺失模型不推断为退榜。</p>
    ${history.length ? `<details><summary>${history.length} 次抓取记录（点击展开时间线）</summary><ul>${history.map(x => `<li>${escapeHtml(fullTime(x.fetchedAt))} · ${escapeHtml(x.modelCount ?? "未知")} 个模型 · 评测版本 ${escapeHtml(x.evaluationVersion || "未知")}${x.truncated ? " · 仅保留部分记录" : ""}</li>`).join("")}</ul></details>` : `<p>暂无历史记录（旧快照可能不含历史），不生成虚构趋势。</p>`}
    ${previous ? `<h3>最近两次抓取的变化</h3><p class="muted">${escapeHtml(fullTime(previous.fetchedAt))} → ${escapeHtml(fullTime(latest.fetchedAt))}</p>${!canCompare ? "<p>评测版本未知或发生变化，不推断名次/成绩升降；请查看采集记录。</p>" : changes.length ? `<ul>${changes.slice(0,20).map(({entry,old}) => `<li>${escapeHtml(entry.display_name || entry.slug)}：名次 ${escapeHtml(old.rank ?? "未提供")} → ${escapeHtml(entry.rank ?? "未提供")}；原始成绩 ${escapeHtml(old.score ?? "未提供")} → ${escapeHtml(entry.score ?? "未提供")}</li>`).join("")}</ul>` : "<p>共同保留的模型中未发现名次或成绩变化。</p>"}` : history.length ? "<p>只有一次记录，尚不能计算历史变化。</p>" : ""}
  </div></details>`;
}

function disclosure(label, text) {
  return `<details class="inline-disclosure"><summary>${escapeHtml(label)}</summary><p>${escapeHtml(text)}</p></details>`;
}

let readerTrigger = null;
let readerArticle = null;
let translationController = null;
let translatedArticle = null;
const translateArticleText = createTranslator();
function initReader() {
  const reader = document.getElementById("news-reader");
  reader.querySelector("#reader-translate").addEventListener("click", translateReader);
  reader.querySelectorAll("[data-close-reader]").forEach(node => node.addEventListener("click", closeReader));
  reader.addEventListener("keydown", event => {
    if (event.key === "Escape") { event.preventDefault(); closeReader(); }
    if (event.key === "Tab") {
      const first = reader.querySelector("[data-reader-source]"), last = reader.querySelector("#reader-content");
      if (event.shiftKey && document.activeElement === first) { event.preventDefault(); last.focus(); }
      else if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first.focus(); }
    }
  });
}
function articleContentTemplate(article = {}) {
  const paragraphs = typeof article.content === "string" ? article.content.trim().slice(0, 8000).split(/\n\s*\n/).filter(Boolean) : [];
  return `<p class="reader-date">${escapeHtml(formatDate(article.publishedAt || article.published_at))} · Artificial Analysis</p><h1 class="reader-article-title">${escapeHtml(article.title || "资讯阅读")}</h1>${paragraphs.length ? paragraphs.map(text => `<p>${escapeHtml(text)}</p>`).join("") : `<p class="reader-empty">正文未获取，请点击上方“打开原文”。</p>`}`;
}
function openReader(url) {
  const safe = articleUrl(url);
  if (!safe) return;
  const article = (state.snapshot.news?.articles || []).find(item => articleUrl(item.url) === safe);
  if (!article) return;
  const reader = document.getElementById("news-reader");
  readerTrigger = document.activeElement;
  readerArticle = article; translatedArticle = null;
  const translateButton = document.getElementById("reader-translate");
  translateButton.disabled = !article.content?.trim();
  translateButton.textContent = "翻译为中文";
  document.getElementById("reader-translation-status").textContent = "按需机翻，将文章文本发送至 MyMemory（第三方）。";
  document.getElementById("reader-title").textContent = "资讯阅读";
  reader.querySelector("[data-reader-source]").href = safe;
  const content = document.getElementById("reader-content");
  content.innerHTML = articleContentTemplate(article);
  content.scrollTop = 0;
  reader.hidden = false;
  document.body.style.overflow = "hidden";
  document.querySelectorAll(".app-sidebar, .app-topbar, #app, .app-footer, .mobile-nav, .compare-tray").forEach(node => { node.inert = true; });
  reader.querySelector("[data-close-reader].icon-button").focus();
}
function closeReader() {
  const reader = document.getElementById("news-reader");
  if (!reader || reader.hidden) return;
  translationController?.abort(); translationController = null;
  readerArticle = null; translatedArticle = null;
  reader.hidden = true;
  document.getElementById("reader-content").replaceChildren();
  document.querySelectorAll(".app-sidebar, .app-topbar, #app, .app-footer, .mobile-nav, .compare-tray").forEach(node => { node.inert = false; });
  document.body.style.overflow = "";
  if (readerTrigger?.isConnected) readerTrigger.focus({ preventScroll: true });
  readerTrigger = null;
}

async function translateReader() {
  if (!readerArticle?.content?.trim()) return;
  const article = readerArticle;
  const button = document.getElementById("reader-translate");
  const status = document.getElementById("reader-translation-status");
  const content = document.getElementById("reader-content");
  if (translatedArticle) {
    const chinese = button.dataset.view !== "chinese";
    content.innerHTML = articleContentTemplate(chinese ? translatedArticle : article);
    button.dataset.view = chinese ? "chinese" : "original";
    button.textContent = chinese ? "查看原文" : "查看译文";
    content.scrollTop = 0;
    return;
  }
  const controller = new AbortController(); translationController = controller;
  button.disabled = true;
  status.textContent = "正在翻译… 机器翻译，仅供参考。";
  try {
    const source = [article.title || "资讯阅读", ...article.content.trim().slice(0,8000).split(/\n\s*\n/).filter(Boolean)];
    const result = await translateArticleText(source, {signal:controller.signal, onProgress:(done,total) => {
      if (translationController === controller) status.textContent = `正在翻译 ${done}/${total} · 机器翻译，仅供参考`;
    }});
    if (translationController !== controller) return;
    translatedArticle = {...article, title:result[0], content:result.slice(1).join("\n\n")};
    content.innerHTML = articleContentTemplate(translatedArticle);
    content.scrollTop = 0;
    button.dataset.view = "chinese"; button.textContent = "查看原文";
    status.textContent = "机器翻译，仅供参考 · MyMemory 提供，可切换查看原文。";
  } catch (error) {
    if (translationController !== controller) return;
    status.textContent = "翻译失败，请重试（可能网络异常或免费额度限制）。原文仍可阅读。";
    button.textContent = "重试翻译";
  } finally {
    if (translationController === controller) { button.disabled = false; translationController = null; }
  }
}

function benchmarkReferenceTemplate(slug) {
  const board = state.snapshot.boards.find(item => item.slug === slug);
  const reference = state.snapshot.benchmarkReferences?.hle;
  if (!reference || !board || board.dimension !== "reasoning") return "";
  // The reference is one publisher-public example, not permission to mirror the dataset.
  const example = (Array.isArray(reference.examples) ? reference.examples : []).find(item => item?.modality === "text" && typeof item.question === "string");
  return `<details class="benchmark-reference inline-disclosure"><summary>HLE 测评说明与公开示例（无评分榜）</summary><div class="disclosure-body">
    <h2>${escapeHtml(reference.name || "HLE")} · ${escapeHtml(reference.publisher || "")}</h2>
    <p>${escapeHtml(reference.description || "")}</p>
    <p>此处仅保留 HLE 测评参考资料，不提供 HLE 模型评分榜；上方成绩属于当前所选推理榜，不是 HLE 成绩。题集版本日期不等于每个模型成绩发布日期；原版 HLE 与 HLE-Diamond、不同工具与推理配置不能直接混比。</p>
    <p>${sourceLink(reference.sourceUrl, "官方说明")} · ${sourceLink(reference.datasetUrl, "数据集访问条件")} · ${sourceLink(reference.paperUrl, "论文")}</p>
    <p class="warning">${escapeHtml(reference.licenseNotice || "仅引用官网公开示例，不提供完整题库。")}</p>
    ${reference.trainingWarning ? `<p class="training-warning">${escapeHtml(reference.trainingWarning)}</p>` : ""}
    ${reference.canary ? `<p class="muted">Benchmark canary：<code>${escapeHtml(reference.canary)}</code></p>` : ""}
    ${example ? `<article class="public-example"><h3>官网公开示例 · ${escapeHtml(example.category || "")}</h3><p>${escapeHtml(example.question)}</p><p class="muted">作者：${escapeHtml(example.author || "未提供")} · ${sourceLink(example.sourceUrl, "题目原始出处")}</p><p>${escapeHtml(example.note || "仅官网公开单题，不代表完整题集。")}</p><p class="muted">不提供答案或答题入口，不下载或镜像受限题库。</p></article>` : `<p>暂无获准公开的示例题。</p>`}
  </div></details>`;
}

// Pure helpers shared by the UI and dependency-free Node tests.
export const FAVORITES_KEY = "ai-rankboard.favorites.v1";
export function normalizeModelSearch(value) {
  return String(value || "").normalize("NFKC").toLowerCase().replace(/[\s_\p{Dash_Punctuation}]+/gu, "");
}
export function createModelQueryMatcher(query) {
  const raw = String(query || "").trim().toLowerCase();
  if (!raw) {
    const matcher = () => true;
    matcher.raw = "";
    matcher.normalized = "";
    return matcher;
  }
  const normalized = normalizeModelSearch(raw);
  const matcher = (...fields) => fields.some(value => {
    const text = String(value || "").toLowerCase();
    return text.includes(raw)
      || (normalized.length > 0 && normalizeModelSearch(value).includes(normalized));
  });
  matcher.raw = raw;
  matcher.normalized = normalized;
  return matcher;
}
export function matchesModelQuery(query, ...fields) {
  return createModelQueryMatcher(query)(...fields);
}
export function loadFavorites(storage) {
  try {
    const value = JSON.parse(storage?.getItem(FAVORITES_KEY) || "[]");
    return new Set(Array.isArray(value) ? value.filter(x => typeof x === "string" && x.length <= 300).slice(0, 500) : []);
  } catch { return new Set(); }
}
export function saveFavorites(storage, favorites) {
  try { storage.setItem(FAVORITES_KEY, JSON.stringify([...favorites])); return true; }
  catch { return false; }
}
export function toggleComparison(selected, slug) {
  if (selected.includes(slug)) return { selected: selected.filter(x => x !== slug), error: "" };
  if (selected.length >= 4) return { selected, error: "最多对比 4 个模型，请先移除一个。" };
  return { selected: [...selected, slug], error: "" };
}
export function safeUrl(value) {
  try { const url = new URL(value); return ["https:", "http:"].includes(url.protocol) ? url.href : ""; }
  catch { return ""; }
}

const MANIFEST_SCHEMA_VERSION = 1;
const SHA256_PATTERN = /^[a-f0-9]{64}$/i;
const MAX_SIGNED_INT64 = 9223372036854775807n;

export function isSha256(value) {
  return SHA256_PATTERN.test(String(value || "").trim());
}

export function safeSnapshotUrl(value, base = "https://raw.githubusercontent.com/") {
  try {
    const raw = String(value ?? "").trim();
    if (
      !raw
      || /^[/\\]{2}/.test(raw)
      || /[\\\u0000-\u0020\u007f]/.test(raw)
    ) return "";
    const baseUrl = new URL(String(base || ""));
    if (
      baseUrl.protocol !== "https:"
      || baseUrl.username
      || baseUrl.password
    ) return "";
    // URL treats "https:////host" and "https:\\host" as absolute authorities.
    // Require an explicit vulnerable-scheme spelling before URL resolution so
    // neither form can escape the manifest's origin.
    if (/^https?:/i.test(raw) && !/^https:\/\/[^/\\]/i.test(raw)) return "";
    const url = new URL(raw, baseUrl.href);
    if (
      url.protocol !== "https:"
      || url.username
      || url.password
      || url.origin !== baseUrl.origin
    ) return "";
    return url.href;
  } catch { return ""; }
}

export function snapshotSourcePriority(value, pageOrigin = "") {
  try {
    const origin = pageOrigin ? new URL(pageOrigin).origin : "";
    const url = new URL(String(value ?? ""), origin || "https://raw.githubusercontent.com/");
    if (origin && url.origin === origin) return 0;
    if (url.hostname === "raw.githubusercontent.com") return 1;
    if (url.hostname === "api.github.com") return 2;
    if (
      url.hostname === "cdn.jsdelivr.net"
      || url.hostname === "gh-proxy.com"
      || url.hostname === "ghfast.top"
    ) return 3;
    return 4;
  } catch {
    return 99;
  }
}

export function isAuthoritativeSnapshotUrl(value, pageOrigin = "") {
  return snapshotSourcePriority(value, pageOrigin) <= 2;
}

export function selectBestSnapshotManifest(candidates, pageOrigin = "") {
  const normalized = (Array.isArray(candidates) ? candidates : [])
    .filter(candidate => candidate && typeof candidate === "object")
    .map(candidate => ({
      ...candidate,
      priority: snapshotSourcePriority(candidate.url, pageOrigin),
    }))
    .filter(candidate => candidate.priority <= 2);
  if (!normalized.length) return null;
  return normalized
    .sort((left, right) => {
      const revision = compareSnapshotManifests(left.manifest, right.manifest);
      if (revision !== 0) return revision;
      return right.priority - left.priority;
    })
    .at(-1)?.manifest || null;
}

export function normalizeSnapshotRevision(value) {
  if (typeof value === "number") {
    if (!Number.isSafeInteger(value) || value < 1) return "";
    return String(value);
  }
  const text = String(value ?? "").trim();
  if (!/^\d+$/.test(text)) return "";
  const normalized = text.replace(/^0+(?=\d)/, "");
  try {
    const revision = BigInt(normalized);
    if (revision < 1n || revision > MAX_SIGNED_INT64) return "";
  } catch {
    return "";
  }
  return normalized;
}

function compareRevisions(left, right) {
  const normalizedA = normalizeSnapshotRevision(left);
  const normalizedB = normalizeSnapshotRevision(right);
  if (normalizedA && normalizedB) {
    try {
      const ai = BigInt(normalizedA);
      const bi = BigInt(normalizedB);
      return ai === bi ? 0 : ai > bi ? 1 : -1;
    } catch { /* fall through */ }
  }
  if (normalizedA) return 1;
  if (normalizedB) return -1;
  return 0;
}

export function compareSnapshotRevisions(left, right) {
  return compareRevisions(left, right);
}

export function normalizeSnapshotManifest(value, dataUrl = "") {
  if (!value || typeof value !== "object" || Array.isArray(value)) return null;
  if (value.schemaVersion !== MANIFEST_SCHEMA_VERSION) return null;
  const revision = normalizeSnapshotRevision(value.revision);
  const businessFingerprint = String(value.businessFingerprint ?? "").trim();
  const dataSha256 = String(value.dataSha256 || "").trim().toLowerCase();
  const generatedAt = String(value.generatedAt || "").trim();
  const publishedAt = String(value.publishedAt || generatedAt).trim();
  const declaredDataUrl = String(value.dataUrl || "").trim();
  let baseUrl = null;
  if (dataUrl) {
    try {
      baseUrl = new URL(String(dataUrl), globalThis.location?.href || "https://raw.githubusercontent.com/");
    } catch { return null; }
    if (baseUrl.protocol !== "https:" || baseUrl.username || baseUrl.password) return null;
  } else {
    try {
      baseUrl = /^https:\/\//i.test(declaredDataUrl)
        ? new URL(declaredDataUrl)
        : new URL("https://raw.githubusercontent.com/leaderboards.json");
    } catch { return null; }
  }
  if (baseUrl.protocol !== "https:" || baseUrl.username || baseUrl.password) return null;
  const resolvedDataUrl = safeSnapshotUrl(declaredDataUrl || "leaderboards.json", baseUrl.href);
  if (
    !revision
    || !generatedAt
    || !publishedAt
    || !Number.isFinite(Date.parse(generatedAt))
    || !Number.isFinite(Date.parse(publishedAt))
  ) return null;
  if (businessFingerprint && !/^[a-f0-9]{64}$/i.test(businessFingerprint)) return null;
  if (!isSha256(dataSha256) || !resolvedDataUrl) return null;
  return {
    ...value,
    schemaVersion: MANIFEST_SCHEMA_VERSION,
    revision,
    businessFingerprint: businessFingerprint.toLowerCase(),
    dataSha256,
    generatedAt,
    publishedAt,
    dataUrl: resolvedDataUrl,
  };
}

export function compareSnapshotManifests(left, right) {
  const a = normalizeSnapshotManifest(left);
  const b = normalizeSnapshotManifest(right);
  if (!a) return b ? -1 : 0;
  if (!b) return 1;
  const revisionDelta = compareRevisions(a.revision, b.revision);
  if (revisionDelta !== 0) return revisionDelta;
  return Date.parse(a.generatedAt) - Date.parse(b.generatedAt);
}

export function manifestMatchesSnapshot(manifest, snapshotSha256) {
  const normalized = normalizeSnapshotManifest(manifest);
  return !!normalized && snapshotSha256Matches(normalized.dataSha256, snapshotSha256);
}

export function snapshotSha256Matches(actual, expected) {
  const left = String(actual || "").trim().toLowerCase();
  const right = String(expected || "").trim().toLowerCase();
  return isSha256(left) && isSha256(right) && left === right;
}

export function cacheIntegrityMatches(cachedBytesSha256, metadataSha256, sourceSha256, manifest = null) {
  if (!snapshotSha256Matches(cachedBytesSha256, metadataSha256)) return false;
  if (!isSha256(sourceSha256)) return false;
  return manifest ? manifestMatchesSnapshot(manifest, sourceSha256) : true;
}

export function decodeGithubContentsJson(payload) {
  if (!payload || typeof payload !== "object" || Array.isArray(payload)) return payload;
  if (payload.encoding !== "base64" || typeof payload.content !== "string") return payload;
  try {
    const encoded = payload.content.replace(/\s+/g, "");
    if (!encoded || !/^[a-zA-Z0-9+/]*={0,2}$/.test(encoded) || typeof atob !== "function") return null;
    const bytes = Uint8Array.from(atob(encoded), character => character.charCodeAt(0));
    return JSON.parse(new TextDecoder().decode(bytes));
  } catch {
    return null;
  }
}

export function isSnapshotOlder(candidateRevision, currentRevision, candidateGeneratedAt, currentGeneratedAt) {
  const candidate = normalizeSnapshotRevision(candidateRevision);
  const current = normalizeSnapshotRevision(currentRevision);
  if (candidate && current) return compareRevisions(candidate, current) < 0;
  const candidateDate = Date.parse(candidateGeneratedAt || "");
  const currentDate = Date.parse(currentGeneratedAt || "");
  // An unversioned candidate cannot replace a valid revision-bearing cache.
  if (!candidate && current) return true;
  if (candidate && !current) {
    return Number.isFinite(candidateDate) && Number.isFinite(currentDate)
      && candidateDate < currentDate;
  }
  return Number.isFinite(candidateDate) && Number.isFinite(currentDate)
    && candidateDate < currentDate;
}

export function shouldRefreshOnResume(lastCheckedAt, now = Date.now(), minimumMinutes = 15) {
  const last = Number(lastCheckedAt);
  if (!Number.isFinite(last) || last <= 0) return true;
  // A clock rollback must not suppress refreshes until wall time catches up.
  if (now < last) return true;
  return now - last >= Math.max(Number(minimumMinutes) || 0, 0) * 60000;
}

const domestic = new Set("alibaba alibabaqwen alibabaath qwen 阿里 阿里巴巴 阿里百炼 通义千问 deepseek 深度求索 zai zhipu zhipuai 智谱 智谱ai 智谱清言 bytedance 字节跳动 火山引擎 豆包 火山引擎豆包 tencent 腾讯 腾讯混元 minimax 稀宇科技 moonshot moonshotai moonshotkimi kimi 月之暗面 stepfun 阶跃星辰 xiaomi 小米 baidu 百度 百度千帆 klingai kling 可灵 快手 kuaishou meituan 美团 antgroup 蚂蚁集团 蚂蚁 hidream 智象未来 01ai 零一万物 sensenova sensetime 商汤 modelbest 面壁智能 internlm internvl 上海人工智能实验室 shanghaiailaboratory huawei 华为 iflytek 科大讯飞".split(" "));
const international = new Set("openai anthropic google googledeepmind deepmind xai spacexai mistral mistralai meta metaai nvidia microsoft microsoftai amazon amazonwebservices aws ai2 allenai ibm cohere blackforestlabs perplexity perplexityai upstage recraft luma lumaai krea ideogram reve runway poolside inception inceptionai kandinsky pika genmo genmoai diffbot leonardoai stabilityai huggingface databricks reka rekaai".split(" "));
export function modelRegion(vendor) {
  const key = String(vendor || "").trim().toLowerCase().replace(/[\s._/\-]+/g, "");
  return domestic.has(key) ? "domestic" : international.has(key) ? "international" : "unknown";
}
export function boardStatus(board = {}, now = Date.now()) {
  const health = board.health || {};
  const success = health.lastSuccessAt || board.lastSuccessAt || board.last_success_at;
  const timestamp = success ? Date.parse(success) : NaN;
  const stale = health.stale === true || (Number.isFinite(timestamp) && now - timestamp > (health.staleAfterHours || 48) * 3600000);
  return { success, stale, missing: !Number.isFinite(timestamp), health };
}
export function comparableEntries(entriesByBoard, board, selected) {
  return selected.map(slug => ({ slug, entry: (entriesByBoard[board] || []).find(x => x.slug === slug) || null }));
}
export function metricExplanation(board = {}) {
  if (board.metric?.description) return board.metric.description;
  const type = board.scoreType || board.score_type;
  if (type === "arena_elo") return "Arena Elo / 偏好评分：由该榜盲测偏好估计，不是百分制；仅同榜、同评测条件下比较。";
  if (type === "livebench" || board.kind === "livebench") return "LiveBench：该分类任务的评测成绩；题集与 release 变化会影响分数，不同分类不能直接等同。";
  if (String(type).includes("swe") || String(board.slug).startsWith("swe")) return "SWE-bench：软件工程任务解决率，受任务子集、Agent 配置及评测条件影响。";
  if (type === "openrouter_usage") return "OpenRouter 周 token 使用量：官方近期 Top 10 模型的每周 token 处理量，反映该聚合平台的使用趋势；不代表模型能力、质量、市场份额或全球调用量。";
  return "来源定义的指标（" + (type || "未提供类型") + "）：仅用于本榜比较，非本应用计算的跨榜综合分。";
}

export function loadComparison(storage) {
  try { const value = JSON.parse(storage?.getItem("ai-rankboard.compare.v1") || "[]"); return Array.isArray(value) ? [...new Set(value.filter(x => typeof x === "string" && x.length <= 300))].slice(0,4) : []; } catch { return []; }
}
export function saveComparison(storage, selected) {
  try { storage.setItem("ai-rankboard.compare.v1", JSON.stringify(selected.slice(0,4))); return true; } catch { return false; }
}
export function historyComparable(previous, latest) {
  return !!previous?.evaluationVersion && previous.evaluationVersion === latest?.evaluationVersion;
}

// Reader is deliberately restricted to the article publisher, not arbitrary snapshot URLs.
export function articleUrl(value) {
  try {
    const url = new URL(String(value || ""), "https://artificialanalysis.ai");
    if (url.origin !== "https://artificialanalysis.ai" || !/^\/articles\/[a-zA-Z0-9][a-zA-Z0-9_-]*\/?$/.test(url.pathname)) return "";
    return url.origin + url.pathname;
  } catch { return ""; }
}

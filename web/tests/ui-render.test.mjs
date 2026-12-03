import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';
import * as core from '../ranking-core.mjs';
import * as presentation from '../detail-presentation.mjs';
import { hardwareFixture } from './hardware-fixture.mjs';
const source = fs.readFileSync(new URL('../app.js', import.meta.url), 'utf8').replace(/^import .*?;\r?\n/gm, '').replace('\ninit();', '\n/* test initialization disabled */');
function webContext({ fetch: fetchStub = globalThis.fetch, caches: cachesStub = undefined } = {}) {
  const element = { textContent:'', innerHTML:'', hidden:true, style:{}, querySelectorAll:()=>[], querySelector:()=>null };
  const context = vm.createContext({
    ...core,
    ...presentation,
    createTranslator:()=>async()=>[],
    URL,
    Response,
    TextEncoder,
    TextDecoder,
    AbortController,
    crypto: globalThis.crypto,
    fetch: fetchStub,
    caches: cachesStub,
    console,
    Intl,
    Date,
    setTimeout,
    clearTimeout,
    document:{getElementById:()=>element,querySelectorAll:()=>[],querySelector:()=>null},
    window:{},
    location:{hash:'#/',href:'https://rankboard.test/'},
    Set,
    Map,
  });
  return context;
}
function ui(snapshot) {
  const element = { textContent:'', innerHTML:'', hidden:true, style:{}, querySelectorAll:()=>[], querySelector:()=>null };
  const context = vm.createContext({ ...core, ...presentation, createTranslator:()=>async()=>[], URL, console, Intl, Date, document:{getElementById:()=>element,querySelectorAll:()=>[],querySelector:()=>null}, window:{}, location:{hash:'#/'}, Set, Map });
  vm.runInContext(source, context);
  context.fixture = snapshot;
  vm.runInContext('state.snapshot = normalizeSnapshot(fixture); state.loading = false;', context);
  return expression => vm.runInContext(expression, context);
}
const old = { schemaVersion:3, generatedAt:'2026-10-19T00:00:00Z', boards:[{slug:'overall', name:'综合',dimension:'overall',score_type:'aa_index',url:'https://example.com',last_success_at:'2026-10-18T00:00:00Z'},{slug:'arena-code',name:'Arena',dimension:'coding',score_type:'arena_elo'}], entriesByBoard:{overall:[{slug:'a',display_name:'A',vendor:'OpenAI',score:55,rank:1,price_in:1,price_out:2}], 'arena-code':[{slug:'a',display_name:'A',score:1400,rank:1}]},models:{} };
test('old schema3 renders leaderboard comparison selection and missing history without exceptions', () => {
  const run=ui(old);
  assert.match(run('leaderboardTemplate()'), /快照生成时间/);
  assert.equal(run('historyTemplate("overall")'), '');
  const home = run('leaderboardTemplate()');
  assert.doesNotMatch(home, /class="trust-note"/);
  assert.match(home, /data-board-tab="analysis"/);
  assert.match(home, /data-board-panel="analysis"/);
  assert.match(home, /id="table-body"/);
  assert.ok(home.indexOf('data-board-panel="ranking"') < home.indexOf('data-board-panel="analysis"'));
  assert.match(run('selectTemplate()'), /Arena/);
  run('state.comparison = ["a", "missing"]');
  assert.match(run('comparisonTemplate()'), /本榜未收录/);
  assert.match(run('detailTemplate(modelDetail("a"))'), /主要榜单成绩/);
});
test('optional health anomalies and versioned history are escaped and shown independently', () => {
  const data=structuredClone(old);
  data.boards[0].health={latestAttemptAt:'2026-10-19T01:00:00Z',latestAttemptStatus:'error',error:'<script>bad</script>',anomalies:[{message:'<img src=x>'}]};
  data.boards[0].evaluation={version:'v2',upstreamUpdatedAt:null};
  data.historyByBoard={overall:[{fetchedAt:'2026-10-17T00:00:00Z',evaluationVersion:'v2',entries:[{slug:'a',rank:2,score:50}]},{fetchedAt:'2026-10-18T00:00:00Z',evaluationVersion:'v2',entries:[{slug:'a',rank:1,score:55}]}]};
  const run=ui(data);
  const info=run('boardInfo("overall")');
  assert.match(info, /&lt;script&gt;/); assert.doesNotMatch(info, /<script>/);
  assert.match(info, /v2 \/ 未提供/);
  assert.match(run('historyTemplate("overall")'), /50 → 55/);
  run('state.snapshot.historyByBoard.overall[1].evaluationVersion = "v3"');
  assert.match(run('historyTemplate("overall")'), /不推断/);
});
test('combined filters and favorites use current board before sorting', () => {
  const data = structuredClone(old);
  data.entriesByBoard.overall.push({slug:'b', display_name:'Beta', vendor:'DeepSeek',license:'MIT',score:50,rank:2}, {slug:'c',display_name:'Gamma',vendor:'Unknown',license:'MIT',score:60,rank:3});
  const run = ui(data);
  run('state.region="domestic"; state.license="MIT"; state.query="beta"; favorites.add("b"); state.favoritesOnly=true; state.sort="score";');
  assert.equal(run('filteredEntries().length'), 1);
  assert.equal(run('filteredEntries()[0].slug'), 'b');
  run('state.query="no-match"');
  assert.match(run('leaderboardTemplate()'), /没有符合条件/);
  run('state.query=""; state.region="unknown"; state.favoritesOnly=false');
  assert.equal(run('filteredEntries()[0].slug'), 'c');
});
test('GPT6.2 search finds each exact GPT-6.2 configuration with original rank', () => {
  const data = structuredClone(old);
  data.entriesByBoard.overall = [
    {slug:'astra-max', display_name:'GPT-6.2 Astra (max)', rank:3, score:96.1},
    {slug:'sol-max', display_name:'GPT-6.2 Sol (max)', rank:13, score:88.7},
    {slug:'other', display_name:'GPT-6.1', rank:20, score:80},
  ];
  const run = ui(data);
  run('state.query="GPT6.2"');
  assert.equal(run('filteredEntries().map(x => x.rank).join(",")'), '3,13');
  run('state.query="GPT6.2 Sol"');
  assert.equal(run('filteredEntries()[0].slug'), 'sol-max');
});
test('Aider and EvalPlus coding boards appear without a hardcoded source allowlist', () => {
  const data = structuredClone(old);
  for (const [slug, source, scoreType] of [['aider-polyglot','Aider','aider_polyglot'], ['evalplus-humaneval-plus','EvalPlus','evalplus']]) {
    data.boards.push({slug, name:source + ' coding',dimension:'coding',score_type:scoreType,source:{id:source.toLowerCase(),name:source,url:'https://example.com/'+slug}, metric:{description:source+' success rate'}});
    data.entriesByBoard[slug] = [{slug:'model-'+slug,display_name:source+' model',score:91,rank:1}];
  }
  const run = ui(data);
  run('state.dimension="coding"; state.board="aider-polyglot"');
  const html = run('leaderboardTemplate()');
  assert.match(html, /data-board="evalplus-humaneval-plus"/);
  assert.match(html, /Aider model/);
  assert.match(run('boardInfo("evalplus-humaneval-plus")'), /EvalPlus success rate/);
  assert.match(run('comparisonTemplate()'), /Aider coding/);
});

test('source filter keeps all source choices available and builds indexes for schema3 snapshots', () => {
  const data = structuredClone(old);
  data.sources = [{id:'arena',name:'Arena Source'}, {id:'other',name:'Other Source'}];
  data.boards[0].source_id = 'arena';
  data.boards[1].source_id = 'other';
  data.boards[1].source = {id:'other',name:'Other Source'};
  data.boards.push({slug:'arena-code-extra',name:'Arena Extra',dimension:'coding',source_id:'arena',score_type:'arena_elo'});
  data.entriesByBoard['arena-code-extra'] = [{slug:'b',display_name:'B',score:60,rank:1}];
  const run = ui(data);
  assert.equal(run('state.snapshot.entriesByModel.a.length'), 2);
  assert.equal(run('state.snapshot.boardBySlug.overall.slug'), 'overall');
  assert.equal(run('state.snapshot.scoreRanges.overall.min'), 55);
  run('state.dimension="coding"; state.sourceId="other"');
  const html = run('leaderboardTemplate()');
  assert.match(html, /value="arena"/);
  assert.match(html, /value="other" selected/);
  assert.equal(run('boardsForDimension("coding").map(board=>board.slug).join(",")'), 'arena-code');
});

test('discovery workbench exposes boards, tabs, unique model count and navigation metadata', () => {
  const data = structuredClone(old);
  data.models = {
    a: { slug: 'a', display_name: 'A', vendor: 'OpenAI' },
    catalog: { slug: 'catalog', display_name: 'Catalog only', vendor: 'OpenAI' },
  };
  data.entriesByBoard.overall.push({ slug: 'b', display_name: 'B', vendor: 'DeepSeek', score: 50, rank: 2 });
  const run = ui(data);
  assert.match(run('leaderboardTemplate()'), /data-board="overall"/);
  run('state.dimension="coding"; state.board="arena-code";');
  const html = run('leaderboardTemplate()');
  assert.equal(run('uniqueSnapshotModelCount()'), 3);
  assert.match(html, /data-board="arena-code"/);
  for (const tab of ['ranking', 'context', 'history', 'analysis']) {
    assert.match(html, new RegExp(`data-board-tab="${tab}"`));
    assert.match(html, new RegExp(`data-board-panel="${tab}"`));
  }
  assert.match(html, /data-board-tab-shortcut="context"/);
  assert.match(html, /data-filter-toggle/);
  assert.match(html, /data-favorites-toggle/);
  assert.match(run('modelActions("a")'), /data-compare="a"/);
});

test('board display is source-first and keeps its own metric context', () => {
  const data = structuredClone(old);
  data.boards[0].source_id = 'aider';
  data.boards[0].source = { id: 'aider', name: 'Aider' };
  data.boards[0].metric = { name: 'Aider pass@2', description: 'Polyglot 双轮通过率。', unit: '%' };
  data.boards[0].evaluation = { version: 'Aider 2026.11' };
  data.boards[0].health = { latestAttemptStatus: 'error', lastSuccessAt: '2026-11-08T00:00:00Z', stale: true, staleAfterHours: 48 };
  data.entriesByBoard.overall[0].score_ci = 1.5;
  const run = ui(data);
  const html = run('leaderboardTemplate()');
  assert.match(html, /class="[^"]*\bboard-context\b[^"]*"/);
  assert.match(html, /当前榜单/);
  assert.match(html, /Polyglot 双轮通过率/);
  assert.match(html, /Aider 2026\.11/);
  assert.match(html, /缓存可能过期/);
  assert.match(html, /最近抓取失败/);
  assert.match(html, /status-badge-failed/);
  assert.match(html, /指标口径/);
  assert.match(html, /本榜成绩（%）/);
  assert.match(html, /1\.5 %/);
  assert.doesNotMatch(html, /综合榜平均分/);
  assert.match(html, /当前榜平均成绩/);
});

test('incomplete price and unknown currency do not become free or CNY', () => {
  const run = ui(old);
  assert.equal(run('blendedPrice({priceIn:1})'), null);
  assert.equal(run('blendedPrice({priceIn:0,priceOut:0,currency:"CNY"})'), 0);
  assert.equal(run('blendedPrice({priceIn:1,priceOut:1,currency:"EUR"})'), null);
  assert.ok(Math.abs(run('blendedPrice({priceIn:1,priceOut:1,currency:"USD"})') - 7.2) < 0.0001);
});

test('provenance defaults closed with visible failure badges and generic source names', () => {
  const data = structuredClone(old);
  data.sources = [{id:'new-source', name:'New Public Benchmark',url:'https://example.com/new'}];
  data.boards[0].source_id = 'new-source';
  data.boards[0].health = {latestAttemptStatus:'error', error:'bad'};
  const run = ui(data), info = run('boardInfo("overall")');
  assert.match(info, /^<details class="board-info"/);
  assert.doesNotMatch(info.split('<summary>')[0], /\bopen\b/);
  const summary = info.split('</summary>')[0];
  assert.match(summary, /New Public Benchmark/);
  assert.match(summary, /抓取失败/);
  assert.doesNotMatch(summary, /快照生成时间|跨榜分数/);
  assert.match(info, /https:\/\/example.com/);
});

test('industry articles render as reader buttons rather than outbound navigation', () => {
  const data = structuredClone(old);
  data.news = {articles:[{title:'Article <test>',url:'/articles/test-news',published_at:'2026-10-19'},{title:'Unsafe',url:'javascript:alert(1)'}]};
  const run = ui(data), html = run('trendsTemplate()');
  assert.match(html, /<button class="news-item"/);
  assert.match(html, /data-article="https:\/\/artificialanalysis.ai\/articles\/test-news"/);
  assert.match(html, /Article &lt;test&gt;/);
  assert.match(html, /原文地址不可用/);
  assert.doesNotMatch(html, /href="https:\/\/modelsage.cn/);
});

test('native reader escapes snapshot paragraphs and supports missing content', () => {
  const run = ui(old);
  const html = run('articleContentTemplate({title:"Unsafe <title>", published_at:"2026-10-19", content:"First paragraph.\\n\\n<script>evil()</script>\\n\\nThird paragraph."})');
  assert.match(html, /Unsafe &lt;title&gt;/);
  assert.match(html, /&lt;script&gt;evil\(\)&lt;\/script&gt;/);
  assert.match(html, /2026-10-19/);
  assert.doesNotMatch(html, /<script>|<iframe/);
  assert.equal((html.match(/<p>/g) || []).length, 3);
  assert.match(run('articleContentTemplate({content:null})'), /正文未获取/);
  assert.match(run('articleContentTemplate({content:"   "})'), /正文未获取/);
  assert.match(run('articleContentTemplate({content:{bad:true}})'), /正文未获取/);
});

test('HLE reference stays closed, limited to one public text example with no answer', () => {
  const data = structuredClone(old);
  data.boards.push({slug:'livebench-reasoning',name:'LiveBench reasoning',dimension:'reasoning',kind:'livebench',score_type:'livebench',release:'LiveBench release'});
  data.benchmarkReferences = {hle:{name:'HLE',publisher:'CAIS',description:'Original vs Diamond',trainingWarning:'NO TRAINING',canary:'test-canary',licenseNotice:'Do not redistribute',examples:[{modality:'text',category:'Ecology',question:'Public <question>',author:'Author',sourceUrl:'https://lastexam.ai',answer:'DO-NOT-SHOW'}, {modality:'text',question:'SECOND-DO-NOT-SHOW'}]}};
  const run = ui(data), html = run('benchmarkReferenceTemplate("livebench-reasoning")');
  assert.match(html, /^<details class=/); assert.doesNotMatch(html.split('<summary>')[0], /open/);
  assert.match(html, /Public &lt;question&gt;/); assert.match(html, /NO TRAINING/); assert.match(html, /test-canary/);
  assert.match(html, /题集版本日期不等于/); assert.match(html, /Do not redistribute/);
  assert.doesNotMatch(html, /DO-NOT-SHOW/);
  assert.equal(run('benchmarkReferenceTemplate("overall")'), '');
  run('state.snapshot.benchmarkReferences = undefined');
  assert.equal(run('benchmarkReferenceTemplate("livebench-reasoning")'), '');
});

test('reasoning uses neutral snapshot order without HLE scoring navigation', () => {
  const data = structuredClone(old);
  data.boards.push({slug:'livebench-reasoning',dimension:'reasoning',name:'LiveBench reasoning'}, {slug:'other-reasoning',dimension:'reasoning',name:'Other'});
  const run = ui(data);
  assert.equal(run('DIMENSIONS[2].slug'), 'reasoning');
  assert.equal(run('DIMENSIONS[2].name'), '推理');
  assert.equal(run('boardsForDimension("reasoning").map(x=>x.slug).join(",")'), 'livebench-reasoning,other-reasoning');
  run('state.dimension="reasoning"; state.board="overall"; leaderboardTemplate()');
  assert.equal(run('state.board'),'livebench-reasoning');
});

test('OpenRouter is only in trends and leaves home board, filters and radar untouched', () => {
  const data = structuredClone(old);
  data.boards.push({
    slug: 'openrouter-weekly-usage',
    name: 'OpenRouter 近期使用趋势',
    dimension: 'usage',
    score_type: 'openrouter_usage',
    source_id: 'openrouter',
    source: { id: 'openrouter', name: 'OpenRouter', url: 'https://openrouter.ai/rankings' },
    metric: {
      name: 'OpenRouter 周 token 使用量',
      description: '聚合平台周 token 使用趋势，不代表能力或市场份额。',
      unit: '万亿 tokens/周',
    },
    evaluation: { version: null, upstreamUpdatedAt: '2026-10-18' },
    health: { lastSuccessAt: '2026-10-19T00:00:00Z', latestAttemptStatus: 'ok' },
  });
  data.sources = [{ id: 'openrouter', name: 'OpenRouter', url: 'https://openrouter.ai/rankings' }];
  data.entriesByBoard['openrouter-weekly-usage'] = [
    { slug: 'alpha', display_name: 'Alpha Long Model Name', vendor: 'Author A', score: 62.1, rank: 1, weekly_change: '+17%' },
    { slug: 'beta', display_name: 'Beta', vendor: 'Author B', score: 46.6, rank: 2, weekly_change: 'new' },
  ];
  const run = ui(data);
  assert.equal(run('DIMENSIONS.some(x => x.slug === "usage")'), false);
  assert.doesNotMatch(run('leaderboardTemplate()'), /data-dimension="usage"|usage-board-panel/);
  run('state.query="home query"');
  const html = run('trendsTemplate()');
  assert.equal(run('state.board'), 'overall');
  assert.equal(run('state.query'), 'home query');
  assert.match(html, /OpenRouter 近期使用趋势/);
  assert.match(html, /万亿 tokens\/周/);
  assert.match(html, /2026-10-18（\d+ 天前）/);
  assert.match(html, /Alpha Long Model Name/);
  assert.match(html, /\+17%/);
  assert.doesNotMatch(run('usageBoardTemplate()'), /混合价|上下文|模型发布|能力雷达|selection-toolbar|data-dimension/);
  assert.doesNotMatch(run('detailTemplate(modelDetail("alpha"))'), /class="detail-radar"/);
  assert.match(run('detailTemplate(modelDetail("alpha"))'), /使用趋势|OpenRouter|万亿 tokens\/周/);
  assert.equal(
    run('selectRadarScores([{dimension:"usage",boardSlug:"openrouter-weekly-usage",score:62.1,scoreMin:3.67,scoreMax:62.1}]).length'),
    0,
  );
});

test('source guide explains each requested ranking perspective and exposes task shortcuts', () => {
  const data = structuredClone(old);
  data.boards.push(
    { slug: 'arena-text', name: 'Arena 写作盲测', dimension: 'writing', source_id: 'modelsage' },
    { slug: 'livebench-v2-overall', name: 'LiveBench 2.0 综合', dimension: 'overall', source_id: 'livebench', kind: 'livebench_v2' },
    { slug: 'livebench-v2-reasoning', name: 'LiveBench 2.0 推理', dimension: 'reasoning', source_id: 'livebench', kind: 'livebench_v2' },
    { slug: 'value', name: '性价比', dimension: 'value', source_id: 'modelsage' },
    { slug: 'openrouter-weekly-usage', name: 'OpenRouter 近期使用趋势', dimension: 'usage', source_id: 'openrouter' },
    { slug: 'evalplus-humaneval-plus', name: 'EvalPlus HumanEval+', dimension: 'coding', source_id: 'evalplus' },
  );
  data.entriesByBoard['arena-text'] = [{ slug: 'a', display_name: 'A', score: 1400, rank: 1 }];
  data.entriesByBoard['livebench-v2-overall'] = [{ slug: 'a', display_name: 'A', score: 82, rank: 1 }];
  data.entriesByBoard['livebench-v2-reasoning'] = [{ slug: 'a', display_name: 'A', score: 80, rank: 1 }];
  data.entriesByBoard.value = [{ slug: 'a', display_name: 'A', score: 70, rank: 1 }];
  data.entriesByBoard['openrouter-weekly-usage'] = [{ slug: 'a', display_name: 'A', score: 10, rank: 1 }];
  data.entriesByBoard['evalplus-humaneval-plus'] = [{ slug: 'a', display_name: 'A', score: 90, rank: 1 }];
  const run = ui(data);
  const html = run('sourcesTemplate()');
  for (const label of ['ModelSage', 'Arena', 'Artificial Analysis', 'LiveBench', 'BenchLM', 'BenchLeader', 'OpenRouter']) {
    assert.match(html, new RegExp(label.replace(/[.]/g, '\\.'), 'u'));
  }
  assert.match(html, /别把不同尺子压成一个总分/);
  assert.match(html, /8 个评价视角/);
  assert.match(html, /按任务找榜单/);
  assert.match(html, /data-guide-board="livebench-v2-reasoning"/);
  assert.match(html, /data-guide-trends="true"/);
  assert.match(html, /不产生跨榜总分/);
  assert.equal(run('guideBoardFor(SOURCE_GUIDE.find(x => x.id === "arena")).slug'), 'arena-text');
  assert.equal(run('guideBoardFor(SOURCE_GUIDE.find(x => x.id === "livebench")).slug'), 'livebench-v2-overall');
});

test('failed OpenRouter fetch is called out with the retained success time', () => {
  const data = structuredClone(old);
  data.boards.push({
    slug: 'openrouter-weekly-usage',
    name: 'OpenRouter 近期使用趋势',
    dimension: 'usage',
    score_type: 'openrouter_usage',
    source_id: 'openrouter',
    source: { id: 'openrouter', name: 'OpenRouter', url: 'https://openrouter.ai/rankings' },
    metric: { unit: '万亿 tokens/周' },
    evaluation: { upstreamUpdatedAt: '2026-11-18' },
    last_success_at: '2026-11-19T22:20:54+08:00',
    health: {
      lastSuccessAt: '2026-11-19T22:20:54+08:00',
      latestAttemptStatus: 'error',
      error: '抓取失败',
      stale: true,
    },
  });
  data.entriesByBoard['openrouter-weekly-usage'] = [];
  const html = ui(data)('usageBoardTemplate()');
  assert.match(html, /最近一次抓取失败/);
  assert.match(html, /2026-11-19/);
  assert.match(html, /当前仍展示.*成功数据/);
});

test('dimension boards use neutral deterministic order regardless of snapshot source order', () => {
  const data = structuredClone(old);
  data.boards.push(
    {slug:'zeta-first',name:'Zeta',dimension:'speed',source_id:'z-source'},
    {slug:'beta-second',name:'Alpha',dimension:'speed',source_id:'a-source'},
    {slug:'alpha-third',name:'Alpha',dimension:'speed',source_id:'z-source'},
  );
  const run = ui(data);
  assert.equal(
    run('boardsForDimension("speed").map(board=>board.slug).join(",")'),
    'alpha-third,beta-second,zeta-first',
  );
  run('state.sourceId="z-source"');
  assert.equal(
    run('boardsForDimension("speed").map(board=>board.slug).join(",")'),
    'alpha-third,zeta-first',
  );
});
test('current LiveBench 2.0 precedes old releases and its matrix does not mix 1.0', () => {
  const data = structuredClone(old);
  for (const [slug, name, dimension, historical, kind] of [
    ['livebench-overall','LiveBench 1.0 历史 综合','overall',true,'livebench'],
    ['livebench-v2-overall','LiveBench 2.0 综合','overall',false,'livebench_v2'],
    ['livebench-v2-coding','LiveBench 2.0 代码','coding',false,'livebench_v2'],
  ]) {
    data.boards.push({slug, name, dimension, historical, kind, release:'v2 release'});
    data.entriesByBoard[slug]=[{slug:'astra',display_name:'GPT-6.2 Astra [LiveBench 2.0]',rank:2,score:84.87}];
  }
  const run = ui(data);
  assert.ok(run('boardsForDimension("overall").findIndex(x=>x.slug==="livebench-v2-overall") < boardsForDimension("overall").findIndex(x=>x.slug==="livebench-overall")'));
  assert.match(run('livebenchMatrix()'), /LiveBench/);
  assert.doesNotMatch(run('livebenchMatrix()'), /data-board="livebench-overall"/);
});

test('detail supports catalog-only peers and exact pricing provenance without best-rank summary', () => {
 const data=structuredClone(old);
 data.models={catalog:{slug:'catalog',display_name:'Catalog model',vendor:'OpenAI',context_window:'128K',source_url:'https://example.com/catalog-specs'}};
 data.entriesByBoard.overall[0].currency='USD';data.entriesByBoard.overall[0].fetched_at='2026-10-19T00:00:00Z';data.entriesByBoard.overall[0].source_url='https://example.com/exact-price';
 const run=ui(data);
 assert.equal(run('findModel("catalog")'),true);
 assert.equal(run('modelDetail("catalog").scores.length'),0);
 const catalog=run('detailTemplate(modelDetail("catalog"))');assert.match(catalog,/暂无榜单成绩/);assert.match(catalog,/128K/);assert.match(catalog,/https:\/\/example.com\/catalog-specs/);
 const html=run('detailTemplate(modelDetail("a"))');
 assert.match(html,/data-related-model="catalog"/);assert.match(html,/https:\/\/example.com\/exact-price/);
 assert.match(html,/2026/);assert.match(html,/1400 Elo/);
 assert.doesNotMatch(html,/综合名次|最佳/);
 assert.ok(html.indexOf('class="detail-primary"')<html.indexOf('class="detail-pricing"'));
 assert.match(html,/<details class="detail-results"><summary>全部榜单成绩/);
 assert.doesNotMatch(html,/<details class="detail-results" open/);
 assert.doesNotMatch(html,/class="detail-radar"/);
});
test('detail invalid rank and absent metadata are not represented as zero or undefined',()=>{
 const data=structuredClone(old);data.entriesByBoard.overall[0].rank=0;data.entriesByBoard.overall[0].score=null;
 const run=ui(data),html=run('detailTemplate(modelDetail("a"))');assert.match(html,/名次未获取/);assert.match(html,/成绩未获取/);assert.match(html,/未获取/);assert.doesNotMatch(html,/#0|undefined/);
});

function hardwareSnapshot() {
  const data = structuredClone(old);
  data.hardware = hardwareFixture();
  data.hardware.upcomingSignals = {
    version: 1,
    generatedAt: "2026-11-28T12:00:00Z",
    observedAt: "2026-11-28T11:00:00Z",
    status: "degraded",
    signals: [
      {
        id: "signal-rumor",
        sourceId: "gsmarena",
        sourceName: "GSMArena",
        sourceUrl: "https://www.gsmarena.com/",
        sourceKind: "news_media",
        sourceTier: "S2",
        title: "Galaxy S27 Ultra tipped <script>bad</script>",
        url: "https://www.gsmarena.com/galaxy-s27-rumor.php",
        publishedAt: "2026-11-28T00:21:02+00:00",
        fetchedAt: "2026-11-28T12:00:00Z",
        evidenceLevel: "rumor",
        brand: "Samsung",
        productHint: "Galaxy S27 Ultra",
        category: "phone",
        expectedWindow: null,
        expiresAt: "2026-12-12T00:21:02+00:00",
        freshness: "new",
      },
      {
        id: "signal-official",
        sourceId: "apple-newsroom",
        sourceName: "Apple Newsroom",
        sourceUrl: "https://www.apple.com/newsroom/",
        sourceKind: "manufacturer_newsroom",
        sourceTier: "S0",
        title: "Apple announces iPhone 18",
        url: "https://www.apple.com/newsroom/2026/11/iphone-18/",
        publishedAt: "2026-11-27T10:00:00+00:00",
        fetchedAt: "2026-11-28T12:00:00Z",
        evidenceLevel: "announced",
        brand: "Apple",
        productHint: "iPhone 18",
        category: "phone",
        expectedWindow: "September 2026",
        expiresAt: "2027-01-11T10:00:00+00:00",
        freshness: "recent",
      },
      {
        id: "unsafe",
        sourceId: "bad",
        title: "Unsafe",
        url: "javascript:alert(1)",
        evidenceLevel: "rumor",
      },
    ],
    sources: [
      {
        id: "gsmarena",
        name: "GSMArena",
        url: "https://www.gsmarena.com/",
        feedUrl: "https://www.gsmarena.com/rss-news-reviews.php3",
        kind: "news_media",
        tier: "S2",
        status: "ok",
        checkedAt: "2026-11-28T12:00:00Z",
        lastSuccessAt: "2026-11-28T12:00:00Z",
        itemCount: 3,
        error: null,
      },
      {
        id: "9to5mac",
        name: "9to5Mac",
        url: "https://9to5mac.com/",
        feedUrl: "https://9to5mac.com/feed/",
        kind: "news_media",
        tier: "S2",
        status: "error",
        checkedAt: "2026-11-28T12:00:00Z",
        lastSuccessAt: "2026-11-27T12:00:00Z",
        itemCount: 0,
        error: "来源响应超时",
      },
    ],
    policy: {
      specsFromSignals: false,
      releaseDatesInferred: false,
    },
  };
  return data;
}

test('device directory renders all phones, chips and third-party entries with safe retail links', () => {
  const data = hardwareSnapshot();
  data.hardware.reviews = [];
  data.hardware.reviewsByProduct = {};
  const run = ui(data);
  const html = run('devicesTemplate()');
  assert.match(html, /移动设备情报台/);
  assert.match(html, /8<\/strong> 台手机/);
  assert.match(html, /3<\/strong> 颗芯片/);
  assert.match(html, /data-device-section="phones"/);
  assert.match(html, /data-device-section="chips"/);
  assert.match(html, /data-device-section="upcoming"/);
  assert.match(html, /data-device-section="reviews"/);
  assert.equal((html.match(/class="hardware-link" href="https:\/\/search\.jd\.com/g) || []).length, 8);
  assert.equal((html.match(/class="hardware-link" href="https:\/\/s\.taobao\.com/g) || []).length, 8);
  assert.doesNotMatch(html, /¥0|undefined|NaN/);

  const reviews = run('hardwareReviewTemplate(fixture.hardware)');
  assert.match(reviews, /安兔兔排行榜/);
  assert.match(reviews, /DXOMARK/);
  assert.match(reviews, /SOCPK 芯片资料/);
  assert.match(reviews, /极客湾/);
  assert.equal((reviews.match(/打开原页/g) || []).length, 4);
});

test('upcoming radar distinguishes evidence, attribution and missing launch windows', () => {
  const run = ui(hardwareSnapshot());
  run('state.deviceSection = "upcoming"');
  const html = run('devicesTemplate()');
  assert.match(html, /新品雷达/);
  assert.match(html, /部分来源降级/);
  assert.match(html, /传闻/);
  assert.match(html, /官方已官宣/);
  assert.match(html, /官方未公布/);
  assert.match(html, /September 2026/);
  assert.match(html, /GSMArena/);
  assert.match(html, /来源响应超时/);
  assert.match(html, /&lt;script&gt;bad&lt;\/script&gt;/);
  assert.doesNotMatch(html, /javascript:|<script>bad<\/script>|undefined|NaN/);
  assert.equal((html.match(/class="upcoming-signal-card/g) || []).length, 2);
});

test('upcoming radar has an honest empty state and keeps older snapshots compatible', () => {
  const data = hardwareSnapshot();
  data.hardware.upcomingSignals = {
    version: 1,
    status: "stale",
    signals: [],
    sources: [{ id: "source", name: "Source", url: "https://example.com/", status: "error", error: "暂不可用" }],
    policy: {},
  };
  const run = ui(data);
  run('state.deviceSection = "upcoming"');
  const html = run('devicesTemplate()');
  assert.match(html, /没有通过时效与型号校验的在途线索/);
  assert.match(html, /显示缓存线索/);
  assert.match(html, /官方参数不会用新闻补齐/);
  assert.doesNotMatch(html, /undefined|NaN/);

  const older = ui(structuredClone(old));
  older('state.deviceSection = "upcoming"');
  assert.match(older('devicesTemplate()'), /设备资料暂未提供/);
});

test('phone battery cell falls back to official battery life when capacity is not disclosed', () => {
  const data = hardwareSnapshot();
  const run = ui(data);
  const phones = run('phoneCatalogTemplate(fixture.hardware)');
  assert.match(phones, /视频续航 31 小时/);
});

test('device directory uses source fallbacks and escapes untrusted hardware values', () => {
  const data = hardwareSnapshot();
  data.hardware.reviews = [
    null,
    "bad",
    { id: "xss", source_id: "geekerwan", title: "<img src=x>", url: "javascript:alert(1)" },
    { id: "http", source_id: "socpk", title: "HTTP", url: "http://www.socpk.com/" },
    { id: "safe", source_id: "dxomark", title: "<b>safe</b>", url: "https://www.dxomark.com/smartphones/", observed_at: "2026-11-28" },
  ];
  data.hardware.reviewsByProduct = { "iphone-17-pro": "not-an-array", "xiaomi-17": [{ title: "orphan", url: "https://www.geekerwan.com/" }] };
  data.hardware.products[0].brand = "<script>bad</script>";
  data.hardware.resolvedSpecsByProduct["iphone-17-pro"].weight.value = "<img src=x>";
  const run = ui(data);
  const phones = run('phoneCatalogTemplate(fixture.hardware)');
  assert.match(phones, /&lt;script&gt;bad&lt;\/script&gt;/);
  assert.match(phones, /&lt;img src=x&gt;/);
  assert.doesNotMatch(phones, /<script>bad|<img src=x>/);
  const reviews = run('hardwareReviewTemplate(fixture.hardware)');
  assert.match(reviews, /&lt;b&gt;safe&lt;\/b&gt;/);
  assert.match(reviews, /极客湾/);
  assert.match(reviews, /DXOMARK/);
  assert.doesNotMatch(reviews, /javascript:|http:\/\/www\.socpk\.com/);
});

test('device directory shows conflicts without exposing an unapproved primary value', () => {
  const data = hardwareSnapshot();
  data.hardware.resolvedSpecsByProduct["iphone-17-pro"].weight = {
    field_key: "weight",
    label: "重量",
    value: null,
    unit: null,
    status: "conflicted",
    claims: [
      { value: 204, unit: "克", source_id: "apple", source_url: "https://support.apple.com/zh-cn/125090" },
      { value: 205, unit: "克", source_id: "honor", source_url: "https://www.honor.com/cn/phones/honor-magic8-pro/spec/" },
    ],
  };
  const run = ui(data);
  assert.equal(run('hardwareSpecText({status:"conflicted",value:null})'), "冲突，主值暂不采用");
  const details = run('hardwareSpecDetails(fixture.hardware.resolvedSpecsByProduct["iphone-17-pro"], fixture.hardware.products[0])');
  assert.match(details, /冲突，主值暂不采用/);
  assert.match(details, /204 克/);
  assert.match(details, /205 克/);
  assert.match(details, /support\.apple\.com/);
  assert.match(details, /honor\.com/);
});

test('device directory shows empty state when an older snapshot has no hardware catalog', () => {
  const run = ui(structuredClone(old));
  const html = run('devicesTemplate()');
  assert.match(html, /设备资料暂未提供/);
  assert.match(html, /不根据旧榜单推断手机规格/);
  assert.doesNotMatch(html, /¥0|undefined|NaN/);
});

test('manifest snapshot download rejects valid lower revisions and keeps the cached snapshot', async () => {
  const cachedSnapshot = {
    schemaVersion: 3,
    revision: 2,
    generatedAt: '2026-11-28T12:00:00Z',
    businessFingerprint: 'd'.repeat(64),
    entriesByBoard: { overall: [] },
    models: {},
    boards: [],
  };
  const oldPayload = {
    schemaVersion: 3,
    revision: 1,
    generatedAt: '2026-11-27T12:00:00Z',
    businessFingerprint: 'd'.repeat(64),
    entriesByBoard: { overall: [] },
    models: {},
    boards: [],
  };
  const bytes = new TextEncoder().encode(JSON.stringify(oldPayload));
  const digest = await globalThis.crypto.subtle.digest('SHA-256', bytes);
  const sha = [...new Uint8Array(digest)].map(value => value.toString(16).padStart(2, '0')).join('');
  const manifest = {
    schemaVersion: 1,
    revision: '1',
    businessFingerprint: 'd'.repeat(64),
    dataSha256: sha,
    generatedAt: oldPayload.generatedAt,
    dataUrl: 'https://raw.githubusercontent.com/Aigooz/ai-rankboard/main/leaderboards.json',
  };
  const cached = {
    snapshot: cachedSnapshot,
    revision: '2',
    sha256: 'c'.repeat(64),
    manifest: null,
  };
  const context = webContext({ fetch: async () => new Response(bytes) });
  vm.runInContext(source, context);
  context.manifest = manifest;
  context.cached = cached;
  const result = await vm.runInContext('downloadManifestSnapshot(manifest, cached)', context);
  assert.equal(result.snapshot.revision, 2);
  assert.equal(result.revision, '2');
  assert.equal(result.olderThanCurrent, true);
});

test('manifest payload and revision must agree before any snapshot is accepted', async () => {
  const payload = {
    schemaVersion: 3,
    revision: 2,
    generatedAt: '2026-11-28T12:00:00Z',
    businessFingerprint: 'e'.repeat(64),
    entriesByBoard: { overall: [] },
    models: {},
    boards: [],
  };
  const bytes = new TextEncoder().encode(JSON.stringify(payload));
  const digest = await globalThis.crypto.subtle.digest('SHA-256', bytes);
  const sha = [...new Uint8Array(digest)].map(value => value.toString(16).padStart(2, '0')).join('');
  const manifest = {
    schemaVersion: 1,
    revision: '3',
    businessFingerprint: 'e'.repeat(64),
    dataSha256: sha,
    generatedAt: payload.generatedAt,
    dataUrl: 'https://raw.githubusercontent.com/Aigooz/ai-rankboard/main/leaderboards.json',
  };
  const context = webContext({ fetch: async () => new Response(bytes) });
  vm.runInContext(source, context);
  context.manifest = manifest;
  await assert.rejects(
    vm.runInContext('downloadManifestSnapshot(manifest, null)', context),
    /修订号与 manifest 不一致/,
  );
});

test('legacy snapshot rejects bytes that disagree with the published checksum', async () => {
  const payload = {
    schemaVersion: 3,
    revision: 4,
    generatedAt: '2026-11-28T12:00:00Z',
    businessFingerprint: 'f'.repeat(64),
    entriesByBoard: { overall: [] },
    models: {},
    boards: [],
  };
  const context = webContext({
    fetch: async () => new Response(JSON.stringify(payload)),
  });
  vm.runInContext(source, context);
  await assert.rejects(
    vm.runInContext(
      'loadLegacySnapshot(null, "0000000000000000000000000000000000000000000000000000000000000000")',
      context,
    ),
    /快照校验失败/,
  );
});

test('cached bytes are rejected unless their actual digest matches metadata', async () => {
  const payload = JSON.stringify({
    schemaVersion: 3,
    revision: 5,
    generatedAt: '2026-11-28T12:00:00Z',
    entriesByBoard: { overall: [] },
    models: {},
    boards: [],
  });
  const cache = {
    match: async url => url.includes('snapshot-meta.json')
      ? new Response(JSON.stringify({ sha256: 'a'.repeat(64), sourceSha256: 'a'.repeat(64) }))
      : new Response(payload),
  };
  const context = webContext({ caches: { open: async () => cache } });
  vm.runInContext(source, context);
  assert.equal(await vm.runInContext('readSnapshotCache()', context), null);
});

test('existing valid cache is retained when only legacy checksum probing fails', async () => {
  const cached = {
    snapshot: { schemaVersion: 3, revision: '8', generatedAt: '2026-11-28T12:00:00Z', entriesByBoard: {}, models: {}, boards: [] },
    revision: '8',
    sha256: 'a'.repeat(64),
    manifest: null,
  };
  const context = webContext({ fetch: async () => { throw new Error('offline'); } });
  vm.runInContext(source, context);
  context.cached = cached;
  assert.equal(await vm.runInContext('probeLatestManifest()', context), null);
  context.saved = await vm.runInContext('loadSnapshot(cached)', context);
  assert.equal(context.saved.snapshot.revision, '8');
  assert.equal(context.saved.fromCache, true);
});

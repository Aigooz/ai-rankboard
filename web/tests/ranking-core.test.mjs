import test from 'node:test';
import assert from 'node:assert/strict';
import { matchesModelQuery, articleUrl, loadFavorites, saveFavorites, loadComparison, saveComparison, toggleComparison, safeUrl, boardStatus, modelRegion, comparableEntries, metricExplanation, historyComparable, normalizeSnapshotManifest, compareSnapshotManifests, manifestMatchesSnapshot, safeSnapshotUrl, shouldRefreshOnResume, compareSnapshotRevisions, isSnapshotOlder, normalizeSnapshotRevision, snapshotSha256Matches, cacheIntegrityMatches, decodeGithubContentsJson } from '../ranking-core.mjs';
const memory = () => { const data = new Map(); return { getItem: k => data.get(k), setItem: (k,v) => data.set(k,v) }; };
test('model search tolerates spacing and dashes without merging decimal versions or configurations', () => {
  for (const query of ['GPT6.2', 'gpt-6.2', 'GPT 6.2', 'ＧＰＴ６.２', 'GPT\u20116.2']) {
    assert.equal(matchesModelQuery(query, 'GPT-6.2 Astra (max)'), true, query);
  }
  assert.equal(matchesModelQuery('GPT62', 'GPT-6.2 Astra (max)'), false);
  assert.equal(matchesModelQuery('GPT6.2 Sol', 'GPT-6.2 Astra (max)'), false);
  assert.equal(matchesModelQuery('OpenAI', 'Model', 'OpenAI'), true);
  assert.equal(matchesModelQuery('   ', null), true);
  assert.equal(matchesModelQuery('---', 'Model'), false);
});
test('favorites survive reload, malformed and denied storage remain safe', () => {
  const storage = memory(); assert.equal(saveFavorites(storage, new Set(['a','b'])), true);
  assert.deepEqual([...loadFavorites(storage)], ['a','b']);
  assert.equal(loadFavorites({ getItem() { throw Error('denied'); } }).size, 0);
  assert.equal(loadFavorites({ getItem: () => '{oops' }).size, 0);
  assert.equal(loadFavorites({ getItem: () => '[1,null,"a","a"]' }).size, 1);
  assert.equal(loadFavorites({ getItem: () => '{}' }).size, 0);
  assert.equal(saveFavorites(undefined, new Set(['a'])), false);
});
test('comparison deduplicates persisted input and enforces four models', () => {
  assert.equal(loadComparison({ getItem: () => '["a","a",1,"b","c","d","e"]' }).length, 4);
  const storage = memory(); saveComparison(storage, ['a']); assert.deepEqual(loadComparison(storage), ['a']);
  assert.deepEqual(toggleComparison(['a'], 'a').selected, []);
  assert.equal(toggleComparison(['a','b','c','d'], 'e').selected.length, 4);
  assert.ok(toggleComparison(['a','b','c','d'], 'e').error);
  assert.equal(saveComparison(undefined, []), false);
});
test('comparison only reads selected board; missing scores are not fabricated', () => {
  const boards = { arena: [{slug:'a', score:1400}], livebench: [{slug:'b',score:80}] };
  assert.deepEqual(comparableEntries(boards, 'arena', ['a','b']), [{slug:'a',entry:boards.arena[0]}, {slug:'b',entry:null}]);
});
test('three timestamps never substitute generation for collection or upstream version', () => {
  const now = Date.parse('2026-10-19T00:00:00Z');
  assert.equal(boardStatus({generatedAt:'2026-10-19T00:00:00Z'}, now).missing, true);
  assert.equal(boardStatus({last_success_at:'2026-10-16T00:00:00Z'}, now).stale, true);
  assert.equal(boardStatus({last_success_at:'2026-10-18T23:00:00Z'}, now).stale, false);
  assert.equal(boardStatus({health:{lastSuccessAt:'2026-10-16T00:00:00Z',stale:false}}, now).stale, true);
  assert.equal(boardStatus({last_success_at:'bad'}, now).missing, true);
});
test('unknown vendors are not classified as international', () => {
  assert.equal(modelRegion('Z.AI'), 'domestic'); assert.equal(modelRegion('阿里百炼'), 'domestic');
  assert.equal(modelRegion('Google DeepMind'), 'international'); assert.equal(modelRegion('new-vendor'), 'unknown');
});
test('untrusted source links exclude executable URL schemes', () => {
  assert.equal(safeUrl('javascript:alert(1)'), ''); assert.equal(safeUrl('data:text/html,x'), '');
  assert.equal(safeUrl('https://livebench.ai/'), 'https://livebench.ai/');
});
test('score explanations and history avoid false comparisons', () => {
  assert.match(metricExplanation({score_type:'arena_elo'}), /不是百分制/);
  assert.match(metricExplanation({score_type:'openrouter_usage'}), /不代表.*能力/);
  assert.match(metricExplanation({score_type:'openrouter_usage'}), /使用趋势/);
  assert.equal(metricExplanation({metric:{description:'upstream definition'}}), 'upstream definition');
  assert.equal(historyComparable({evaluationVersion:null}, {evaluationVersion:null}), false);
  assert.equal(historyComparable({evaluationVersion:'a'}, {evaluationVersion:'b'}), false);
  assert.equal(historyComparable({evaluationVersion:'a'}, {evaluationVersion:'a'}), true);
});

test('article reader only accepts Artificial Analysis article URLs', () => {
  assert.equal(articleUrl('/articles/test-news'), 'https://artificialanalysis.ai/articles/test-news');
  assert.equal(articleUrl('https://artificialanalysis.ai/articles/test-news?tracking=1'), 'https://artificialanalysis.ai/articles/test-news');
  for (const url of ['javascript:alert(1)', 'https://evil.test/articles/test', '//evil.test/articles/test', '/articles/', 'https://artificialanalysis.ai.evil.test/articles/test', 'http://artificialanalysis.ai/articles/test']) assert.equal(articleUrl(url), '');
});

test('snapshots manifests reject unsafe or incomplete revisions and resolve relative data URLs', () => {
  const sha = 'a'.repeat(64);
  const manifest = normalizeSnapshotManifest({
    schemaVersion: 1,
    revision: '20261128',
    businessFingerprint: sha,
    dataSha256: sha,
    generatedAt: '2026-11-28T10:00:00+08:00',
    dataUrl: 'leaderboards.json',
  }, 'https://raw.githubusercontent.com/Aigooz/ai-rankboard/main/leaderboards.json');
  assert.equal(manifest.dataUrl, 'https://raw.githubusercontent.com/Aigooz/ai-rankboard/main/leaderboards.json');
  assert.equal(normalizeSnapshotManifest({ ...manifest, dataSha256: 'bad' }), null);
  assert.equal(normalizeSnapshotManifest({ ...manifest, schemaVersion: 2 }), null);
  assert.equal(normalizeSnapshotManifest({ ...manifest, generatedAt: 'invalid' }), null);
  assert.equal(safeSnapshotUrl('http://example.com/x'), '');
  assert.equal(safeSnapshotUrl('javascript:alert(1)'), '');
  assert.equal(safeSnapshotUrl('//evil.example/leaderboards.json', 'https://raw.githubusercontent.com/a/b.json'), '');
  assert.equal(safeSnapshotUrl('///evil.example/leaderboards.json', 'https://raw.githubusercontent.com/a/b.json'), '');
  assert.equal(safeSnapshotUrl('https:////evil.example/leaderboards.json', 'https://raw.githubusercontent.com/a/b.json'), '');
  assert.equal(safeSnapshotUrl('https:\\\\evil.example\\leaderboards.json', 'https://raw.githubusercontent.com/a/b.json'), '');
  assert.equal(safeSnapshotUrl('https://evil.example/leaderboards.json', 'https://raw.githubusercontent.com/a/b.json'), '');
  assert.equal(safeSnapshotUrl('leaderboards.json', 'https://raw.githubusercontent.com/a/b.json'), 'https://raw.githubusercontent.com/a/leaderboards.json');
  assert.equal(safeSnapshotUrl('leaderboards.json', 'http://raw.githubusercontent.com/a/b.json'), '');
  const localManifest = normalizeSnapshotManifest({
    schemaVersion: 1,
    revision: '7',
    dataSha256: sha,
    generatedAt: '2026-11-28T10:00:00+08:00',
    dataUrl: 'leaderboards.json',
  }, 'https://rankboard.test/leaderboards.manifest.json');
  assert.equal(localManifest.dataUrl, 'https://rankboard.test/leaderboards.json');
});

test('manifest ordering uses revision before generation time and never rolls back', () => {
  const sha = 'b'.repeat(64);
  const base = {
    schemaVersion: 1,
    revision: '2',
    businessFingerprint: sha,
    dataSha256: sha,
    generatedAt: '2026-11-28T12:00:00+08:00',
    dataUrl: 'https://example.com/leaderboards.json',
  };
  assert.equal(compareSnapshotManifests({ ...base, revision: '2' }, { ...base, revision: '1' }), 1);
  assert.ok(compareSnapshotManifests(
    { ...base, revision: '2', generatedAt: '2026-11-28T11:00:00+08:00' },
    { ...base, revision: '2', generatedAt: '2026-11-28T12:00:00+08:00' },
  ) < 0);
  assert.equal(manifestMatchesSnapshot({ ...base, revision: '2' }, sha.toUpperCase()), true);
  assert.equal(manifestMatchesSnapshot({ ...base, revision: '2' }, 'c'.repeat(64)), false);
  assert.equal(normalizeSnapshotManifest({
    ...base,
    revision: '2',
    dataUrl: 'https://evil.example/leaderboards.json',
  }, 'https://raw.githubusercontent.com/Aigooz/ai-rankboard/main/leaderboards.json'), null);
  assert.equal(normalizeSnapshotManifest({ ...base, revision: 'not-a-number' }), null);
  assert.equal(normalizeSnapshotManifest({ ...base, revision: '0' }), null);
  assert.equal(normalizeSnapshotManifest({ ...base, revision: '9223372036854775808' }), null);
  assert.equal(normalizeSnapshotManifest({
    ...base,
    revision: '2',
    dataUrl: '//evil.example/leaderboards.json',
  }, 'https://raw.githubusercontent.com/Aigooz/ai-rankboard/main/leaderboards.json'), null);
  assert.equal(normalizeSnapshotManifest({
    ...base,
    revision: '2',
    dataUrl: 'https:////evil.example/leaderboards.json',
  }, 'https://raw.githubusercontent.com/Aigooz/ai-rankboard/main/leaderboards.json'), null);
});

test('numeric revisions compare by value and malformed revisions never outrank valid revisions', () => {
  assert.ok(compareSnapshotRevisions('10', '9') > 0);
  assert.ok(compareSnapshotRevisions('10', 'r10') > 0);
  assert.equal(compareSnapshotRevisions('r20', '10'), -1);
  assert.equal(compareSnapshotRevisions('9223372036854775808', '9223372036854775807'), -1);
  assert.ok(compareSnapshotRevisions('9223372036854775807', '9223372036854775806') > 0);
  assert.equal(compareSnapshotRevisions('10', '10'), 0);
  assert.equal(compareSnapshotRevisions('bad', 'still-bad'), 0);
  assert.equal(normalizeSnapshotRevision('0002'), '2');
  assert.equal(normalizeSnapshotRevision(2), '2');
  assert.equal(normalizeSnapshotRevision(0), '');
  assert.equal(isSnapshotOlder('1', '2', '', ''), true);
  assert.equal(isSnapshotOlder('2', '1', '', ''), false);
  assert.equal(isSnapshotOlder('', '2', '2026-11-28T12:00:00Z', '2026-11-27T12:00:00Z'), true);
  assert.equal(isSnapshotOlder('bad', '2', '2026-11-28T12:00:00Z', '2026-11-27T12:00:00Z'), true);
});

test('legacy and cache integrity require the published digest and cover cached bytes', () => {
  const actual = 'a'.repeat(64);
  const manifest = {
    schemaVersion: 1,
    revision: 2,
    dataSha256: actual,
    generatedAt: '2026-11-28T12:00:00Z',
    dataUrl: 'leaderboards.json',
  };
  assert.equal(snapshotSha256Matches(actual.toUpperCase(), actual), true);
  assert.equal(snapshotSha256Matches(actual, 'b'.repeat(64)), false);
  assert.equal(cacheIntegrityMatches(actual, actual, actual, manifest), true);
  assert.equal(cacheIntegrityMatches('b'.repeat(64), actual, actual, manifest), false);
  assert.equal(cacheIntegrityMatches(actual, actual, 'b'.repeat(64), manifest), false);
});

test('GitHub Contents wrappers are decoded and malformed envelopes are rejected', () => {
  const manifest = { schemaVersion: 1, revision: 2, hello: '世界' };
  const encoded = Buffer.from(JSON.stringify(manifest), 'utf8').toString('base64');
  assert.deepEqual(decodeGithubContentsJson({ encoding: 'base64', content: encoded }), manifest);
  assert.equal(decodeGithubContentsJson({ encoding: 'base64', content: 'not-base64!' }), null);
  assert.deepEqual(decodeGithubContentsJson({ schemaVersion: 1 }), { schemaVersion: 1 });
});

test('foreground refresh is throttled independently from data freshness', () => {
  const now = Date.parse('2026-11-28T12:00:00Z');
  assert.equal(shouldRefreshOnResume(0, now), true);
  assert.equal(shouldRefreshOnResume(now - 14 * 60000, now), false);
  assert.equal(shouldRefreshOnResume(now - 15 * 60000, now), true);
});

test('clock rollback does not suppress foreground refresh', () => {
  const now = Date.parse('2026-11-28T12:00:00Z');
  assert.equal(shouldRefreshOnResume(now + 60 * 60 * 1000, now), true);
});

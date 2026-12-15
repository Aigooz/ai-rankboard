// Refresh the bundled Models.dev directory with Node 20+.
import { writeFile } from 'node:fs/promises';

const source = 'https://models.dev/api.json';
const response = await fetch(source, { signal: AbortSignal.timeout(30_000) });
if (!response.ok) throw new Error(`Models.dev returned HTTP ${response.status}`);
const catalog = await response.json();
const models = [];
const validPrice = value => Number.isFinite(value) && value >= 0 ? value : undefined;
const validDate = value => {
  if (typeof value !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return undefined;
  const parsed = new Date(value);
  return Number.isFinite(+parsed) && parsed.toISOString().slice(0, 10) === value ? value : undefined;
};
for (const [provider, data] of Object.entries(catalog)) {
  for (const [id, model] of Object.entries(data.models ?? {})) {
    if (!id || typeof model.name !== 'string' || !model.name.trim()) continue;
    models.push({
      id, provider, providerName: data.name ?? provider, name: model.name.trim(),
      date: validDate(model.release_date),
      input: validPrice(model.cost?.input), output: validPrice(model.cost?.output),
    });
  }
}
if (models.length < 1000) throw new Error(`Unexpected Models.dev directory size: ${models.length}`);
const destination = new URL('../android/app/src/main/assets/chronicle-models-dev.json', import.meta.url);
const observedAt = new Date().toISOString();
await writeFile(destination, JSON.stringify({ observedAt, models }) + '\n');
console.log(`${models.length} provider/model entries captured at ${observedAt}`);

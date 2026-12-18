// One-off (2026-12-18): add bazar_items.aliases (the "bazar-aliases" block of schema.sql) and give the existing items
// their starting alternate names (lib/catalog-alias-seeds.js) — only items that have none yet, matched by exact name.
//   node scripts/2026-12-18-bazar-aliases.mjs            # dry run (rolls back, changes nothing)
//   node scripts/2026-12-18-bazar-aliases.mjs --apply
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import pg from 'pg';
import { ALIAS_SEEDS } from '../lib/catalog-alias-seeds.js';
import { cleanAliases } from '../lib/catalog-search.js';

const here = path.dirname(fileURLToPath(import.meta.url));
const schema = fs.readFileSync(path.join(here, '..', 'schema.sql'), 'utf8');
const block = schema.slice(schema.indexOf('-- BEGIN bazar-aliases'), schema.indexOf('-- END bazar-aliases'));
if (!block.includes('aliases')) throw new Error('bazar-aliases block not found in schema.sql');
const url = process.env.TARGET_URL || fs.readFileSync(path.join(here, '..', '.env.local'), 'utf8').match(/^DATABASE_URL="?([^"\n]+)"?/m)[1];
const isLocal = ['localhost', '127.0.0.1'].includes(new URL(url).hostname);
const pool = new pg.Pool({ connectionString: url, ssl: isLocal ? false : { rejectUnauthorized: true } });
const APPLY = process.argv.includes('--apply');
const c = await pool.connect();
try {
  await c.query('BEGIN');
  await c.query(block);
  const { rows } = await c.query(`SELECT id, name, aliases FROM bazar_items`);
  const byName = new Map(rows.map((r) => [r.name, r]));
  let seeded = 0, skippedHasAliases = 0;
  const missing = [];
  for (const [name, list] of Object.entries(ALIAS_SEEDS)) {
    const row = byName.get(name);
    if (!row) { missing.push(name); continue; }
    if (row.aliases && row.aliases.length) { skippedHasAliases++; continue; }
    await c.query(`UPDATE bazar_items SET aliases = $2 WHERE id = $1`, [row.id, cleanAliases(list)]);
    seeded++;
  }
  console.log(`${APPLY ? 'APPLY' : 'DRY RUN'}: column ready; ${rows.length} catalog items; seeded ${seeded}; already had aliases ${skippedHasAliases}; no such item ${missing.length}`);
  if (missing.length) console.log('  seed names with no matching item (ignored):', missing.join(' | '));
  if (APPLY) { await c.query('COMMIT'); console.log('COMMITTED'); } else { await c.query('ROLLBACK'); console.log('rolled back (dry run)'); }
} catch (e) { await c.query('ROLLBACK'); console.error('ROLLED BACK:', e.message); process.exitCode = 1; }
finally { c.release(); await pool.end(); }

// One-off (2026-12-18): add the parsed-detail columns to bkash_notifications (the "bkash-message-details" block of
// schema.sql) and fill them in for the messages already stored. Nothing is created in bkash_transactions.
//   node scripts/2026-12-18-bkash-message-details.mjs            # dry run (rolls back)
//   node scripts/2026-12-18-bkash-message-details.mjs --apply
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import pg from 'pg';
import { describeBkashMessage } from '../lib/bkash-message.js';

const here = path.dirname(fileURLToPath(import.meta.url));
const schema = fs.readFileSync(path.join(here, '..', 'schema.sql'), 'utf8');
const block = schema.slice(schema.indexOf('-- BEGIN bkash-message-details'), schema.indexOf('-- END bkash-message-details'));
if (!block.includes('balance')) throw new Error('bkash-message-details block not found in schema.sql');
const url = process.env.TARGET_URL || fs.readFileSync(path.join(here, '..', '.env.local'), 'utf8').match(/^DATABASE_URL="?([^"\n]+)"?/m)[1];
const isLocal = ['localhost', '127.0.0.1'].includes(new URL(url).hostname);
const pool = new pg.Pool({ connectionString: url, ssl: isLocal ? false : { rejectUnauthorized: true } });
const APPLY = process.argv.includes('--apply');
const c = await pool.connect();
try {
  await c.query('BEGIN');
  await c.query(block);
  const { rows } = await c.query(`SELECT id, payload FROM bkash_notifications WHERE payload IS NOT NULL AND kind IS NULL ORDER BY id`);
  const counts = {};
  for (const r of rows) {
    const d = describeBkashMessage(r.payload);
    if (!d) continue;
    counts[d.kind] = (counts[d.kind] || 0) + 1;
    await c.query(`UPDATE bkash_notifications SET kind=$2, amount=$3, fee=$4, balance=$5, trx_id=$6, occurred_at=$7 WHERE id=$1`,
      [r.id, d.kind, d.amount, d.fee, d.balance, d.trxId, d.occurredAt]);
  }
  console.log(`${APPLY ? 'APPLY' : 'DRY RUN'}: scanned ${rows.length} stored messages; described`, JSON.stringify(counts));
  if (APPLY) { await c.query('COMMIT'); console.log('COMMITTED'); } else { await c.query('ROLLBACK'); console.log('rolled back (dry run)'); }
} catch (e) { await c.query('ROLLBACK'); console.error('ROLLED BACK:', e.message); process.exitCode = 1; }
finally { c.release(); await pool.end(); }

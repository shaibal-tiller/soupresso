import { NextResponse } from 'next/server';
import { query } from '@/lib/db';
import { expenseTypeFor, isExpenseType } from '@/lib/expense-types';
import { cleanAliases } from '@/lib/catalog-search';

export const dynamic = 'force-dynamic';

// The aliases column arrives with scripts/2026-12-18-bazar-aliases.mjs; until then everything else keeps working.
const NEEDS_ALIAS_COLUMN = 'Alternate names need a one-time database update (scripts/2026-12-18-bazar-aliases.mjs) — not applied yet.';
function missingAliasColumn(err) { return err.code === '42703' && /aliases/.test(err.message || ''); }

// GET /api/bazar-items -> the tappable item catalog for the bazar planner,
// active items only, each with:
//   - `recent_unit` — whatever unit it was actually bought in most recently
//     (any lookback), so the picker can default to "what we actually buy"
//     (e.g. Coriander in 500g) instead of a static catalog default that may
//     be stale (e.g. catalog says 100g).
//   - `recent_price` — the unit price paid the last time it was bought AT
//     THAT SAME recent unit, within the last 10 days (null if none). This
//     must be resolved against `recent_unit`, not the catalog's static
//     default unit — otherwise the suggested unit and suggested price can
//     come from two different transactions (e.g. unit updates to 500g but
//     price stays pinned to whatever was last paid for 100g, which may not
//     exist at all, or may be unrelated).
export async function GET(request) {
  const { searchParams } = new URL(request.url);
  const includeInactive = searchParams.get('all') === '1';
  try {
    const { rows } = await query(
      `SELECT bi.*, rp.unit_price AS recent_price, ru.unit AS recent_unit, up.price AS usual_price
         FROM bazar_items bi
         LEFT JOIN LATERAL (
           -- "usual" price per piece/trip: the most recent price that shows up at least twice in the
           -- last 7 purchases, so a one-off (an extra trip, a splurge) doesn't become the norm, and a
           -- real change (a fare going 50 -> 80) takes over after it repeats.
           SELECT g.price FROM (
             SELECT ROUND(r.line_total / NULLIF(r.quantity, 0), 2) AS price, COUNT(*) AS c, MAX(r.for_date) AS latest
               FROM (SELECT line_total, quantity, for_date FROM bazar_plan_items
                      WHERE item_id = bi.id AND kind = 'actual' AND quantity > 0
                      ORDER BY for_date DESC, id DESC LIMIT 7) r
              GROUP BY 1
           ) g WHERE g.c >= 2 ORDER BY g.latest DESC LIMIT 1
         ) up ON true
         LEFT JOIN LATERAL (
           SELECT bpi.unit
             FROM bazar_plan_items bpi
            WHERE bpi.item_id = bi.id
              AND bpi.kind = 'actual'
              AND bpi.unit IS NOT NULL AND bpi.unit != ''
            ORDER BY bpi.for_date DESC, bpi.id DESC
            LIMIT 1
         ) ru ON true
         LEFT JOIN LATERAL (
           SELECT bpi.unit_price
             FROM bazar_plan_items bpi
            WHERE bpi.item_id = bi.id
              AND bpi.kind = 'actual'
              AND bpi.unit = ru.unit
              AND bpi.for_date >= CURRENT_DATE - INTERVAL '10 days'
            ORDER BY bpi.for_date DESC, bpi.id DESC
            LIMIT 1
         ) rp ON true
        LEFT JOIN bazar_categories bcat ON bcat.name = bi.category
        ${includeInactive ? '' : 'WHERE bi.active = true'}
        -- categories in the order set on the Categories screen (same order as /api/bazar-categories)
        ORDER BY bcat.sort_order ASC NULLS LAST, bcat.group_name ASC NULLS LAST, bi.category ASC, bi.sort_order ASC, bi.name ASC`
    );
    return NextResponse.json({ items: rows });
  } catch (err) {
    return NextResponse.json({ error: err.message }, { status: 500 });
  }
}

// POST /api/bazar-items { category, name, nameBn?, unit, icon?, isFrequent?, aliases? }
// Creates a new catalog item, sorted to the end of its category.
export async function POST(request) {
  try {
    const body = await request.json();
    const category = (body.category || '').trim();
    const name = (body.name || '').trim();
    const unit = (body.unit || '').trim();
    if (!category) return NextResponse.json({ error: 'category is required' }, { status: 400 });
    if (!name) return NextResponse.json({ error: 'name is required' }, { status: 400 });
    if (!unit) return NextResponse.json({ error: 'unit is required' }, { status: 400 });

    const sortRes = await query(
      `SELECT COALESCE(MAX(sort_order), 0) + 10 AS next FROM bazar_items WHERE category = $1`,
      [category]
    );
    // New items start with the expense type their category implies (editable afterwards).
    const defaultType = isExpenseType(body.expenseType) ? body.expenseType : (expenseTypeFor(category, name)?.[0] || null);
    const aliases = body.aliases !== undefined ? cleanAliases(body.aliases) : null;
    const { rows } = await query(
      `INSERT INTO bazar_items (name, name_bn, category, unit, icon, is_frequent, sort_order, expense_type${aliases ? ', aliases' : ''})
       VALUES ($1, $2, $3, $4, $5, $6, $7, $8${aliases ? ', $9' : ''}) RETURNING *, NULL::numeric AS recent_price, NULL AS recent_unit`,
      [name, body.nameBn ? String(body.nameBn).trim() : null, category, unit, body.icon || null, !!body.isFrequent, sortRes.rows[0].next, defaultType, ...(aliases ? [aliases] : [])]
    );
    return NextResponse.json({ item: rows[0] });
  } catch (err) {
    if (missingAliasColumn(err)) return NextResponse.json({ error: NEEDS_ALIAS_COLUMN }, { status: 409 });
    if (err.code === '23505') return NextResponse.json({ error: 'An item with that name already exists' }, { status: 409 });
    return NextResponse.json({ error: err.message }, { status: 500 });
  }
}

// PATCH /api/bazar-items { id, isFrequent?, name?, nameBn?, unit?, icon?, category?, active?, expenseType?, aliases? }
// Any provided field is updated; omitted fields are left as-is.
export async function PATCH(request) {
  try {
    const body = await request.json();
    const id = Number(body.id);
    if (!id) return NextResponse.json({ error: 'id is required' }, { status: 400 });

    const sets = [];
    const params = [];
    function set(col, val) { params.push(val); sets.push(`${col} = $${params.length}`); }

    if (body.isFrequent !== undefined) set('is_frequent', !!body.isFrequent);
    if (body.active !== undefined) set('active', !!body.active);
    if (body.name !== undefined) {
      const name = String(body.name).trim();
      if (!name) return NextResponse.json({ error: 'name cannot be empty' }, { status: 400 });
      set('name', name);
    }
    if (body.nameBn !== undefined) set('name_bn', String(body.nameBn).trim() || null);
    if (body.unit !== undefined) {
      const unit = String(body.unit).trim();
      if (!unit) return NextResponse.json({ error: 'unit cannot be empty' }, { status: 400 });
      set('unit', unit);
    }
    if (body.category !== undefined) {
      const category = String(body.category).trim();
      if (!category) return NextResponse.json({ error: 'category cannot be empty' }, { status: 400 });
      set('category', category);
    }
    if (body.icon !== undefined) set('icon', String(body.icon).trim() || null);
    if (body.aliases !== undefined) set('aliases', cleanAliases(body.aliases));
    if (body.expenseType !== undefined) {
      if (body.expenseType !== null && !isExpenseType(body.expenseType)) {
        return NextResponse.json({ error: 'expenseType must be cost_of_goods, operational or overhead' }, { status: 400 });
      }
      set('expense_type', body.expenseType);
    }

    if (!sets.length) return NextResponse.json({ error: 'no fields to update' }, { status: 400 });
    params.push(id);
    const { rows } = await query(
      `UPDATE bazar_items SET ${sets.join(', ')} WHERE id = $${params.length} RETURNING *`,
      params
    );
    if (!rows.length) return NextResponse.json({ error: 'Item not found' }, { status: 404 });
    return NextResponse.json({ item: rows[0] });
  } catch (err) {
    if (missingAliasColumn(err)) return NextResponse.json({ error: NEEDS_ALIAS_COLUMN }, { status: 409 });
    if (err.code === '23505') return NextResponse.json({ error: 'An item with that name already exists' }, { status: 409 });
    return NextResponse.json({ error: err.message }, { status: 500 });
  }
}

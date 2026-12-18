import { NextResponse } from 'next/server';
import { timingSafeEqual } from 'node:crypto';
import { getPool } from '@/lib/db';
import { processBkashNotification } from '@/lib/bkash';
import { shouldStoreBkashEvent } from '@/lib/bkash-message';

export const dynamic = 'force-dynamic';

const MAX_BODY_BYTES = 20000;

function tokenMatches(header) {
  const expected = process.env.BKASH_WEBHOOK_TOKEN;
  if (!expected || !header) return false;
  const given = header.replace(/^Bearer\s+/i, '').trim();
  const a = Buffer.from(given);
  const b = Buffer.from(expected);
  return a.length === b.length && timingSafeEqual(a, b);
}

// Public to the session middleware (the phone has no cookie); guarded by BKASH_WEBHOOK_TOKEN instead.
// Stores the request exactly as received, then turns a recognised payment into a transaction.
// Unrecognised text is kept as a failed notification; a repeated event_id creates no second transaction.
export async function POST(request) {
  if (!tokenMatches(request.headers.get('authorization'))) {
    return NextResponse.json({ error: 'Unauthorized' }, { status: 401 });
  }
  const raw = (await request.text()).slice(0, MAX_BODY_BYTES);
  if (!raw.trim()) return NextResponse.json({ error: 'Empty body' }, { status: 400 });
  let payload = null;
  try { payload = JSON.parse(raw); } catch { /* not JSON — raw_body still keeps it */ }
  // Message487 keeps an event pending until the reply is { status: 'accepted', event_id } for that event.
  const eventId = typeof payload?.event_id === 'string' ? payload.event_id : undefined;
  // One-time codes / PINs and SMS that are not bKash's are acknowledged (so the phone clears them) but never stored.
  const verdict = shouldStoreBkashEvent(payload);
  if (!verdict.store) {
    console.warn('bkash event dropped:', verdict.reason, eventId || '');
    return NextResponse.json({ ok: true, status: 'accepted', event_id: eventId, stored: false });
  }
  try {
    const { rows } = await getPool().query(
      `INSERT INTO bkash_notifications (content_type, raw_body, payload) VALUES ($1, $2, $3) RETURNING id`,
      [request.headers.get('content-type'), raw, payload === null ? null : JSON.stringify(payload)]
    );
    try { await processBkashNotification(rows[0].id, payload); } catch (err) { console.error('bkash parse failed', err); }
    return NextResponse.json({ ok: true, id: rows[0].id, status: 'accepted', event_id: eventId });
  } catch (err) {
    return NextResponse.json({ error: err.message }, { status: 500 });
  }
}

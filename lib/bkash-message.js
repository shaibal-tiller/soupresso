// What the relay webhook may keep, and what can be read out of a bKash message without guessing. Pure — no I/O.
//
// The phone forwards bKash Merchant notifications and (once switched on) SMS. Two rules keep that safe:
//  1. shouldStoreBkashEvent: never keep one-time codes / PIN text, and keep an SMS only if it is evidently bKash's.
//  2. describeBkashMessage: read only labelled fields (TrxID, Fee, Balance) and the two sentences actually seen so far
//     ("received as payment", "Agent Cash Out … debited"). Anything else stays raw; no amount is ever inferred.

const MONEY = '([\\d,]+(?:\\.\\d+)?)';
const CUR = '(?:Tk\\.?|TK|৳|BDT)?';
const PAYMENT_RECEIVED = new RegExp(`^\\s*TK\\s+${MONEY}\\s+received as payment from\\s+(\\S+)`, 'i');
const DEBITED = new RegExp(`(?:Tk\\.?|TK|৳)\\s*${MONEY}\\s*debited`, 'i');
const TRX_ID = /Trx\s*ID[\s:.-]*([A-Z0-9]{6,14})/i;
const BALANCE = new RegExp(`Balance[\\s:.-]*${CUR}\\s*${MONEY}`, 'i');
const FEE = new RegExp(`(?:Fee|Charge)s?[\\s:.-]*${CUR}\\s*${MONEY}`, 'i');

const num = (s) => Number(String(s).replace(/,/g, ''));
const isoOrNull = (s) => { const d = new Date(s); return s && !Number.isNaN(d.getTime()) ? d.toISOString() : null; };

// → null when the message carries nothing we can read, else
//   { kind: 'PAYMENT_RECEIVED' | 'CASH_OUT' | 'UNKNOWN', amount, fee, balance, trxId, occurredAt }
export function describeBkashMessage(n) {
  if (!n || typeof n !== 'object') return null;
  const text = typeof n.text === 'string' ? n.text : '';
  if (!text.trim()) return null;

  const trx = TRX_ID.exec(text);
  const bal = BALANCE.exec(text);
  const fee = FEE.exec(text);
  let kind = 'UNKNOWN';
  let amount = null;
  const pay = PAYMENT_RECEIVED.exec(text);
  const out = DEBITED.exec(text);
  if (pay) { kind = 'PAYMENT_RECEIVED'; amount = num(pay[1]); }
  else if (out && /cash\s*out/i.test(`${n.title ?? ''} ${text}`)) { kind = 'CASH_OUT'; amount = num(out[1]); }

  if (kind === 'UNKNOWN' && !trx && !bal && !fee) return null;
  return {
    kind,
    amount,
    fee: fee ? num(fee[1]) : null,
    balance: bal ? num(bal[1]) : null,
    trxId: trx ? trx[1].toUpperCase() : null,
    occurredAt: isoOrNull(n.occurred_at),
  };
}

const HARD_SECRET = /\b(otp|one[-\s]?time|verification code|passcode)\b|ওটিপি/i;
const SOFT_SECRET = /\bpin\b|পিন/i;
// Exact sender ids only (anchored): a name that merely contains "bkash", or any number, is not bKash.
const BKASH_SENDER = /^\s*(bkash|16247)\s*$/i;

// { store: true } | { store: false, reason } — reason never contains message text.
export function shouldStoreBkashEvent(p) {
  if (!p || typeof p !== 'object') return { store: true };
  const text = typeof p.text === 'string' ? p.text : '';
  const heading = `${p.title ?? ''} ${text}`;
  const transactional = /Trx\s*ID|Balance/i.test(text);
  if (HARD_SECRET.test(heading) || (SOFT_SECRET.test(heading) && !transactional)) {
    return { store: false, reason: 'sensitive text (code/PIN) — not stored' };
  }
  const isNotification = !p.message_type || p.message_type === 'notification';
  if (!isNotification) {
    const fromBkash = [p.source, p.source_name, p.sender, p.address, p.from, p.title].some((v) => typeof v === 'string' && BKASH_SENDER.test(v));
    if (!fromBkash) return { store: false, reason: 'sms not from bKash — not stored' };
  }
  return { store: true };
}

// Which cash-out messages already have a matching bKash → cash transfer? A bKash cash-out debits amount + fee from
// the wallet, so a transfer "from bKash to cash" for the whole debit (charge = the fee) on the same day is its record.
//   cashOuts:  [{ id, date (YYYY-MM-DD, Dhaka), amount }]    transfers: [{ from_account_id, to_account_id, transfer_date, amount }]
// → the same cash-outs with `recorded: boolean`.
export function matchCashOuts(cashOuts, transfers, bkashAccountId) {
  const free = transfers.filter((t) => t.from_account_id === bkashAccountId && t.to_account_id == null);
  return cashOuts.map((c) => {
    const i = free.findIndex((t) => t.transfer_date === c.date && Math.abs(Number(t.amount) - Number(c.amount)) < 0.01);
    if (i >= 0) free.splice(i, 1); // one transfer settles one cash-out
    return { ...c, recorded: i >= 0 };
  });
}

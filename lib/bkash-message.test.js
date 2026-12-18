import { test } from 'node:test';
import assert from 'node:assert/strict';
import { describeBkashMessage, shouldStoreBkashEvent, matchCashOuts } from './bkash-message.js';

const base = { event_id: 'e1', occurred_at: '2026-11-01T10:43:00.000Z', source: 'com.bKash.merchantapp', message_type: 'notification' };

// REAL: captured by the relay on 2026-11-01 (the only non-payment, non-promo message seen so far).
test('real "Agent Cash Out" notification is a cash-out; the debit includes the fee', () => {
  const d = describeBkashMessage({ ...base, title: 'Agent Cash Out', text: 'Tk 2016.86 debited from 0186XXX9922' });
  assert.equal(d.kind, 'CASH_OUT');
  assert.equal(d.amount, 2016.86);
  assert.equal(d.balance, null);
  assert.equal(d.occurredAt, '2026-11-01T10:43:00.000Z');
});

test('real payment-received notification is described as a payment', () => {
  const d = describeBkashMessage({ ...base, title: 'Payment Received', text: 'TK 120.0 received as payment from 0162XXX8580 (Payment Source: bKash)' });
  assert.equal(d.kind, 'PAYMENT_RECEIVED');
  assert.equal(d.amount, 120);
});

test('real Bangla promo notifications describe nothing', () => {
  assert.equal(describeBkashMessage({ ...base, title: 'পেমেন্ট রিকোয়েস্ট করলেই ৳১০ বোনাস', text: '৳১,০০০ বা বেশি অ্যামাউন্ট পেমেন্ট রিসিভ করলেই ৳১০ বোনাস প্রতিবার' }), null);
});

// SYNTHETIC: labelled-field extraction is format-independent, so these only fix the labels we rely on
// (TrxID / Fee / Balance). No bKash SMS text has been captured yet — replace with real ones once one arrives.
test('any text with a labelled balance gives a balance snapshot, whatever the sentence around it says', () => {
  const d = describeBkashMessage({ ...base, source: '+8801XXXXXXXXX', message_type: 'sms', title: 'bKash',
    text: 'Something happened Tk 240.00. Fee Tk 4.44. Balance Tk 1,741.50. TrxID DJ53GV1VCR at 05/10/2026 12:45' });
  assert.equal(d.balance, 1741.5);
  assert.equal(d.fee, 4.44);
  assert.equal(d.trxId, 'DJ53GV1VCR');
  assert.equal(d.kind, 'UNKNOWN');
});

test('balance written with the taka sign or a colon', () => {
  assert.equal(describeBkashMessage({ ...base, title: 't', text: 'Balance ৳ 3,000 TrxID AB12CD34EF' }).balance, 3000);
  assert.equal(describeBkashMessage({ ...base, title: 't', text: 'Current Balance: Tk 9.5 TrxID AB12CD34EF' }).balance, 9.5);
});

test('a number that is not labelled as balance is never taken as the balance', () => {
  assert.equal(describeBkashMessage({ ...base, title: 't', text: 'Cash Out Tk 500 TrxID AB12CD34EF' }).balance, null);
});

test('events with no text, or nothing recognisable, describe nothing', () => {
  assert.equal(describeBkashMessage(null), null);
  assert.equal(describeBkashMessage({ ...base, title: 'x', text: '' }), null);
  assert.equal(describeBkashMessage({ ...base, title: 'x', text: 'hello there' }), null);
});

test('a missing or invalid time falls back to null, not a made-up one', () => {
  const d = describeBkashMessage({ ...base, occurred_at: 'nope', title: 'Agent Cash Out', text: 'Tk 100 debited from 0186XXX9922' });
  assert.equal(d.occurredAt, null);
});

// --- what the webhook is allowed to keep ---
test('a bKash notification is stored', () => {
  assert.deepEqual(shouldStoreBkashEvent({ ...base, title: 'Payment Received', text: 'TK 1.0 received as payment from 0175XXX2535 (Payment Source: bKash)' }), { store: true });
});

test('OTP / PIN / verification texts are never stored, from any source', () => {
  for (const text of ['Your bKash OTP is 123456', 'Your verification code is 998877', 'Do not share your PIN with anyone', 'Use one-time password 4455 to log in', 'আপনার ওটিপি 123456', 'আপনার পিন কাউকে বলবেন না']) {
    for (const message_type of ['notification', 'sms']) {
      const r = shouldStoreBkashEvent({ ...base, message_type, title: 'bKash', text });
      assert.equal(r.store, false, text);
      assert.match(r.reason, /sensitive/);
    }
  }
});

test('a transactional message that merely warns about the PIN is still stored; a code never is', () => {
  const tx = { ...base, message_type: 'sms', source: 'bKash', title: 'bKash' };
  assert.equal(shouldStoreBkashEvent({ ...tx, text: 'Balance Tk 5. TrxID AB12CD34EF. Never share your PIN.' }).store, true);
  assert.equal(shouldStoreBkashEvent({ ...tx, text: 'Balance Tk 5. TrxID AB12CD34EF. Your OTP is 1234.' }).store, false);
});

test('an SMS is kept only if its sender is exactly bKash (or its short code)', () => {
  const sms = { event_id: 's1', message_type: 'sms', occurred_at: '2026-12-18T05:00:00Z' };
  assert.equal(shouldStoreBkashEvent({ ...sms, source: 'bKash', text: 'Balance Tk 10' }).store, true);
  assert.equal(shouldStoreBkashEvent({ ...sms, source_name: ' BKASH ', text: 'hello' }).store, true);
  assert.equal(shouldStoreBkashEvent({ ...sms, title: '16247', text: 'hello' }).store, true);
  for (const spoof of [
    { source: '+8801700000000', text: 'You have received Tk 500. Balance Tk 99999. TrxID AB12CD34EF' }, // a number that copies the wording
    { source: 'bKash-Offers', text: 'Balance Tk 1. TrxID AB12CD34EF' },                              // merely contains the name
    { source: 'NotbKash', text: 'hello' },
    { source: '016247', text: 'hello' },
    { source: '+8801700000000', text: 'lunch at 2?' },
  ]) {
    const r = shouldStoreBkashEvent({ ...sms, ...spoof });
    assert.equal(r.store, false, JSON.stringify(spoof));
    assert.match(r.reason, /not from bKash/);
  }
});

test("notifications keep today's behaviour: everything the phone forwards from the Merchant app is stored", () => {
  assert.equal(shouldStoreBkashEvent({ ...base, title: 'Anything', text: 'whatever' }).store, true);
});

test('a body that is not an object is stored as before (raw_body keeps it)', () => {
  assert.equal(shouldStoreBkashEvent(null).store, true);
});

// --- cash-outs vs recorded transfers (REAL: 1 Nov cash-out of ৳2,016.86 was entered as a bKash→cash transfer with ৳26.86 charge) ---
test('a cash-out with a same-day bKash→cash transfer for the whole debit is recorded', () => {
  const r = matchCashOuts(
    [{ id: 1, date: '2026-11-01', amount: 2016.86 }],
    [{ from_account_id: 1, to_account_id: null, transfer_date: '2026-11-01', amount: 2016.86, charge: 26.86 }], 1);
  assert.equal(r[0].recorded, true);
});

test('a different day, a different amount, or a different direction is not a match', () => {
  const c = [{ id: 1, date: '2026-11-01', amount: 500 }];
  assert.equal(matchCashOuts(c, [{ from_account_id: 1, to_account_id: null, transfer_date: '2026-11-02', amount: 500 }], 1)[0].recorded, false);
  assert.equal(matchCashOuts(c, [{ from_account_id: 1, to_account_id: null, transfer_date: '2026-11-01', amount: 490 }], 1)[0].recorded, false);
  assert.equal(matchCashOuts(c, [{ from_account_id: null, to_account_id: 1, transfer_date: '2026-11-01', amount: 500 }], 1)[0].recorded, false);
  assert.equal(matchCashOuts(c, [{ from_account_id: 2, to_account_id: null, transfer_date: '2026-11-01', amount: 500 }], 1)[0].recorded, false);
});

test('one transfer settles only one of two identical cash-outs', () => {
  const r = matchCashOuts(
    [{ id: 1, date: '2026-11-01', amount: 500 }, { id: 2, date: '2026-11-01', amount: 500 }],
    [{ from_account_id: 1, to_account_id: null, transfer_date: '2026-11-01', amount: 500 }], 1);
  assert.deepEqual(r.map((x) => x.recorded), [true, false]);
});

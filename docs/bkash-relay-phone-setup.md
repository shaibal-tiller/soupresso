# bKash relay — setting it up on a (new) phone

The relay is the **Message487** app (F-Droid) on the phone that holds the bKash Merchant SIM. It forwards bKash
messages to `POST https://soupresso.vercel.app/api/bkash/notification`; the server stores them and turns
"received as payment" notifications into the day's bKash payments. Nothing on the server needs to change when the
phone changes — only the phone is set up again.

## 0 · Before touching the new phone

- **Only one phone may forward.** If the bKash Merchant app is still logged in on the old phone, both phones get the
  same payment notification, send it with different ids, and it is counted twice. Pause forwarding in Message487 on
  the old phone (Overview → *Pause forwarding*) or log the Merchant app out there.
- The new phone needs the **bKash Merchant app, logged in** (that is where the payment notifications come from) and
  the SIM that receives the bKash SMS.
- You need the **webhook token** (the password the phone sends so the server accepts its messages). Where to find it:
  1. **On the Mac, in the project folder** `soupresso-accounts/.env.local`, the line `BKASH_WEBHOOK_TOKEN=…`. To show
     just that line, run this in your own Terminal (not in a chat):
     `grep BKASH_WEBHOOK_TOKEN "/Users/tilleruser/Desktop/All Projects/soupresso-accounts/.env.local"`
     The value is everything after the `=`, with no quotes or spaces.
  2. **In Vercel**: project `soupresso-accounts` → Settings → Environment Variables → `BKASH_WEBHOOK_TOKEN`
     (Production). It must be identical to the one in `.env.local`.
  3. **On the old phone**: Message487 → Connection tab → the `Authorization` header holds `Bearer <token>`. You can
     copy it from there instead.
  Moving to a new phone does **not** change the token. Reuse the same one.
  Never paste it into chat, a message, a screenshot or git (`.env.local` is not committed; `.env.example` only has a placeholder).
  - **If it is lost or leaked:** make a new one with `openssl rand -hex 32`, set it as `BKASH_WEBHOOK_TOKEN` in Vercel
    Production and in `.env.local`, redeploy, then put the new `Bearer …` value into Message487 on every phone.
    Until the phone is updated, the Journal shows events *pending* with HTTP 401.

## 1 · Install and connect

1. Install **Message487** from F-Droid. Open it, name the device after the phone (Overview → pencil), e.g. `Redmi Note 13`.
2. **Connection** tab → webhook preset (the one shown as *n8n* on the old phone):
   - URL: `https://soupresso.vercel.app/api/bkash/notification`
   - Header: `Authorization` = `Bearer ` followed by the token (one space after `Bearer`, see section 0 for where to get it)
   - Leave the payload as the app's default JSON (the server reads `event_id`, `occurred_at`, `source`, `title`, `text`, `message_type`).
3. **Sources** tab:
   - *Notification access settings* → allow Message487 to read notifications.
   - **Applications**: search `merchant`, tick only **Merchant App** (`com.bKash.merchantapp`). Nothing else.
   - *Skip duplicate messages*: on.
4. **Android settings** (this is what usually breaks it): Message487 → Battery → **Unrestricted** (no battery optimisation),
   allow autostart / background activity, and lock it in the recent-apps list. Phones from Xiaomi, Oppo, Vivo, Realme
   and Samsung kill background apps otherwise.

## 2 · Test it (one real payment is enough)

1. Take a small real payment, or have someone send ৳1 to the merchant number.
2. Message487 → **Journal** → the event should show **HTTP 200** and be delivered. "Missing or invalid confirmation" means
   the server did not answer with `status: accepted` — check the URL/token.
3. In the app: **Cash in Hand → bKash** tab shows the payment as a "relay" row; the daily entry's Sales step lists it under
   *bKash payments received this day*.
4. Compare with the bKash Merchant app's own history for the same minute.

## 3 · Switching on SMS (adds TrxID, fee and real balance)

Notifications carry only the amount and sender. The bKash **SMS** also carries the TrxID, the fee and the wallet balance,
which is what lets Cash in Hand compare the books with bKash's real balance and spot cash-outs.

1. **Deploy first**: the server must have the SMS guard (it never stores OTP / PIN messages, and drops any SMS that is not
   bKash's) and the `2026-12-18-bkash-message-details` migration applied. Until then keep SMS **off**.
2. Message487 → Sources → **Incoming SMS** → on (grant the SMS permission).
   The server keeps an SMS only when its sender is exactly `bKash` or `16247`. If the first real bKash SMS does not
   appear, it was dropped because the sender label differs — the Vercel log says "sms not from bKash"; tell Claude the
   label shown in your SMS app rather than loosening the check. An SMS sender is only a label and can be forged, so
   the SMS balance is a cross-check against the books, never something that changes sales.
3. Send a small payment / do a small cash-out, then look at the Journal (HTTP 200) and the *What bKash says* card on the
   Cash in Hand bKash tab.

## If it stops again

- Journal shows events *pending*: no internet, wrong token (401), or the app was killed — open Message487, tap *Retry now*.
- Journal is empty although payments arrive: notification access was revoked (phone updates do this) — redo step 1.3.
- Payments missing for some days: nothing is lost on the books (the typed bKash amount still counts until the Reconcile →
  Confirm cutover), but the relay list for those days will be empty. Anything the Merchant app still shows in its own
  history can be added by hand.

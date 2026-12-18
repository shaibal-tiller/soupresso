// Forgiving search over the bazar catalog. An item matches on its name, its Bangla name and its hidden
// alternate names ("aliases": moida / maida / ময়দা for AP Flour), so the search box doesn't need the exact
// spelling. Pure functions — shared by the web picker and the catalog page; the Android app has a port in
// util/CatalogSearch.kt that must give the same answers (see the test cases below, copied there).

// Lowercase, no spaces or punctuation: "AP Flour (Moyda)" -> "apflourmoyda".
export function normalizeForSearch(s) {
  return String(s ?? '').normalize('NFC').toLowerCase().replace(/[\s\-_.,/()&'"+]+/g, '');
}

function wordsOf(s) {
  return String(s ?? '').normalize('NFC').toLowerCase().split(/[^\p{L}\p{N}\p{M}]+/u).filter(Boolean);
}

// True when a and b differ by at most one inserted, deleted or substituted letter.
export function withinOneEdit(a, b) {
  if (a === b) return true;
  const la = a.length, lb = b.length;
  if (Math.abs(la - lb) > 1) return false;
  let i = 0;
  while (i < la && i < lb && a[i] === b[i]) i++;
  if (la === lb) return a.slice(i + 1) === b.slice(i + 1); // one substitution
  return la < lb ? a.slice(i) === b.slice(i + 1) : a.slice(i + 1) === b.slice(i); // one insertion / deletion
}

// A typo is only forgiven on words of 4+ letters — "oil" must not match "oat".
function fuzzyWord(queryWord, fieldWords) {
  if (queryWord.length < 4) return false;
  return fieldWords.some((w) => w.length >= 4 && withinOneEdit(queryWord, w));
}

// Cleans an alias list typed by a person (or arriving from the API) into a tidy array: trimmed, no blanks,
// no duplicates (case-insensitive), at most 20 of at most 60 characters. Accepts an array or "a, b, c".
export function cleanAliases(input) {
  const list = Array.isArray(input) ? input : String(input ?? '').split(/[,\n،;]+/);
  const seen = new Set();
  const out = [];
  for (const raw of list) {
    const a = String(raw ?? '').trim().slice(0, 60);
    const key = a.normalize('NFC').toLowerCase();
    if (!a || seen.has(key)) continue;
    seen.add(key);
    out.push(a);
    if (out.length >= 20) break;
  }
  return out;
}

// How well one text field answers the query: 0 = not at all, higher = better.
function fieldScore(text, qNorm, qWords, weight) {
  const n = normalizeForSearch(text);
  if (!n) return 0;
  if (n === qNorm) return 100 * weight;
  if (n.startsWith(qNorm)) return 80 * weight;
  if (n.includes(qNorm)) return 60 * weight;
  const fw = wordsOf(text);
  if (qWords.length && qWords.every((w) => fw.some((x) => x.startsWith(w)) || fuzzyWord(w, fw))) return 40 * weight;
  return 0;
}

// Score of an item for a search term; 0 means "doesn't match". Name counts most, then Bangla name, then aliases.
export function matchScore(item, term) {
  const qNorm = normalizeForSearch(term);
  if (!qNorm) return 0;
  const qWords = wordsOf(term);
  const aliases = item.aliases || [];
  let best = Math.max(
    fieldScore(item.name, qNorm, qWords, 1),
    fieldScore(item.name_bn ?? item.nameBn, qNorm, qWords, 0.9),
    ...aliases.map((a) => fieldScore(a, qNorm, qWords, 0.85)),
  );
  if (best === 0 && qWords.length > 1) {
    // "moida flour": each word may be found in a different field (name has "Flour", an alias has "moida")
    const allWords = [item.name, item.name_bn ?? item.nameBn, ...aliases].flatMap(wordsOf);
    if (qWords.every((w) => allWords.some((x) => x.startsWith(w)) || fuzzyWord(w, allWords))) best = 20;
  }
  return best;
}

// Items that match, best first; items with equal scores keep their original (catalog) order.
export function searchCatalog(items, term) {
  return items
    .map((item, index) => ({ item, index, score: matchScore(item, term) }))
    .filter((r) => r.score > 0)
    .sort((a, b) => b.score - a.score || a.index - b.index)
    .map((r) => r.item);
}

// The one item the term names exactly (name, Bangla name or alias, ignoring case/spaces/punctuation), or null.
// Used so "Add" after typing "moida" picks AP Flour instead of creating a second flour item.
export function findExactItem(items, term) {
  const q = normalizeForSearch(term);
  if (!q) return null;
  return items.find((i) =>
    normalizeForSearch(i.name) === q ||
    normalizeForSearch(i.name_bn ?? i.nameBn) === q ||
    (i.aliases || []).some((a) => normalizeForSearch(a) === q)
  ) || null;
}

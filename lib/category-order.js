// Merges the order a client sends with the categories that exist, giving the full new order (ids, first to last).
//  - ids that don't exist (deleted meanwhile) are ignored; duplicates and junk are dropped;
//  - categories the client didn't list (created on another device meanwhile) keep their current relative order and
//    go after the listed ones, so a stale list never scrambles them or sends them to the top.
export function mergeCategoryOrder(existingIds, wantedRaw) {
  const existing = existingIds.map(Number);
  const known = new Set(existing);
  const wanted = [];
  for (const raw of Array.isArray(wantedRaw) ? wantedRaw : []) {
    const id = Number(raw);
    if (Number.isInteger(id) && id > 0 && known.has(id) && !wanted.includes(id)) wanted.push(id);
  }
  const listed = new Set(wanted);
  return [...wanted, ...existing.filter((id) => !listed.has(id))];
}

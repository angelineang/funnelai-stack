export function moveItem<T>(rows: T[], index: number, dir: -1 | 1) {
  const next = index + dir;
  if (next < 0 || next >= rows.length) return rows;
  const copy = rows.slice();
  const item = copy[index];
  copy[index] = copy[next];
  copy[next] = item;
  return copy;
}

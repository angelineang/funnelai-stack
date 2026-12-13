export function moveItem<T>(rows: T[], index: number, dir: -1 | 1) {
  const next = index + dir;
  if (next < 0 || next >= rows.length) return rows;
  const copy = rows.slice();
  const item = copy[index];
  copy[index] = copy[next];
  copy[next] = item;
  return copy;
}

/** Move the item at fromIndex to toIndex (for drag-and-drop reorder). */
export function reorderItem<T>(rows: T[], fromIndex: number, toIndex: number) {
  if (fromIndex === toIndex) return rows;
  if (fromIndex < 0 || fromIndex >= rows.length) return rows;
  if (toIndex < 0 || toIndex >= rows.length) return rows;
  const copy = rows.slice();
  const [item] = copy.splice(fromIndex, 1);
  copy.splice(toIndex, 0, item);
  return copy;
}

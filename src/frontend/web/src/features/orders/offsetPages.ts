/** One page of a list paged by offset, which says whether more follow it (ADR-235). */
export interface OffsetPage {
  /** Whether more rows follow this page. */
  readonly more: boolean
}

/**
 * Returns the offset of the page after the ones already read, while the last says more follow: the
 * number of rows the core has answered, a row answered twice counted twice. A row added or moved in
 * between shifts those after it, so a page may repeat or skip one (ADR-235 decision 4).
 *
 * @param last the page read last
 * @param pages every page read so far, the last included
 * @param rowsOf a page's rows
 * @returns the next page's offset, or `undefined` once no more follow
 */
export function nextOffset<P extends OffsetPage>(
  last: P,
  pages: readonly P[],
  rowsOf: (page: P) => readonly unknown[],
): number | undefined {
  return last.more ? pages.reduce((read, page) => read + rowsOf(page).length, 0) : undefined
}

/**
 * Returns the rows of the pages read so far, one for each ID, in the order the IDs were first
 * answered, each as it was answered last. A row added between two reads pushes the last one of a
 * page onto the next page too, and two rows of one ID would confuse React's keys
 * (ADR-235 decision 4).
 *
 * @param rows the pages' rows, in order
 * @param idOf a row's ID
 * @returns one row per ID
 */
export function removeDuplicateRows<R>(rows: readonly R[], idOf: (row: R) => string): readonly R[] {
  const byId = new Map(rows.map((row) => [idOf(row), row]))
  return [...byId.values()]
}

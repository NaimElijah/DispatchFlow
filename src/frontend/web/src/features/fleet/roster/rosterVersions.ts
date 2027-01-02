/**
 * The versions that this screen's own changes moved a date's roster through. The `ETag` a change
 * answers belongs to a row that was at the version the change sent, and to no other: only then did
 * nothing else change in between (ADR-227). A fill is never recorded, because it sends no version.
 */
export interface RosterVersions {
  /** The version that a row at `etag` sends: its own, moved on by the changes sent from there. */
  readonly latestFrom: (etag: string | null) => string | null
  /** Records that a change sent `sent`, `null` for a date with no roster yet, and was answered `next`. */
  readonly recordNextVersion: (sent: string | null, next: string) => void
}

/** Creates an empty record of the versions of one date's roster. */
export function createRosterVersions(): RosterVersions {
  const nextOf = new Map<string | null, string>()
  return {
    latestFrom: (etag) => {
      let latest = etag
      for (let next = nextOf.get(latest); next !== undefined; next = nextOf.get(latest)) {
        latest = next
      }
      return latest
    },
    recordNextVersion: (sent, next) => {
      // A change that left the version as it was would lead back to itself for ever.
      if (sent !== next) {
        nextOf.set(sent, next)
      }
    },
  }
}

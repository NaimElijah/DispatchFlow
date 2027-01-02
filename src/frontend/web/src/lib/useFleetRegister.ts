import type { components } from '@dispatchflow/api-client'
import { queryOptions, useQuery } from '@tanstack/react-query'
import { requireAnswer, requireBody, isBug, type Answer, type ReadOptions } from './coreCalls.ts'
import { coreClient } from './coreClient.ts'

/** The company's depots and vehicles, retired ones included. */
export type FleetRegister = components['schemas']['FleetRegister']

/** The register with the version a change of it sends back (BR-76). */
export interface VersionedFleetRegister {
  readonly register: FleetRegister
  /** The register's `ETag`, or `null` before its first depot, when it has no version yet. */
  readonly etag: string | null
}

/** The register's place in the query cache, for a save to have it read again. */
export const fleetRegisterQueryKey = ['fleet', 'register'] as const

/** The one read of the register. The cache holds the whole answer, as `requireAnswer` gives it. */
const registerQuery = queryOptions({
  queryKey: fleetRegisterQueryKey,
  queryFn: async ({ signal }): Promise<Answer<FleetRegister>> =>
    requireAnswer(await coreClient.GET('/fleet/register', { signal })),
  throwOnError: isBug,
})

/**
 * Reads the fleet register, for the screens that name or choose its vehicles and depots without
 * changing them, such as a plan's, which gives them by ID alone (FR-56). It lists retired ones too,
 * so an earlier plan's vehicles keep their names.
 *
 * @param options `enabled: false` waits, and sends nothing
 */
export function useFleetRegister({ enabled = true }: ReadOptions = {}) {
  return useQuery({ ...registerQuery, select: requireBody, enabled })
}

const withVersion = (answer: Answer<FleetRegister>): VersionedFleetRegister => ({
  register: requireBody(answer),
  etag: answer.etag,
})

/**
 * Reads the fleet register with its version, for the screens that change it: each depot's and
 * vehicle's save sends the register's version that its form holds (BR-76, ADR-227). It is the same
 * read, and the same cache entry, as {@link useFleetRegister}.
 */
export function useVersionedFleetRegister() {
  return useQuery({ ...registerQuery, select: withVersion })
}

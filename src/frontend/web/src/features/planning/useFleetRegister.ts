import type { components } from '@dispatchflow/api-client'
import { useQuery } from '@tanstack/react-query'
import { answerOf, bodyOf, isBug, type Answer, type ReadOptions } from '../../lib/coreCalls.ts'
import { coreClient } from '../../lib/coreClient.ts'

/** The company's depots and vehicles, retired ones included. */
export type FleetRegister = components['schemas']['FleetRegister']

/**
 * Reads the fleet register, for the names of the vehicles and depots a plan gives by ID alone
 * (FR-56). It lists retired ones too, so an earlier plan's vehicles keep their names.
 *
 * The cache holds the whole answer, with the register's `ETag`, as every query does (`answerOf`): the
 * fleet's own screens read the register for the version their next save sends.
 *
 * @param options `enabled: false` waits, and sends nothing
 */
export function useFleetRegister({ enabled = true }: ReadOptions = {}) {
  return useQuery({
    queryKey: ['fleet', 'register'],
    queryFn: async ({ signal }): Promise<Answer<FleetRegister>> =>
      answerOf(await coreClient.GET('/fleet/register', { signal })),
    select: bodyOf,
    enabled,
    throwOnError: isBug,
  })
}

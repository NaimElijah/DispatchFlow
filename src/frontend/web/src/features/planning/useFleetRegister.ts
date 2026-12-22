import type { components } from '@dispatchflow/api-client'
import { useQuery } from '@tanstack/react-query'
import { answerOf } from '../../lib/coreCalls.ts'
import { coreClient } from '../../lib/coreClient.ts'
import { bodyOf, isBug, type ReadOptions } from './planQueries.ts'

/** The company's depots and vehicles, retired ones included. */
export type FleetRegister = components['schemas']['FleetRegister']

/**
 * Reads the fleet register, for the names of the vehicles and depots a plan gives by ID alone
 * (FR-56). It lists retired ones too, so an earlier plan's vehicles keep their names.
 */
export function useFleetRegister({ enabled = true }: ReadOptions = {}) {
  return useQuery({
    queryKey: ['fleet', 'register'],
    queryFn: async ({ signal }): Promise<FleetRegister> =>
      bodyOf(answerOf(await coreClient.GET('/fleet/register', { signal }))),
    enabled,
    throwOnError: isBug,
  })
}

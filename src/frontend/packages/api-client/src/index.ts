/**
 * The one way both apps reach the core (TS §10, ADR-161): the types generated from
 * `contracts/client-api/v1` and a client over them. The types are generated at setup and before
 * every check, never committed.
 *
 * Only the web app uses it so far: the phone app takes it once it joins the pnpm workspace.
 *
 * @module @dispatchflow/api-client
 */
export {
  createCoreClient,
  type AppName,
  type CoreClient,
  type CoreClientOptions,
} from './client.ts'
export type { components, operations, paths } from './generated/client-api.ts'
export {
  PARAMETER_PLACES,
  PROBLEM_CODE_PATTERN,
  TRACE_ID_PATTERN,
  type Problem,
  type ProblemItem,
  type ProblemParameter,
} from './problems.ts'

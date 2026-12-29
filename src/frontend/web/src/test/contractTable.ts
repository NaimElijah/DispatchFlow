import contract from '../../../../../contracts/client-api/v1/openapi.yaml?raw'

/**
 * The codes a table in the contract lists, for a value whose generated type is a plain string
 * because its list may grow (ADR-155): the first column of the table under one schema.
 *
 * @param schema the schema whose description holds the table, such as `SolveFailed`
 */
export function codesInContractTable(schema: string): string[] {
  const described =
    new RegExp(`^ {4}${schema}:\\r?\\n(?:(?: {5,}.*)?\\r?\\n)+`, 'm').exec(contract)?.[0] ?? ''
  return [...described.matchAll(/^\s+\| `([A-Z][A-Z0-9_]*)` \|/gm)].map((row) => row[1])
}

/**
 * The codes the table of one of an operation's answers lists, such as the rules a `422` names: the
 * first column of the table in that answer's description.
 *
 * @param operationId the operation, such as `registerCustomer`
 * @param status the answer whose description holds the table, such as `'422'`
 */
export function codesInOperationTable(operationId: string, status: string): string[] {
  const start = contract.indexOf(`operationId: ${operationId}\n`)
  if (start < 0) {
    return []
  }
  const next = contract.indexOf('operationId: ', start + 1)
  const operation = contract.slice(start, next < 0 ? undefined : next)
  const answer =
    new RegExp(`^( +)'${status}':\\r?\\n(?:\\1 .*\\r?\\n|\\r?\\n)+`, 'm').exec(operation)?.[0] ?? ''
  return [...answer.matchAll(/^\s+\| `([A-Z][A-Z0-9_]*)` \|/gm)].map((row) => row[1])
}

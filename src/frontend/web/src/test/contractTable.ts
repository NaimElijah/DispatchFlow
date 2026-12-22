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
  return [...described.matchAll(/^\s+\| `([A-Z_]+)` \|/gm)].map((row) => row[1])
}

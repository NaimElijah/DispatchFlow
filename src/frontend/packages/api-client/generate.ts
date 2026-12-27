/**
 * Writes `src/generated/client-api.ts` from `contracts/client-api/v1` (ADR-161), through
 * openapi-typescript's Node API rather than its command line, for one reason: the command line
 * types a `format: binary` property as `string`, which a browser's `File` is not, so an upload
 * would need a cast. Here such a property is a `Blob`, which a `File` is (ADR-162 decision 8). The
 * types are otherwise the command line's with `--immutable`, its header included.
 *
 * Run by `pnpm run gen`, which `just web-gen` calls. Node runs it as it stands: it strips the types.
 *
 * @throws Error when the contract can't be read or holds what openapi-typescript refuses, as the
 *     command line does
 */
import { mkdir, writeFile } from 'node:fs/promises'
import openapiTS, { astToString, COMMENT_HEADER } from 'openapi-typescript'
import ts from 'typescript'

const CONTRACT = new URL('../../../../contracts/client-api/v1/openapi.yaml', import.meta.url)
const OUTPUT = new URL('src/generated/client-api.ts', import.meta.url)

const BLOB = ts.factory.createTypeReferenceNode(ts.factory.createIdentifier('Blob'))
const NULL = ts.factory.createLiteralTypeNode(ts.factory.createNull())

const ast = await openapiTS(CONTRACT, {
  immutable: true,
  transform(schemaObject) {
    if (schemaObject.format !== 'binary') {
      return undefined
    }
    return schemaObject.nullable === true ? ts.factory.createUnionTypeNode([BLOB, NULL]) : BLOB
  },
})

await mkdir(new URL('.', OUTPUT), { recursive: true })
await writeFile(OUTPUT, `${COMMENT_HEADER}${astToString(ast)}`, 'utf8')

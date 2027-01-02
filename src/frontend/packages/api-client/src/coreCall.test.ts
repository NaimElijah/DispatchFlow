import { expectTypeOf, test } from 'vitest'
import { createCoreClient } from './client.ts'
import type { CoreAnswer } from './coreCall.ts'
import type { components, paths } from './generated/client-api.ts'
import type { Problem } from './problems.ts'

// Every check here is a type's: `tsc -b`, the package's build, makes them, and `vitest run` doesn't.
// No call is sent, since none of the functions below is ever run.

type Schemas = components['schemas']

const ID = '0194d6f0-0000-7000-8000-000000000001'
const date = '2030-01-01'
const core = createCoreClient({
  origin: 'http://core.test',
  fetch: (request) => fetch(request),
  app: 'web',
  version: '1.4.0',
})

/** What tells an answered success from a refusal, and a refusal from a success. */
type Success = { readonly error?: undefined }
type Refusal = { readonly data?: undefined }

/** The JSON body the contract gives a response, looked up in the generated types. */
type JsonOf<TResponse> = TResponse extends {
  readonly content: { readonly 'application/json': infer TBody }
}
  ? TBody
  : undefined

/** Whether two types are the same, `readonly` included. */
type AreSame<TOne, TOther> =
  (<T>() => T extends TOne ? 1 : 2) extends <T>() => T extends TOther ? 1 : 2 ? true : false

/** Whether the client types an operation's success as the contract does. */
type IsTypedAsTheContract<TOperation extends { readonly responses: unknown }> = AreSame<
  Extract<CoreAnswer<TOperation, undefined>, Success>['data'],
  JsonOf<TOperation['responses'][keyof TOperation['responses'] & (200 | 201 | 202 | 204)]>
>

/** Whether every refusal an operation declares has the body the client types it with, a `Problem`. */
type IsRefusedWithAProblem<TOperation extends { readonly responses: unknown }> =
  TOperation['responses'] extends infer TResponses
    ? AreSame<
        {
          [TStatus in keyof TResponses]: TResponses[TStatus] extends {
            readonly content: infer TContent
          }
            ? TContent[keyof TContent]
            : never
        }[Exclude<keyof TResponses, 200 | 201 | 202 | 204 | 304>],
        Problem
      >
    : never

/** Every operation of the contract with a refusal that has another body. */
type OtherwiseRefusedOperations = {
  [TPath in keyof paths]: {
    [TMethod in keyof paths[TPath]]-?: paths[TPath][TMethod] extends { readonly responses: unknown }
      ? IsRefusedWithAProblem<paths[TPath][TMethod]> extends true
        ? never
        : [TPath, TMethod]
      : never
  }[keyof paths[TPath]]
}[keyof paths]

/** Every operation of the contract whose success the client types in another way. */
type MistypedOperations = {
  [TPath in keyof paths]: {
    [TMethod in keyof paths[TPath]]-?: paths[TPath][TMethod] extends { readonly responses: unknown }
      ? IsTypedAsTheContract<paths[TPath][TMethod]> extends true
        ? never
        : [TPath, TMethod]
      : never
  }[keyof paths[TPath]]
}[keyof paths]

test('GivenEveryOperationOfTheContract_WhenItsAnswerIsTyped_ThenItIsTheContractsOwnType', () => {
  expectTypeOf<MistypedOperations>().toEqualTypeOf<never>()
})

test('GivenEveryOperationOfTheContract_WhenItIsRefused_ThenItsBodyIsAProblem', () => {
  expectTypeOf<OtherwiseRefusedOperations>().toEqualTypeOf<never>()
})

test('GivenACallAnsweredWithAList_WhenItsTypeIsRead_ThenItIsTheContractsReadOnlyList', () => {
  expectTypeOf(() => core.GET('/customers/flagged'))
    .returns.resolves.extract<Success>()
    .toHaveProperty('data')
    .toEqualTypeOf<Schemas['FlaggedCustomers']>()
  expectTypeOf(() => core.GET('/plans', { params: { query: { date } } }))
    .returns.resolves.extract<Success>()
    .toHaveProperty('data')
    .toEqualTypeOf<Schemas['DatePlans']>()
  expectTypeOf(() => core.GET('/plans/{planId}', { params: { path: { planId: ID } } }))
    .returns.resolves.extract<Success>()
    .toHaveProperty('data')
    .toEqualTypeOf<Schemas['PlanWorkspace']>()
})

test('GivenACallAnsweredWithNoList_WhenItsTypeIsRead_ThenItIsStillTheContracts', () => {
  expectTypeOf(() => core.POST('/plans', { body: { date } }))
    .returns.resolves.extract<Success>()
    .toHaveProperty('data')
    .toEqualTypeOf<Schemas['OpenedPlan']>()
  // A 204 has no body.
  expectTypeOf((body: Schemas['ChangeDepotRequest']) =>
    core.PUT('/fleet/depots/{depotId}', {
      params: { path: { depotId: ID }, header: { 'If-Match': '"0"' } },
      body,
    }),
  )
    .returns.resolves.extract<Success>()
    .toHaveProperty('data')
    .toEqualTypeOf<undefined>()
})

test('GivenACallReadAsAFile_WhenItsTypeIsRead_ThenItIsTheFile', () => {
  expectTypeOf(() => core.GET('/customers/flagged', { parseAs: 'blob' }))
    .returns.resolves.extract<Success>()
    .toHaveProperty('data')
    .toEqualTypeOf<Blob>()
})

test('GivenARefusedCall_WhenItsTypeIsRead_ThenTheErrorIsTheProblemWithItsListOfItems', () => {
  expectTypeOf(() => core.GET('/customers/flagged'))
    .returns.resolves.extract<Refusal>()
    .toHaveProperty('error')
    .toEqualTypeOf<Problem>()
})

test('GivenACallTheContractDoesNotAllow_WhenItIsWritten_ThenItDoesNotCompile', () => {
  const refusedByTheCompiler = [
    // @ts-expect-error a path the contract doesn't have
    () => core.GET('/nowhere'),
    // @ts-expect-error a path the contract has, with a method it doesn't
    () => core.POST('/customers/flagged'),
    // @ts-expect-error the date is required
    () => core.GET('/plans'),
    // @ts-expect-error the path value is required
    () => core.GET('/plans/{planId}', {}),
    // @ts-expect-error the path value is a text
    () => core.GET('/plans/{planId}', { params: { path: { planId: 7 } } }),
    // @ts-expect-error the body is required
    () => core.POST('/plans'),
    // @ts-expect-error the body has no `day`, and needs a `date`
    () => core.POST('/plans', { body: { day: date } }),
  ]

  expectTypeOf(refusedByTheCompiler).toBeArray()
})

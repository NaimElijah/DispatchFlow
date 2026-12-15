import type { components } from '@dispatchflow/api-client'
import { screen, waitFor } from '@testing-library/react'
import { userEvent } from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { describe, expect, test, vi } from 'vitest'
import { renderComponent } from '../test/renderComponent.tsx'
import { server } from '../test/server.ts'
import type { Answer } from './coreCalls.ts'
import { coreClient } from './coreClient.ts'
import { useVersionedSave, type VersionedSaveOptions } from './versionedSave.ts'

type RequestSolveRequest = components['schemas']['RequestSolveRequest']
type RequestedSolve = components['schemas']['RequestedSolve']

const PLAN_ID = '0194d6f0-0000-7000-8000-000000000001'
const JOB_ID = '0194d6f0-0000-7000-8000-000000000002'
const PLAN_ETAG = '"3"'

interface SaveProbeProps {
  readonly send: VersionedSaveOptions<object, unknown>['send']
  readonly onFailed: (error: unknown) => void
}

/** A button that saves through `useVersionedSave` and reports how the save failed. */
function SaveProbe({ send, onFailed }: SaveProbeProps) {
  const save = useVersionedSave({ send })
  return (
    <button
      type="button"
      onClick={() => void save.mutateAsync({ body: {}, etag: null }).catch(onFailed)}
    >
      Save
    </button>
  )
}

interface SolveProbeProps {
  readonly onSaved: (saved: Answer<RequestedSolve>) => void
}

/**
 * A solve requested as a screen would: `requestSolve` requires `If-Match`, so the hook is told the
 * view always has a version, and hands over headers the operation takes as they are.
 */
function useSolve(onSaved?: (saved: Answer<RequestedSolve>) => void) {
  return useVersionedSave<RequestSolveRequest, RequestedSolve, string>({
    send: (body, headers) =>
      coreClient.POST('/plans/{planId}/solves', {
        params: { path: { planId: PLAN_ID }, header: headers },
        body,
      }),
    onSaved,
  })
}

/** A button that requests a solve. */
function SolveProbe({ onSaved }: SolveProbeProps) {
  const solve = useSolve(onSaved)
  return (
    <button type="button" onClick={() => solve.mutate({ body: {}, etag: PLAN_ETAG })}>
      Solve
    </button>
  )
}

describe('useVersionedSave', () => {
  test('GivenAnOperationThatRequiresIfMatch_WhenSavedThroughTheClient_ThenItSendsTheViewsVersion', async () => {
    const user = userEvent.setup()
    const preconditions: [string | null, string | null][] = []
    server.use(
      http.post('/api/v1/plans/:planId/solves', ({ request }) => {
        preconditions.push([request.headers.get('If-Match'), request.headers.get('If-None-Match')])
        // As the contract's 202 answers: the job's Location, and no ETag, since the plan's
        // version moved and the plan is read again before its next change.
        return HttpResponse.json(
          { jobId: JOB_ID },
          {
            status: 202,
            headers: {
              Location: `/api/v1/solve-jobs/${JOB_ID}`,
              'Cache-Control': 'no-store, no-transform',
            },
          },
        )
      }),
    )
    const onSaved = vi.fn()
    renderComponent(<SolveProbe onSaved={onSaved} />)

    await user.click(screen.getByRole('button', { name: 'Solve' }))

    await waitFor(() => expect(onSaved).toHaveBeenCalledOnce())
    expect(onSaved.mock.calls[0][0]).toEqual({ data: { jobId: JOB_ID }, etag: null })
    expect(preconditions).toEqual([[PLAN_ETAG, null]])
  })

  test('GivenAViewThatAlwaysHasAVersion_WhenTypeChecked_ThenANullETagAndEitherHeaderAreRefused', () => {
    // `tsc -b` checks the two `@ts-expect-error` lines, which fail it once they compile; neither
    // hook runs.
    function useNullETag() {
      const solve = useSolve()
      // @ts-expect-error A view that always has a version never sends `If-None-Match: *`.
      return () => solve.mutate({ body: {}, etag: null })
    }
    function useEitherHeader() {
      return useVersionedSave<RequestSolveRequest, RequestedSolve>({
        send: (body, headers) =>
          coreClient.POST('/plans/{planId}/solves', {
            // @ts-expect-error The default ETag may be null, and requestSolve requires If-Match.
            params: { path: { planId: PLAN_ID }, header: headers },
            body,
          }),
      })
    }

    expect([useNullETag, useEitherHeader]).toHaveLength(2)
  })

  test('GivenASendWithABugThatThrowsATypeError_WhenSaving_ThenItFailsAsItselfAndNotAsUnreachable', async () => {
    const user = userEvent.setup()
    const bug = new TypeError("Cannot read properties of undefined (reading 'id')")
    const onFailed = vi.fn()
    renderComponent(
      <SaveProbe
        send={() => {
          throw bug
        }}
        onFailed={onFailed}
      />,
    )

    await user.click(screen.getByRole('button', { name: 'Save' }))

    await waitFor(() => expect(onFailed).toHaveBeenCalledOnce())
    expect(onFailed).toHaveBeenCalledWith(bug)
  })

  test('GivenASendThatThrowsAnyOtherError_WhenSaving_ThenItFailsAsItself', async () => {
    const user = userEvent.setup()
    const bug = new Error('A bug in the screen')
    const onFailed = vi.fn()
    renderComponent(<SaveProbe send={() => Promise.reject(bug)} onFailed={onFailed} />)

    await user.click(screen.getByRole('button', { name: 'Save' }))

    await waitFor(() => expect(onFailed).toHaveBeenCalledOnce())
    expect(onFailed).toHaveBeenCalledWith(bug)
  })
})

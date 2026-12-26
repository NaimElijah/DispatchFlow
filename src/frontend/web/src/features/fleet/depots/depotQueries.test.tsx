import { screen, waitFor } from '@testing-library/react'
import { userEvent } from '@testing-library/user-event'
import { HttpResponse } from 'msw/http'
import { expect, test, vi } from 'vitest'
import { depotIdOf, startFleetCore } from '../../../test/fleetCore.ts'
import { renderComponent } from '../../../test/renderComponent.tsx'
import { useChangeDepot } from './depotQueries.ts'

const NORTH = { depotId: depotIdOf(1), name: 'North depot', active: true }

/** A button that changes a depot's name and hours, and reports how the save failed. */
function ChangeProbe({ onFailed }: { readonly onFailed: (error: unknown) => void }) {
  const change = useChangeDepot(() => undefined)
  const body = {
    depotId: NORTH.depotId,
    details: { name: 'Main depot' },
    hours: { hours: { opens: '06:00', closes: '20:00' } },
  }
  return (
    <button
      type="button"
      onClick={() => void change.mutateAsync({ body, etag: '"5"' }).catch(onFailed)}
    >
      Change
    </button>
  )
}

test('GivenAFirstAnswerWithNoETag_WhenBothPartsChange_ThenTheSaveFailsAndTheHoursAreNotSent', async () => {
  const user = userEvent.setup()
  const core = startFleetCore({ depots: [NORTH] })
  core.answerNext('changeDepot', () => new HttpResponse(null, { status: 204 }))
  const onFailed = vi.fn()
  renderComponent(<ChangeProbe onFailed={onFailed} />)

  await user.click(screen.getByRole('button', { name: 'Change' }))

  await waitFor(() => expect(onFailed).toHaveBeenCalledTimes(1))
  expect(String(onFailed.mock.calls[0][0])).toContain('no ETag')
  expect(core.writes.map(({ operation }) => operation)).toEqual(['changeDepot'])
})

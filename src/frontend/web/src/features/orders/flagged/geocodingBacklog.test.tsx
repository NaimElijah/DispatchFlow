import { act, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw/http'
import { describe, expect, onTestFinished, test, vi } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { server } from '../../../test/server.ts'
import {
  BACKLOG_READ_INTERVAL_MS,
  type FlaggedCustomer,
  type GeocodingBacklog,
} from './flaggedQueries.ts'

const PAGE = '/customers/flagged'
const NONE_WAITING = 'No lookups waiting'

const DANA: FlaggedCustomer = {
  customerId: '0190a5e2-0000-7000-8000-000000000001',
  name: 'Dana Levi',
  address: 'Herzl 5, Be’er Sheva',
  flags: ['NO_MATCH'],
  etag: '"0"',
}

/** A core whose outbox and flagged list a test changes, counting the reads of each. */
function startCore(backlog: GeocodingBacklog, customers: readonly FlaggedCustomer[] = []) {
  const core = {
    backlog,
    customers,
    /** Whether the backlog's read fails, as a core's own unexpected error. */
    isBacklogFailing: false,
    /** Whether the core refuses the backlog's read. */
    isBacklogRefused: false,
    /** What the backlog's answer waits for. */
    backlogGate: Promise.resolve(),
    /** What the list's answer waits for. */
    listGate: Promise.resolve(),
    backlogReads: 0,
    listReads: 0,
  }
  server.use(
    http.get('/api/v1/customers/geocoding-backlog', async () => {
      core.backlogReads += 1
      await core.backlogGate
      if (core.isBacklogRefused) {
        return problem(403, 'ACCESS_DENIED')
      }
      return core.isBacklogFailing
        ? problem(500, 'UNEXPECTED_ERROR')
        : HttpResponse.json(core.backlog)
    }),
    http.get('/api/v1/customers/flagged', async () => {
      core.listReads += 1
      await core.listGate
      return HttpResponse.json({ customers: core.customers })
    }),
  )
  return core
}

function problem(status: number, code: string) {
  return HttpResponse.json(
    {
      type: 'about:blank',
      title: 'Failed',
      status,
      code,
      params: {},
      traceId: '4bf92f3577b34da6a3ce929d0e0e4736',
    },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  )
}

/** A gate that holds answers back until it is opened. */
function closedGate(): { readonly gate: Promise<void>; readonly open: () => void } {
  let open: () => void = () => undefined
  const gate = new Promise<void>((resolve) => {
    open = resolve
  })
  return { gate, open }
}

/**
 * Fakes the clock, which also runs on by itself at the real one's pace, so the requests' own timers
 * and Testing Library's waiting still work.
 */
function fakeTheClock(): void {
  vi.useFakeTimers({
    toFake: ['Date', 'setTimeout', 'clearTimeout', 'setInterval', 'clearInterval'],
    shouldAdvanceTime: true,
  })
  onTestFinished(() => void vi.useRealTimers())
}

/** Moves the clock to the next read of the backlog, and lets what it started finish rendering. */
async function passOneInterval(): Promise<void> {
  await act(() => vi.advanceTimersByTimeAsync(BACKLOG_READ_INTERVAL_MS))
}

describe('the line of lookups waiting', () => {
  test('GivenTheCapReached_WhenTheListLoads_ThenItSaysLookupsWaitForTomorrow', async () => {
    startCore({ waiting: 4, capReached: true })

    renderApp({ path: PAGE })

    const line = await screen.findByText(
      "4 lookups waiting. Today's limit of lookups is reached, so they wait until tomorrow.",
    )
    expect(line.getAttribute('role')).toBe('status')
  })

  test('GivenNoLookupWaiting_WhenTheListLoads_ThenTheBacklogLineSaysNoLookupsWait', async () => {
    startCore({ waiting: 0, capReached: false })

    renderApp({ path: PAGE })

    expect(await screen.findByText(NONE_WAITING)).toBeDefined()
  })

  test('GivenTheCapReachedByTheLastLookup_WhenTheListLoads_ThenItSaysOnlyThatNoneWait', async () => {
    startCore({ waiting: 0, capReached: true })

    renderApp({ path: PAGE })

    expect(await screen.findByText(NONE_WAITING)).toBeDefined()
    expect(screen.queryByText(/tomorrow/)).toBeNull()
  })

  test.each([
    { language: 'en', waiting: 1, capReached: false, text: '1 lookup waiting' },
    { language: 'en', waiting: 2, capReached: false, text: '2 lookups waiting' },
    { language: 'en', waiting: 4, capReached: false, text: '4 lookups waiting' },
    {
      language: 'en',
      waiting: 1,
      capReached: true,
      text: "1 lookup waiting. Today's limit of lookups is reached, so it waits until tomorrow.",
    },
    { language: 'he', waiting: 0, capReached: false, text: 'אין איתורי כתובות שממתינים' },
    { language: 'he', waiting: 1, capReached: false, text: 'איתור כתובת אחד ממתין' },
    { language: 'he', waiting: 2, capReached: false, text: 'שני איתורי כתובות ממתינים' },
    { language: 'he', waiting: 4, capReached: false, text: '4 איתורי כתובות ממתינים' },
    {
      language: 'he',
      waiting: 4,
      capReached: true,
      text: '4 איתורי כתובות ממתינים. מכסת האיתורים להיום נוצלה, ולכן הם ימתינו עד מחר.',
    },
  ])(
    'GivenABacklog_WhenTheListLoads_ThenTheLineCountsIt ($language, $waiting, cap $capReached)',
    async ({ language, waiting, capReached, text }) => {
      localStorage.setItem(LANGUAGE_STORAGE_KEY, language)
      startCore({ waiting, capReached })

      renderApp({ path: PAGE })

      expect(await screen.findByText(text)).toBeDefined()
    },
  )
})

describe('the line and the list together', () => {
  test('GivenALookupWaiting_WhenItEndsAndFlagsItsCustomer_ThenTheListShowsThemOnceNoneWait', async () => {
    fakeTheClock()
    const core = startCore({ waiting: 1, capReached: false })
    renderApp({ path: PAGE })
    await screen.findByText('1 lookup waiting')
    expect(await screen.findByText('No customer has a flagged address.')).toBeDefined()

    core.backlog = { waiting: 0, capReached: false }
    core.customers = [DANA]
    const { gate, open } = closedGate()
    core.listGate = gate
    await passOneInterval()
    await waitFor(() => expect(core.listReads).toBe(2))

    // While the list is still being read, the line doesn't say that none waits.
    expect(screen.getByText('1 lookup waiting')).toBeDefined()
    open()
    await screen.findByText(NONE_WAITING)
    expect(within(screen.getByRole('table')).getByText('Dana Levi')).toBeDefined()
  })

  test('GivenTheCountUnchanged_WhenItIsReadAgain_ThenTheListIsNot', async () => {
    fakeTheClock()
    const core = startCore({ waiting: 3, capReached: false })
    renderApp({ path: PAGE })
    await screen.findByText('3 lookups waiting')

    await passOneInterval()

    await waitFor(() => expect(core.backlogReads).toBe(2))
    expect(core.listReads).toBe(1)
  })

  test('GivenNoLookupWaiting_WhenTimePasses_ThenTheCountIsNotReadAgain', async () => {
    fakeTheClock()
    const core = startCore({ waiting: 0, capReached: false })
    renderApp({ path: PAGE })
    await screen.findByText(NONE_WAITING)

    await passOneInterval()
    await passOneInterval()

    expect(core.backlogReads).toBe(1)
  })

  test('GivenTheCountStillBeingRead_WhenThePageOpens_ThenTheListIsReadOnlyAfterIt', async () => {
    const core = startCore({ waiting: 0, capReached: false })
    const { gate, open } = closedGate()
    core.backlogGate = gate
    renderApp({ path: PAGE })
    await waitFor(() => expect(core.backlogReads).toBe(1))

    // Read beside the count, the list could miss a customer flagged just before none waited.
    expect(core.listReads).toBe(0)
    core.customers = [DANA]
    open()

    expect(await screen.findByText('Dana Levi')).toBeDefined()
  })

  test('GivenNoneWaitedWhenThePageWasLeft_WhenItOpensAgain_ThenTheOldCountIsNotShown', async () => {
    const core = startCore({ waiting: 0, capReached: false }, [DANA])
    const { router } = renderApp({ path: PAGE })
    await screen.findByText(NONE_WAITING)
    await act(() => router.navigate({ to: '/orders/import' }))
    await waitFor(() => expect(screen.queryByText(NONE_WAITING)).toBeNull())

    // A customer registered meanwhile waits for its lookup.
    core.backlog = { waiting: 1, capReached: false }
    const { gate, open } = closedGate()
    core.backlogGate = gate
    await act(() => router.navigate({ to: PAGE }))

    expect(await screen.findByText('Dana Levi')).toBeDefined()
    expect(screen.queryByText(NONE_WAITING)).toBeNull()
    open()
    expect(await screen.findByText('1 lookup waiting')).toBeDefined()
  })
})

describe('a count that cannot be read', () => {
  test('GivenTheCountFails_WhenTheListLoads_ThenTheListStillShowsAndTryAgainReadsTheCount', async () => {
    const core = startCore({ waiting: 2, capReached: false }, [DANA])
    core.isBacklogFailing = true
    renderApp({ path: PAGE })

    expect(await screen.findByText('Dana Levi')).toBeDefined()
    expect(
      await screen.findByText('The number of lookups waiting could not be read.'),
    ).toBeDefined()
    // A count that failed is not a count of none.
    expect(screen.queryByText(NONE_WAITING)).toBeNull()

    core.isBacklogFailing = false
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }))

    expect(await screen.findByText('2 lookups waiting')).toBeDefined()
    expect(screen.queryByText('The number of lookups waiting could not be read.')).toBeNull()
  })

  test('GivenALaterReadFails_WhenTheNextOnePasses_ThenTheLineShowsTheCountAgain', async () => {
    fakeTheClock()
    const core = startCore({ waiting: 2, capReached: false }, [DANA])
    renderApp({ path: PAGE })
    await screen.findByText('2 lookups waiting')

    core.isBacklogFailing = true
    await passOneInterval()
    await screen.findByText('The number of lookups waiting could not be read.')
    expect(screen.getByText('Dana Levi')).toBeDefined()

    core.isBacklogFailing = false
    core.backlog = { waiting: 1, capReached: false }
    await passOneInterval()

    expect(await screen.findByText('1 lookup waiting')).toBeDefined()
  })

  test('GivenALaterReadRefused_WhenTimePasses_ThenItIsNotSentAgain', async () => {
    fakeTheClock()
    const core = startCore({ waiting: 2, capReached: false }, [DANA])
    renderApp({ path: PAGE })
    await screen.findByText('2 lookups waiting')

    core.isBacklogRefused = true
    await passOneInterval()
    await screen.findByText('The number of lookups waiting could not be read.')
    await passOneInterval()

    expect(core.backlogReads).toBe(2)
  })
})

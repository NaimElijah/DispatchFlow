import { act, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { focusManager } from '@tanstack/react-query'
import { http, HttpResponse } from 'msw/http'
import { describe, expect, onTestFinished, test, vi } from 'vitest'
import { LANGUAGE_STORAGE_KEY } from '../../../lib/languageSetting.ts'
import { renderApp } from '../../../test/renderApp.tsx'
import { server } from '../../../test/server.ts'
import {
  BACKLOG_READ_INTERVAL_MS,
  flaggedCustomersQueryKey,
  IDLE_BACKLOG_READ_INTERVAL_MS,
  type FlaggedCustomer,
  type GeocodingBacklog,
} from './flaggedQueries.ts'

const PAGE = '/customers/flagged'
const NONE_WAITING = 'No address lookups waiting.'
const ONE_WAITING = '1 address lookup waiting. Its address may still be flagged.'
const UNREAD = 'The number of address lookups waiting could not be read.'
const TRYING_AGAIN = `${UNREAD} Trying again…`

/** What the line says while this many lookups wait, two or more. */
const waitingText = (count: number) =>
  `${count} address lookups waiting. More addresses may still be flagged.`

const DANA: FlaggedCustomer = {
  customerId: '0190a5e2-0000-7000-8000-000000000001',
  name: 'Dana Levi',
  address: 'Herzl 5, Be’er Sheva',
  flags: ['NO_MATCH'],
  etag: '"0"',
}

const AVI: FlaggedCustomer = {
  customerId: '0190a5e2-0000-7000-8000-000000000002',
  name: 'Avi Cohen',
  address: 'Rager 99, Be’er Sheva',
  flags: ['NO_MATCH'],
  etag: '"0"',
}

/**
 * A core whose outbox and flagged list a test changes, counting the reads of each. An answer says
 * what the core held when the read arrived, however long its gate holds it back.
 */
function startCore(backlog: GeocodingBacklog, customers: readonly FlaggedCustomer[] = []) {
  const core = {
    backlog,
    customers,
    /** Whether the backlog's read fails, as a core's own unexpected error. */
    isBacklogFailing: false,
    /** Whether the core refuses the backlog's read. */
    isBacklogRefused: false,
    /** How many of the backlog's first reads get no answer at all. */
    unansweredBacklogReads: 0,
    /** Whether the list's read fails, as a core's own unexpected error. */
    isListFailing: false,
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
      if (core.backlogReads <= core.unansweredBacklogReads) {
        return HttpResponse.error()
      }
      const answer = core.isBacklogRefused
        ? problem(403, 'ACCESS_DENIED')
        : core.isBacklogFailing
          ? problem(500, 'UNEXPECTED_ERROR')
          : HttpResponse.json(core.backlog)
      await core.backlogGate
      return answer
    }),
    http.get('/api/v1/customers/flagged', async () => {
      core.listReads += 1
      const answer = core.isListFailing
        ? problem(500, 'UNEXPECTED_ERROR')
        : HttpResponse.json({ customers: core.customers })
      await core.listGate
      return answer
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

/** Moves the clock on, and lets what it started finish rendering. */
async function pass(milliseconds: number): Promise<void> {
  await act(() => vi.advanceTimersByTimeAsync(milliseconds))
}

/** Moves the clock to the next read of the backlog while a lookup may end. */
const passOneInterval = () => pass(BACKLOG_READ_INTERVAL_MS)

/** Hides the browser's tab from TanStack Query, or shows it again. */
function setTabShown(isShown: boolean): void {
  onTestFinished(() => focusManager.setFocused(undefined))
  act(() => focusManager.setFocused(isShown))
}

describe('the line of lookups waiting', () => {
  test('GivenTheCapReached_WhenTheListLoads_ThenItSaysLookupsWaitForTomorrow', async () => {
    startCore({ waiting: 4, capReached: true })

    renderApp({ path: PAGE })

    const line = await screen.findByText(
      "4 address lookups waiting. Today's limit of lookups is used up, so they wait until tomorrow. Until then, a solve leaves out orders to addresses with no location.",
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
    { language: 'en', waiting: 1, capReached: false, text: ONE_WAITING },
    { language: 'en', waiting: 2, capReached: false, text: waitingText(2) },
    { language: 'en', waiting: 4, capReached: false, text: waitingText(4) },
    {
      language: 'en',
      waiting: 1,
      capReached: true,
      text: "1 address lookup waiting. Today's limit of lookups is used up, so it waits until tomorrow. Until then, a solve leaves out orders to addresses with no location.",
    },
    { language: 'he', waiting: 0, capReached: false, text: 'אין כתובות שממתינות לאיתור.' },
    {
      language: 'he',
      waiting: 1,
      capReached: false,
      text: 'כתובת אחת ממתינה לאיתור. ייתכן שגם היא תסומן.',
    },
    {
      language: 'he',
      waiting: 2,
      capReached: false,
      text: 'שתי כתובות ממתינות לאיתור. ייתכן שיסומנו כתובות נוספות.',
    },
    {
      language: 'he',
      waiting: 4,
      capReached: false,
      text: '4 כתובות ממתינות לאיתור. ייתכן שיסומנו כתובות נוספות.',
    },
    {
      language: 'he',
      waiting: 4,
      capReached: true,
      text: '4 כתובות ממתינות לאיתור. מכסת האיתורים להיום נוצלה, ולכן הן ימתינו עד מחר. עד אז, הזמנות לכתובות שאין להן מיקום לא ישובצו בחישוב המסלולים.',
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
    await screen.findByText(ONE_WAITING)
    expect(await screen.findByText('No customer has a flagged address.')).toBeDefined()

    core.backlog = { waiting: 0, capReached: false }
    core.customers = [DANA]
    const { gate, open } = closedGate()
    core.listGate = gate
    const listReads = core.listReads
    await passOneInterval()
    await waitFor(() => expect(core.listReads).toBe(listReads + 1))

    // While the list is still being read, the line doesn't say that none waits.
    expect(screen.getByText(ONE_WAITING)).toBeDefined()
    open()
    await screen.findByText(NONE_WAITING)
    expect(within(screen.getByRole('table')).getByText('Dana Levi')).toBeDefined()
  })

  test('GivenTheCountUnchanged_WhenItIsReadAgain_ThenTheListIsNot', async () => {
    fakeTheClock()
    const core = startCore({ waiting: 3, capReached: false })
    renderApp({ path: PAGE })
    await screen.findByText(waitingText(3))
    const listReads = core.listReads

    await passOneInterval()

    await waitFor(() => expect(core.backlogReads).toBe(2))
    expect(core.listReads).toBe(listReads)
  })

  test('GivenNoneWaiting_WhenALookupStarts_ThenItIsToldWithinAMinute', async () => {
    fakeTheClock()
    const core = startCore({ waiting: 0, capReached: false })
    renderApp({ path: PAGE })
    await screen.findByText(NONE_WAITING)

    // Another dispatcher registers a customer while this page stays open.
    core.backlog = { waiting: 1, capReached: false }
    await passOneInterval()
    expect(core.backlogReads).toBe(1)
    await pass(IDLE_BACKLOG_READ_INTERVAL_MS - BACKLOG_READ_INTERVAL_MS)

    expect(await screen.findByText(ONE_WAITING)).toBeDefined()
  })

  test('GivenTheLimitReached_WhenTheNextDayBegins_ThenTheLineNoLongerSaysTomorrow', async () => {
    fakeTheClock()
    const core = startCore({ waiting: 4, capReached: true })
    renderApp({ path: PAGE })
    await screen.findByText(/^4 address lookups waiting\..*until tomorrow/)

    core.backlog = { waiting: 4, capReached: false }
    // No lookup can end before the next day, so the reads are a minute apart.
    await passOneInterval()
    expect(core.backlogReads).toBe(1)
    await pass(IDLE_BACKLOG_READ_INTERVAL_MS - BACKLOG_READ_INTERVAL_MS)

    expect(await screen.findByText(waitingText(4))).toBeDefined()
  })

  test('GivenAHiddenTab_WhenTimePasses_ThenNothingIsReadUntilItShows', async () => {
    fakeTheClock()
    const core = startCore({ waiting: 3, capReached: false })
    renderApp({ path: PAGE })
    await screen.findByText(waitingText(3))
    setTabShown(false)

    await pass(IDLE_BACKLOG_READ_INTERVAL_MS)

    expect(core.backlogReads).toBe(1)
    setTabShown(true)
    await waitFor(() => expect(core.backlogReads).toBe(2))
  })

  test('GivenACountThatTakesLong_WhenThePageOpens_ThenTheListShowsWithoutWaiting', async () => {
    const core = startCore({ waiting: 1, capReached: false }, [DANA])
    const { gate, open } = closedGate()
    core.backlogGate = gate

    renderApp({ path: PAGE })

    expect(await screen.findByText('Dana Levi')).toBeDefined()
    expect(screen.getByText('Checking how many address lookups are waiting…')).toBeDefined()
    open()
    expect(await screen.findByText(ONE_WAITING)).toBeDefined()
  })

  test('GivenTheListsFirstReadOnItsWay_WhenNoneWaits_ThenAReadThatStartsAfterShowsBesideIt', async () => {
    const core = startCore({ waiting: 0, capReached: false })
    const backlog = closedGate()
    const firstList = closedGate()
    core.backlogGate = backlog.gate
    core.listGate = firstList.gate
    renderApp({ path: PAGE })
    await waitFor(() => expect(core.listReads).toBe(1))

    // The last lookup flags Dana after that read looked, and its answer is slow.
    core.customers = [DANA]
    core.listGate = Promise.resolve()
    backlog.open()

    await waitFor(() => expect(core.listReads).toBe(2))
    firstList.open()
    expect(await screen.findByText(NONE_WAITING)).toBeDefined()
    expect(screen.getByText('Dana Levi')).toBeDefined()
  })

  test('GivenAKeptList_WhenThePageOpensAgain_ThenNoneWaitsShowsOnlyBesideTheListReadAgain', async () => {
    const core = startCore({ waiting: 1, capReached: false }, [DANA])
    const { router } = renderApp({ path: PAGE })
    await screen.findByText(ONE_WAITING)
    await act(() => router.navigate({ to: '/orders/import' }))
    await waitFor(() => expect(screen.queryByText('Dana Levi')).toBeNull())

    // The last lookup ends and flags Avi while the page is closed.
    core.backlog = { waiting: 0, capReached: false }
    core.customers = [AVI, DANA]
    const { gate, open } = closedGate()
    core.listGate = gate
    await act(() => router.navigate({ to: PAGE }))
    // The page's own read, and the one the count asks for.
    await waitFor(() => expect(core.listReads).toBe(4))

    expect(screen.getByText('Dana Levi')).toBeDefined()
    expect(screen.queryByText(NONE_WAITING)).toBeNull()
    open()
    await screen.findByText(NONE_WAITING)
    expect(screen.getByText('Avi Cohen')).toBeDefined()
  })

  test('GivenTheLocationPagesReadOnItsWay_WhenTheListOpensWithNoneWaiting_ThenItIsReadOnceMore', async () => {
    const core = startCore({ waiting: 0, capReached: false }, [DANA])
    const { router, queryClient } = renderApp({ path: `/customers/${DANA.customerId}/location` })
    await screen.findByRole('button', { name: 'Save location' })
    // The page reads the list again, as it does after a save, and the answer is slow.
    const { gate, open } = closedGate()
    core.listGate = gate
    void queryClient.invalidateQueries({ queryKey: flaggedCustomersQueryKey })
    await waitFor(() => expect(core.listReads).toBe(2))

    // The last lookup flags Avi after that read looked.
    core.customers = [AVI, DANA]
    core.listGate = Promise.resolve()
    await act(() => router.navigate({ to: PAGE }))
    open()

    await screen.findByText(NONE_WAITING)
    expect(screen.getByText('Avi Cohen')).toBeDefined()
  })

  test('GivenNoneWaited_WhenTheTabShowsAgain_ThenTheListIsReadAfterTheCount', async () => {
    const core = startCore({ waiting: 0, capReached: false }, [DANA])
    renderApp({ path: PAGE })
    await screen.findByText(NONE_WAITING)
    const listReads = core.listReads
    setTabShown(false)

    // Avi's lookup started while the tab was hidden, and ends between the reads it sends now.
    const { gate, open } = closedGate()
    core.backlogGate = gate
    setTabShown(true)
    await waitFor(() => expect(core.listReads).toBe(listReads + 1))
    core.customers = [AVI, DANA]
    open()

    expect(await screen.findByText('Avi Cohen')).toBeDefined()
    expect(screen.getByText(NONE_WAITING)).toBeDefined()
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
    expect(await screen.findByText(ONE_WAITING)).toBeDefined()
  })
})

describe('a count that cannot be read', () => {
  test('GivenTheCountFails_WhenTheListLoads_ThenTheListStillShowsAndTryAgainReadsTheCount', async () => {
    const core = startCore({ waiting: 2, capReached: false }, [DANA])
    core.isBacklogFailing = true
    renderApp({ path: PAGE })

    expect(await screen.findByText('Dana Levi')).toBeDefined()
    expect(await screen.findByText(UNREAD)).toBeDefined()
    // A count that failed is not a count of none.
    expect(screen.queryByText(NONE_WAITING)).toBeNull()

    core.isBacklogFailing = false
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }))

    expect(await screen.findByText(waitingText(2))).toBeDefined()
    expect(screen.queryByText(UNREAD)).toBeNull()
  })

  test('GivenALaterReadFails_WhenTheNextOnePasses_ThenTheLineShowsTheCountAgain', async () => {
    fakeTheClock()
    const core = startCore({ waiting: 2, capReached: false }, [DANA])
    renderApp({ path: PAGE })
    await screen.findByText(waitingText(2))

    core.isBacklogFailing = true
    await passOneInterval()
    await screen.findByText(TRYING_AGAIN)
    // It mends by itself, so no message with a button comes and goes above the table.
    expect(screen.queryByRole('alert')).toBeNull()
    expect(screen.getByText('Dana Levi')).toBeDefined()

    core.isBacklogFailing = false
    core.backlog = { waiting: 1, capReached: false }
    await passOneInterval()

    expect(await screen.findByText(ONE_WAITING)).toBeDefined()
  })

  test('GivenALaterReadRefused_WhenTimePasses_ThenItIsNotSentAgain', async () => {
    fakeTheClock()
    const core = startCore({ waiting: 2, capReached: false }, [DANA])
    renderApp({ path: PAGE })
    await screen.findByText(waitingText(2))

    core.isBacklogRefused = true
    await passOneInterval()
    await screen.findByText(UNREAD)
    await passOneInterval()

    expect(core.backlogReads).toBe(2)
  })

  test('GivenNoneWaiting_WhenALaterReadFails_ThenItIsTriedAgainSoonerThanAMinute', async () => {
    fakeTheClock()
    const core = startCore({ waiting: 0, capReached: false })
    renderApp({ path: PAGE })
    await screen.findByText(NONE_WAITING)
    core.isBacklogFailing = true
    await pass(IDLE_BACKLOG_READ_INTERVAL_MS)
    await screen.findByText(TRYING_AGAIN)

    core.isBacklogFailing = false
    await passOneInterval()

    expect(await screen.findByText(NONE_WAITING)).toBeDefined()
  })

  test('GivenNoAnswerToTheCountsFirstTry_WhenTheNextPasses_ThenTheCountShowsBesideTheList', async () => {
    const core = startCore({ waiting: 2, capReached: false }, [DANA])
    core.unansweredBacklogReads = 1

    renderApp({ path: PAGE })

    expect(await screen.findByText(waitingText(2))).toBeDefined()
    expect(screen.getByText('Dana Levi')).toBeDefined()
    expect(screen.queryByRole('alert')).toBeNull()
  })

  test('GivenACountWithNoBody_WhenThePageOpens_ThenTheErrorPageShows', async () => {
    // The thrown read reaches the router's error page, which React reports on the console.
    const errors = vi.spyOn(console, 'error').mockImplementation(() => undefined)
    onTestFinished(() => errors.mockRestore())
    startCore({ waiting: 0, capReached: false }, [DANA])
    server.use(
      http.get(
        '/api/v1/customers/geocoding-backlog',
        () => new HttpResponse(null, { status: 200, headers: { 'Content-Length': '0' } }),
      ),
    )

    renderApp({ path: PAGE })

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Something went wrong' }),
    ).toBeDefined()
  })
})

describe('a list that cannot be read again', () => {
  test('GivenALookupEnds_WhenTheListFails_ThenTheTableStaysAndTheNextCountMendsIt', async () => {
    fakeTheClock()
    const core = startCore({ waiting: 3, capReached: false }, [DANA])
    renderApp({ path: PAGE })
    await screen.findByText(waitingText(3))
    core.backlog = { waiting: 2, capReached: false }
    core.customers = [AVI, DANA]
    core.isListFailing = true
    await passOneInterval()

    expect(await screen.findByRole('button', { name: 'Try again' })).toBeDefined()
    expect(screen.getByText('Dana Levi')).toBeDefined()
    core.isListFailing = false
    await passOneInterval()

    expect(await screen.findByText('Avi Cohen')).toBeDefined()
    expect(screen.getByText(waitingText(2))).toBeDefined()
    expect(screen.queryByRole('alert')).toBeNull()
  })

  test('GivenTheLastLookupEnds_WhenTheListFails_ThenNoneWaitsShowsOnlyOnceItIsReadAgain', async () => {
    fakeTheClock()
    const core = startCore({ waiting: 1, capReached: false }, [DANA])
    renderApp({ path: PAGE })
    await screen.findByText(ONE_WAITING)
    core.backlog = { waiting: 0, capReached: false }
    core.customers = [AVI, DANA]
    core.isListFailing = true
    await passOneInterval()

    const tryAgain = await screen.findByRole('button', { name: 'Try again' })
    expect(screen.queryByText(NONE_WAITING)).toBeNull()
    core.isListFailing = false
    await userEvent.click(tryAgain)

    expect(await screen.findByText(NONE_WAITING)).toBeDefined()
    expect(screen.getByText('Avi Cohen')).toBeDefined()
  })

  test('GivenTheListsFirstReadFailed_WhenTheCountChanges_ThenTheMessageWaitsForTryAgain', async () => {
    fakeTheClock()
    const core = startCore({ waiting: 3, capReached: false }, [DANA])
    core.isListFailing = true
    const { gate, open } = closedGate()
    core.backlogGate = gate
    renderApp({ path: PAGE })
    const tryAgain = await screen.findByRole('button', { name: 'Try again' })

    open()
    await waitFor(() => expect(core.backlogReads).toBe(1))
    core.backlog = { waiting: 2, capReached: false }
    await passOneInterval()
    await waitFor(() => expect(core.backlogReads).toBe(2))

    // Each new try would take the message away, and the focus on its button with it.
    expect(core.listReads).toBe(1)
    core.isListFailing = false
    await userEvent.click(tryAgain)
    expect(await screen.findByText('Dana Levi')).toBeDefined()
  })
})

import { act, configure, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { focusManager, type QueryClient } from '@tanstack/react-query'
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

// The announcement repeats some of the line's sentences for a screen reader, so a query by text finds
// only what shows. What is announced is read from the region by its role.
configure({ defaultIgnore: 'script, style, [role="status"]' })

const PAGE = '/customers/flagged'
const NONE_WAITING = 'No address lookups waiting.'
const ONE_WAITING = '1 address lookup waiting. Its address may still be flagged.'
const UNREAD = 'The number of address lookups waiting could not be read.'
const TRYING_AGAIN = `${UNREAD} Trying again…`
const CHECKING = 'Checking how many address lookups are waiting…'
const FOUR_UNTIL_TOMORROW =
  "4 address lookups waiting. Today's limit of lookups is used up, so they wait until tomorrow. Until then, orders to addresses with no location are left out of the routes."

/** What a screen reader hears while lookups wait, however many. */
const SOME_WAITING_ANNOUNCED = 'Address lookups are waiting. More addresses may still be flagged.'
/** What a screen reader hears once today's limit holds the waiting lookups back. */
const LIMIT_ANNOUNCED =
  "Today's limit of address lookups is used up, so the rest wait until tomorrow. Until then, orders to addresses with no location are left out of the routes."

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
async function advanceClock(milliseconds: number): Promise<void> {
  await act(() => vi.advanceTimersByTimeAsync(milliseconds))
}

/** Moves the clock to the next read of the backlog while a lookup may end. */
const advanceClockByOneInterval = () => advanceClock(BACKLOG_READ_INTERVAL_MS)

/** Tells TanStack Query that the browser's tab is hidden, or shown again. */
function setTabShown(isShown: boolean): void {
  onTestFinished(() => focusManager.setFocused(undefined))
  act(() => focusManager.setFocused(isShown))
}

/**
 * Every text the page's status region takes from now on, in order. It fails if the region isn't in
 * the page yet, since a screen reader may miss a region that arrives with its text.
 */
function recordAnnouncements(): readonly string[] {
  const region = screen.getByRole('status')
  const announced: string[] = []
  const observer = new MutationObserver(() => announced.push(region.textContent))
  observer.observe(region, { childList: true, characterData: true, subtree: true })
  onTestFinished(() => observer.disconnect())
  return announced
}

/** Opens the page and records from before its list and its count are read. */
async function openPageRecordingAnnouncements(core: ReturnType<typeof startCore>) {
  const { gate, open } = closedGate()
  core.listGate = gate
  const { queryClient } = renderApp({ path: PAGE })
  await screen.findByText('Loading the flagged addresses…')
  const announced = recordAnnouncements()
  expect(screen.getByRole('status').textContent).toBe('')
  open()
  return { announced, queryClient }
}

/** Waits until every read sent so far has its answer. */
const waitUntilReadsAnswered = (queryClient: QueryClient) =>
  waitFor(() => expect(queryClient.isFetching()).toBe(0))

/** Checks that nothing but a plain line tells of the backlog. */
function expectNoNotice(): void {
  expect(screen.queryByRole('note')).toBeNull()
  expect(screen.queryByRole('alert')).toBeNull()
}

describe('the line of lookups waiting', () => {
  test('GivenTheCapReached_WhenTheListLoads_ThenANoticeSaysLookupsWaitForTomorrow', async () => {
    startCore({ waiting: 4, capReached: true })

    renderApp({ path: PAGE })

    const notice = await screen.findByRole('note')
    expect(notice.textContent).toBe(FOUR_UNTIL_TOMORROW)
    // The notice says what the plain line would, so its colour is what makes it stand out. jsdom
    // loads no stylesheet, so the CSS variable Mantine's alert sets for its background is as near
    // as a test gets.
    expect(notice.style.getPropertyValue('--alert-bg')).toBe('var(--mantine-color-yellow-light)')
  })

  test('GivenTheLimitReached_WhenALaterReadFails_ThenThePlainLineSaysSoInTheNoticesPlace', async () => {
    fakeTheClock()
    const core = startCore({ waiting: 4, capReached: true })
    renderApp({ path: PAGE })
    await screen.findByRole('note')

    core.isBacklogFailing = true
    await advanceClock(IDLE_BACKLOG_READ_INTERVAL_MS)

    expect(await screen.findByText(TRYING_AGAIN)).toBeDefined()
    expect(screen.queryByRole('note')).toBeNull()
  })

  test('GivenNoLookupWaiting_WhenTheListLoads_ThenTheBacklogLineSaysNoLookupsWait', async () => {
    startCore({ waiting: 0, capReached: false })

    renderApp({ path: PAGE })

    expect(await screen.findByText(NONE_WAITING)).toBeDefined()
    expectNoNotice()
  })

  test('GivenTheCapReachedByTheLastLookup_WhenTheListLoads_ThenItSaysOnlyThatNoneWait', async () => {
    startCore({ waiting: 0, capReached: true })

    renderApp({ path: PAGE })

    expect(await screen.findByText(NONE_WAITING)).toBeDefined()
    expect(screen.queryByText(/tomorrow/)).toBeNull()
    expectNoNotice()
  })

  test.each([
    { language: 'en', waiting: 1, capReached: false, text: ONE_WAITING },
    { language: 'en', waiting: 2, capReached: false, text: waitingText(2) },
    { language: 'en', waiting: 4, capReached: false, text: waitingText(4) },
    {
      language: 'en',
      waiting: 1,
      capReached: true,
      text: "1 address lookup waiting. Today's limit of lookups is used up, so it waits until tomorrow. Until then, orders to addresses with no location are left out of the routes.",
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

describe('what a screen reader hears', () => {
  test('GivenLookupsWaiting_WhenTheyEndOneByOne_ThenOnlyTheStartAndTheEndAreAnnounced', async () => {
    fakeTheClock()
    const core = startCore({ waiting: 4, capReached: false })
    const { announced } = await openPageRecordingAnnouncements(core)
    await screen.findByText(waitingText(4))

    for (const [waiting, text] of [
      [3, waitingText(3)],
      [2, waitingText(2)],
      [1, ONE_WAITING],
      [0, NONE_WAITING],
    ] as const) {
      core.backlog = { waiting, capReached: false }
      await advanceClockByOneInterval()
      await screen.findByText(text)
    }

    expect(announced).toEqual([SOME_WAITING_ANNOUNCED, NONE_WAITING])
  })

  test('GivenLookupsWaiting_WhenTheLimitIsReachedAndTheNextDayBegins_ThenEachIsAnnouncedOnce', async () => {
    fakeTheClock()
    const core = startCore({ waiting: 5, capReached: false })
    const { announced } = await openPageRecordingAnnouncements(core)
    await screen.findByText(waitingText(5))

    core.backlog = { waiting: 4, capReached: true }
    await advanceClockByOneInterval()
    await screen.findByText(FOUR_UNTIL_TOMORROW)
    // Two more customers are registered at the limit: the notice counts them, and nothing is said.
    core.backlog = { waiting: 6, capReached: true }
    await advanceClock(IDLE_BACKLOG_READ_INTERVAL_MS)
    await screen.findByText(/^6 address lookups waiting\..*until tomorrow/)
    core.backlog = { waiting: 6, capReached: false }
    await advanceClock(IDLE_BACKLOG_READ_INTERVAL_MS)
    await screen.findByText(waitingText(6))

    expect(announced).toEqual([SOME_WAITING_ANNOUNCED, LIMIT_ANNOUNCED, SOME_WAITING_ANNOUNCED])
  })

  test('GivenLaterReadsThatFail_WhenOneSucceedsAgain_ThenTheFailureIsAnnouncedOnceAndThenTheState', async () => {
    fakeTheClock()
    const core = startCore({ waiting: 3, capReached: false })
    const { announced, queryClient } = await openPageRecordingAnnouncements(core)
    await screen.findByText(waitingText(3))

    core.isBacklogFailing = true
    await advanceClockByOneInterval()
    await screen.findByText(TRYING_AGAIN)
    await advanceClockByOneInterval()
    await waitFor(() => expect(core.backlogReads).toBe(3))
    await waitUntilReadsAnswered(queryClient)
    core.isBacklogFailing = false
    await advanceClockByOneInterval()
    await screen.findByText(waitingText(3))

    expect(announced).toEqual([SOME_WAITING_ANNOUNCED, TRYING_AGAIN, SOME_WAITING_ANNOUNCED])
  })

  test('GivenTheCountFails_WhenTheListLoads_ThenItIsAnnouncedThatTheCountCouldNotBeRead', async () => {
    const core = startCore({ waiting: 2, capReached: false }, [DANA])
    core.isBacklogFailing = true
    const { announced } = await openPageRecordingAnnouncements(core)

    await screen.findByText(UNREAD)

    expect(announced).toEqual([UNREAD])
  })

  test('GivenACountThatFailed_WhenTryAgainReadsIt_ThenTheCheckAndTheStateAreAnnounced', async () => {
    const core = startCore({ waiting: 2, capReached: false }, [DANA])
    core.isBacklogFailing = true
    const { announced } = await openPageRecordingAnnouncements(core)
    await screen.findByText(UNREAD)

    core.isBacklogFailing = false
    const { gate, open } = closedGate()
    core.backlogGate = gate
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }))
    await screen.findByText(CHECKING)
    open()
    await screen.findByText(waitingText(2))

    expect(announced).toEqual([UNREAD, CHECKING, SOME_WAITING_ANNOUNCED])
  })

  test('GivenLookupsWaiting_WhenALaterReadIsRefused_ThenItIsAnnouncedThatTheCountCouldNotBeRead', async () => {
    fakeTheClock()
    const core = startCore({ waiting: 2, capReached: false }, [DANA])
    const { announced } = await openPageRecordingAnnouncements(core)
    await screen.findByText(waitingText(2))

    core.isBacklogRefused = true
    await advanceClockByOneInterval()
    await screen.findByText(UNREAD)

    expect(announced).toEqual([SOME_WAITING_ANNOUNCED, UNREAD])
  })

  test('GivenTheListsFirstReadFails_WhenItIsReadAgain_ThenTheBacklogIsAnnounced', async () => {
    const core = startCore({ waiting: 2, capReached: false }, [DANA])
    core.isListFailing = true
    const { announced } = await openPageRecordingAnnouncements(core)
    const tryAgain = await screen.findByRole('button', { name: 'Try again' })

    core.isListFailing = false
    await userEvent.click(tryAgain)
    await screen.findByText(waitingText(2))

    // Only the region that was there from the start is recorded, so it must have stayed.
    expect(announced).toEqual([SOME_WAITING_ANNOUNCED])
  })

  test('GivenTheLastLookupEnds_WhenTheListFails_ThenNoneWaitsIsAnnouncedOnlyOnceItIsReadAgain', async () => {
    fakeTheClock()
    const core = startCore({ waiting: 1, capReached: false }, [DANA])
    const { announced } = await openPageRecordingAnnouncements(core)
    await screen.findByText(ONE_WAITING)

    core.backlog = { waiting: 0, capReached: false }
    core.isListFailing = true
    await advanceClockByOneInterval()
    const tryAgain = await screen.findByRole('button', { name: 'Try again' })
    expect(announced).toEqual([SOME_WAITING_ANNOUNCED, ''])
    core.isListFailing = false
    await userEvent.click(tryAgain)
    await screen.findByText(NONE_WAITING)

    expect(announced).toEqual([SOME_WAITING_ANNOUNCED, '', NONE_WAITING])
  })

  test.each([
    { waiting: 0, capReached: false, text: 'אין כתובות שממתינות לאיתור.' },
    {
      waiting: 4,
      capReached: false,
      text: 'יש כתובות שממתינות לאיתור. ייתכן שיסומנו כתובות נוספות.',
    },
    {
      waiting: 4,
      capReached: true,
      text: 'מכסת האיתורים להיום נוצלה, ולכן הכתובות שנותרו לאיתור ימתינו עד מחר. עד אז, הזמנות לכתובות שאין להן מיקום לא ישובצו בחישוב המסלולים.',
    },
  ])(
    'GivenHebrew_WhenTheListLoads_ThenTheBacklogIsAnnouncedInHebrew ($waiting, cap $capReached)',
    async ({ waiting, capReached, text }) => {
      localStorage.setItem(LANGUAGE_STORAGE_KEY, 'he')
      startCore({ waiting, capReached })

      renderApp({ path: PAGE })

      await waitFor(() => expect(screen.getByRole('status').textContent).toBe(text))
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
    await advanceClockByOneInterval()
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

    await advanceClockByOneInterval()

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
    await advanceClockByOneInterval()
    expect(core.backlogReads).toBe(1)
    await advanceClock(IDLE_BACKLOG_READ_INTERVAL_MS - BACKLOG_READ_INTERVAL_MS)

    expect(await screen.findByText(ONE_WAITING)).toBeDefined()
  })

  test('GivenTheLimitReached_WhenTheNextDayBegins_ThenTheLineNoLongerSaysTomorrow', async () => {
    fakeTheClock()
    const core = startCore({ waiting: 4, capReached: true })
    renderApp({ path: PAGE })
    await screen.findByText(/^4 address lookups waiting\..*until tomorrow/)

    core.backlog = { waiting: 4, capReached: false }
    // No more lookups start before the next day, so the reads are a minute apart.
    await advanceClockByOneInterval()
    expect(core.backlogReads).toBe(1)
    await advanceClock(IDLE_BACKLOG_READ_INTERVAL_MS - BACKLOG_READ_INTERVAL_MS)

    expect(await screen.findByText(waitingText(4))).toBeDefined()
    expectNoNotice()
  })

  test('GivenAHiddenTab_WhenTimePasses_ThenNothingIsReadUntilItShows', async () => {
    fakeTheClock()
    const core = startCore({ waiting: 3, capReached: false })
    renderApp({ path: PAGE })
    await screen.findByText(waitingText(3))
    setTabShown(false)

    await advanceClock(IDLE_BACKLOG_READ_INTERVAL_MS)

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
    expect(screen.getByText(CHECKING)).toBeDefined()
    // The first count is soon there to announce, so the check before it isn't.
    expect(screen.getByRole('status').textContent).toBe('')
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
    await advanceClockByOneInterval()
    await screen.findByText(TRYING_AGAIN)
    // It mends by itself, so no message with a button comes and goes above the table.
    expect(screen.queryByRole('alert')).toBeNull()
    expect(screen.getByText('Dana Levi')).toBeDefined()

    core.isBacklogFailing = false
    core.backlog = { waiting: 1, capReached: false }
    await advanceClockByOneInterval()

    expect(await screen.findByText(ONE_WAITING)).toBeDefined()
  })

  test('GivenALaterReadRefused_WhenTimePasses_ThenItIsNotSentAgain', async () => {
    fakeTheClock()
    const core = startCore({ waiting: 2, capReached: false }, [DANA])
    renderApp({ path: PAGE })
    await screen.findByText(waitingText(2))

    core.isBacklogRefused = true
    await advanceClockByOneInterval()
    await screen.findByText(UNREAD)
    await advanceClockByOneInterval()

    expect(core.backlogReads).toBe(2)
  })

  test('GivenNoneWaiting_WhenALaterReadFails_ThenItIsTriedAgainSoonerThanAMinute', async () => {
    fakeTheClock()
    const core = startCore({ waiting: 0, capReached: false })
    renderApp({ path: PAGE })
    await screen.findByText(NONE_WAITING)
    core.isBacklogFailing = true
    await advanceClock(IDLE_BACKLOG_READ_INTERVAL_MS)
    await screen.findByText(TRYING_AGAIN)

    core.isBacklogFailing = false
    await advanceClockByOneInterval()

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
    await advanceClockByOneInterval()

    expect(await screen.findByRole('button', { name: 'Try again' })).toBeDefined()
    expect(screen.getByText('Dana Levi')).toBeDefined()
    core.isListFailing = false
    await advanceClockByOneInterval()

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
    await advanceClockByOneInterval()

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
    const { queryClient } = renderApp({ path: PAGE })
    const tryAgain = await screen.findByRole('button', { name: 'Try again' })

    open()
    await waitFor(() => expect(core.backlogReads).toBe(1))
    await waitUntilReadsAnswered(queryClient)
    core.backlog = { waiting: 2, capReached: false }
    await advanceClockByOneInterval()
    await waitFor(() => expect(core.backlogReads).toBe(2))
    await waitUntilReadsAnswered(queryClient)

    // Each new try would take the message away, and the focus on its button with it.
    expect(core.listReads).toBe(1)
    core.isListFailing = false
    await userEvent.click(tryAgain)
    expect(await screen.findByText('Dana Levi')).toBeDefined()
  })
})

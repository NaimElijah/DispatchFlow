import { notifications, notificationsStore } from '@mantine/notifications'
import { render } from '@testing-library/react'
import { http, HttpResponse } from 'msw/http'
import { createElement, useEffect } from 'react'
import { expect, onTestFinished, test, vi } from 'vitest'
import { resetHandlersAndCheckRequests, server, takeUnhandledRequests } from './server.ts'
import { assertNoStyleElements, removeStyleElements } from './styleCheck.ts'

/** Renders nothing, and sends a request no handler answers when it unmounts. */
function SendsOnUnmount() {
  useEffect(
    () => () => {
      fetch('/api/v1/sent-on-unmount').catch(() => undefined)
    },
    [],
  )
  return null
}

/** Sends a request and returns what it was rejected with, or undefined when it was answered. */
async function sendAndGetRejection(path: string): Promise<unknown> {
  return fetch(path).then(
    () => undefined,
    (error: unknown) => error,
  )
}

// MSW's refusal: a TypeError whose cause is the network-error Response that server.ts throws. A
// request that reached the real network would be rejected with a connection error instead.
const refusedByMsw = { cause: expect.objectContaining({ type: 'error' }) }

// Each `test` below that sends an unanswered request takes the record itself: setup.ts ends every
// test, and a record left behind fails it, as the `test.fails` ones rely on.
test('GivenNoHandlerForARequest_WhenATestSendsIt_ThenItFailsAsANetworkErrorAndIsRecorded', async () => {
  const rejection = await sendAndGetRejection('/api/v1/no-handler?token=kept-out')

  expect(rejection).toBeInstanceOf(TypeError)
  expect(rejection).toMatchObject(refusedByMsw)
  expect(takeUnhandledRequests()).toEqual(['GET /api/v1/no-handler'])
})

test('GivenNoHandlerForAnAssetLikePath_WhenATestSendsIt_ThenItIsRefusedToo', async () => {
  const rejection = await sendAndGetRejection('/api/v1/orders/export.csv')

  expect(rejection).toMatchObject(refusedByMsw)
  expect(takeUnhandledRequests()).toEqual(['GET /api/v1/orders/export.csv'])
})

test('GivenTwoRequestsNoHandlerAnswered_WhenHandlersAreResetAndRequestsChecked_ThenItThrowsNamingBoth', async () => {
  await sendAndGetRejection('/api/v1/first')
  await sendAndGetRejection('/api/v1/second')

  expect(resetHandlersAndCheckRequests).toThrow(
    'No MSW handler answered: GET /api/v1/first, GET /api/v1/second',
  )
})

test('GivenAnOverride_WhenHandlersAreResetAndRequestsChecked_ThenTheOverrideIsDropped', async () => {
  server.use(http.get('/api/v1/override', () => HttpResponse.json({ answered: true })))
  expect(await (await fetch('/api/v1/override')).json()).toEqual({ answered: true })

  resetHandlersAndCheckRequests()

  expect(await sendAndGetRejection('/api/v1/override')).toMatchObject(refusedByMsw)
  expect(takeUnhandledRequests()).toEqual(['GET /api/v1/override'])
})

test('GivenAnOverrideAndAnUnansweredRequest_WhenHandlersAreResetAndRequestsChecked_ThenItThrowsAndStillDropsTheOverride', async () => {
  server.use(http.get('/api/v1/override', () => HttpResponse.json({ answered: true })))
  await sendAndGetRejection('/api/v1/unanswered')

  expect(resetHandlersAndCheckRequests).toThrow('No MSW handler answered: GET /api/v1/unanswered')

  expect(await sendAndGetRejection('/api/v1/override')).toMatchObject(refusedByMsw)
  expect(takeUnhandledRequests()).toEqual(['GET /api/v1/override'])
})

// Several tests below check setup.ts's own afterEach, each within its own test: onTestFinished runs
// after the afterEach hooks, and test.fails passes only when its test, hooks included, fails.
test('GivenAnOverride_WhenItsTestEnds_ThenSetupDropsItBeforeTheNextTest', () => {
  server.use(http.get('/api/v1/override', () => HttpResponse.json({ answered: true })))

  onTestFinished(async () => {
    expect(await sendAndGetRejection('/api/v1/override')).toMatchObject(refusedByMsw)
    expect(takeUnhandledRequests()).toEqual(['GET /api/v1/override'])
  })
})

test('GivenTheTestsOwnZone_WhenRead_ThenItIsNeitherIsraelsNorUtc', () => {
  // vite.config.ts sets it, so a date read in the computer's zone fails here as well as in Israel.
  expect(new Intl.DateTimeFormat().resolvedOptions().timeZone).toBe('America/New_York')
})

test('GivenANotificationShown_WhenItsTestEnds_ThenSetupClearsItBeforeTheNextTest', () => {
  notifications.show({ message: 'Shown by this test' })
  expect(notificationsStore.getState().notifications).toHaveLength(1)

  onTestFinished(() => {
    expect(notificationsStore.getState().notifications).toEqual([])
    expect(notificationsStore.getState().queue).toEqual([])
  })
})

test('GivenFakeTimersStillOn_WhenItsTestEnds_ThenSetupStillDropsItsOverride', () => {
  vi.useFakeTimers()
  server.use(http.get('/api/v1/override', () => HttpResponse.json({ answered: true })))

  onTestFinished(async () => {
    vi.useRealTimers()
    expect(await sendAndGetRejection('/api/v1/override')).toMatchObject(refusedByMsw)
    expect(takeUnhandledRequests()).toEqual(['GET /api/v1/override'])
  })
})

test.fails(
  'GivenAnUnansweredRequestLeftBehind_WhenItsTestEnds_ThenSetupFailsThatTest',
  async () => {
    await sendAndGetRejection('/api/v1/left-behind')
  },
)

test.fails('GivenARequestTheTestDidNotAwait_WhenItsTestEnds_ThenSetupFailsThatTest', () => {
  fetch('/api/v1/not-awaited').catch(() => undefined)
})

test.fails('GivenARequestSentOnUnmount_WhenItsTestEnds_ThenSetupFailsThatTest', () => {
  render(createElement(SendsOnUnmount))
})

test('GivenAStyleElementInTheDocument_WhenTheStyleCheckRuns_ThenItThrowsNamingIt', () => {
  const style = document.createElement('style')
  style.dataset.mantineStyles = 'inline'
  document.head.append(style)

  expect(assertNoStyleElements).toThrow("1 <style> element(s) (inline), which ADR-069's")

  removeStyleElements()
  expect(document.querySelector('style')).toBeNull()
})

test.fails('GivenAComponentThatRendersAStyleElement_WhenItsTestEnds_ThenSetupFailsThatTest', () => {
  render(createElement('style', null, 'p { color: red }'))
})

test.fails(
  'GivenAStyleElementThatComesAndGoesWithinATest_WhenItsTestEnds_ThenSetupFailsThatTest',
  () => {
    const { unmount } = render(createElement('style', null, 'p { color: red }'))
    unmount()
  },
)

test('GivenAStyleElementAddedAndRemovedWithinATest_WhenTheStyleCheckRuns_ThenItThrowsNamingIt', () => {
  const style = document.createElement('style')
  style.dataset.mantineStyles = 'inline'
  document.head.append(style)
  style.remove()

  expect(assertNoStyleElements).toThrow("1 <style> element(s) (inline), which ADR-069's")
})

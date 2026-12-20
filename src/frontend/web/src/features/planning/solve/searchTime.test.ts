import { describe, expect, test } from 'vitest'
import { searchTimeOf } from './searchTime.ts'

const LIMIT_SECONDS = 45

/** A search that the server says has run this long, read again some time after its answer came. */
function searchTimeAfter(serverElapsedMs: number, sinceAnswerMs: number) {
  const started = Date.parse('2026-11-25T10:00:00Z')
  return searchTimeOf(
    {
      limitSeconds: LIMIT_SECONDS,
      searchStartedAt: new Date(started).toISOString(),
      asOf: new Date(started + serverElapsedMs).toISOString(),
    },
    sinceAnswerMs,
  )
}

describe('searchTimeOf', () => {
  test('GivenAnAnswerJustIn_WhenRead_ThenTheElapsedTimeIsTheServersOwnInWholeSeconds', () => {
    expect(searchTimeAfter(18_900, 0)).toEqual({ elapsedSeconds: 18, overrunSeconds: 0 })
  })

  test('GivenTimePassedSinceTheAnswer_WhenRead_ThenItIsAddedToTheServersTime', () => {
    expect(searchTimeAfter(18_900, 1_100)).toEqual({ elapsedSeconds: 20, overrunSeconds: 0 })
  })

  test('GivenTheLimitPassedOnlySinceTheAnswer_WhenRead_ThenTheTimeStopsAtTheLimit', () => {
    // The search has most likely ended by now; only the next answer can say that it overruns.
    expect(searchTimeAfter(44_000, 9_000)).toEqual({ elapsedSeconds: 45, overrunSeconds: 0 })
  })

  test('GivenTheServerSaysTheLimitPassed_WhenRead_ThenTheOverrunCountsOn', () => {
    expect(searchTimeAfter(48_000, 0)).toEqual({ elapsedSeconds: 48, overrunSeconds: 3 })
    expect(searchTimeAfter(48_000, 1_000)).toEqual({ elapsedSeconds: 49, overrunSeconds: 4 })
  })

  test('GivenASearchAtItsLimitExactly_WhenRead_ThenItIsNoOverrun', () => {
    expect(searchTimeAfter(45_000, 0)).toEqual({ elapsedSeconds: 45, overrunSeconds: 0 })
    expect(searchTimeAfter(45_999, 5_000)).toEqual({ elapsedSeconds: 45, overrunSeconds: 0 })
  })

  test('GivenInstantsInOtherOffsets_WhenRead_ThenTheyCompareAsTheSameMoments', () => {
    const answer = {
      limitSeconds: LIMIT_SECONDS,
      searchStartedAt: '2026-11-25T12:00:00+02:00',
      asOf: '2026-11-25T10:00:07.250Z',
    }
    expect(searchTimeOf(answer, 0)).toEqual({ elapsedSeconds: 7, overrunSeconds: 0 })
  })
})

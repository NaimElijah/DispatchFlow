import { act, fireEvent, screen } from '@testing-library/react'
import { afterEach, describe, expect, test, vi } from 'vitest'
import { useNotifySaved } from './components/useNotifySaved.ts'
import { renderComponent } from './test/renderComponent.tsx'

/** The browser's own text size, which a media query's `em` is counted in. */
const PX_PER_EM = 16

/** A button that saves a record named by its own label, as a form does. */
function SaveProbe({ record }: { readonly record: string }) {
  const notifySaved = useNotifySaved()
  return (
    <button type="button" onClick={() => notifySaved({ text: `${record} saved` })}>
      {record}
    </button>
  )
}

function saveRecord(record: string) {
  fireEvent.click(screen.getByRole('button', { name: record }))
}

/**
 * Where on the window a record's notice is. jsdom lays nothing out, so this reads the attribute
 * that Mantine's stylesheet places a notice by; the boxes themselves were measured in a browser.
 */
function placeOfNotice(record: string): string | null | undefined {
  const notice = screen.getByText(`${record} saved`)
  return notice.closest('[data-position]')?.getAttribute('data-position')
}

/** Answers media queries about the width as a window this wide would, and no to every other. */
function openWindowOfWidth(widthPx: number) {
  const answerNothing = window.matchMedia
  vi.spyOn(window, 'matchMedia').mockImplementation((query) => {
    const limitEm = /^\(width < ([\d.]+)em\)$/.exec(query)?.[1]
    if (limitEm === undefined && query.includes('width')) {
      throw new Error(`This window can't answer the media query ${query}`)
    }
    return {
      ...answerNothing(query),
      matches: limitEm !== undefined && widthPx < Number(limitEm) * PX_PER_EM,
    }
  })
}

describe('SavedNotices', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  test('GivenHebrew_WhenARecordIsSaved_ThenTheNoticeIsAtTheEndSide', () => {
    renderComponent(<SaveProbe record="Depot" />, { language: 'he' })

    saveRecord('Depot')

    expect(placeOfNotice('Depot')).toBe('bottom-left')
  })

  test('GivenEnglish_WhenARecordIsSaved_ThenTheNoticeIsAtTheEndSide', () => {
    renderComponent(<SaveProbe record="Depot" />, { language: 'en' })

    saveRecord('Depot')

    expect(placeOfNotice('Depot')).toBe('bottom-right')
  })

  test('GivenANoticeShown_WhenTheLanguageIsSwitched_ThenTheNextNoticeIsAtTheOtherSide', async () => {
    const { i18n } = renderComponent(
      <>
        <SaveProbe record="Depot" />
        <SaveProbe record="Vehicle" />
      </>,
      { language: 'en' },
    )
    saveRecord('Depot')
    expect(placeOfNotice('Depot')).toBe('bottom-right')

    await act(() => i18n.changeLanguage('he'))
    saveRecord('Vehicle')

    expect(placeOfNotice('Vehicle')).toBe('bottom-left')
  })

  // 767 px is the widest window whose menu folds behind its button (AppLayout.module.css).
  test.each([
    { widthPx: 320, language: 'he' },
    { widthPx: 320, language: 'en' },
    { widthPx: 767, language: 'he' },
    { widthPx: 767, language: 'en' },
  ] as const)(
    'GivenANarrowWindow_WhenARecordIsSaved_ThenTheNoticeIsAwayFromSave ($widthPx px, $language)',
    ({ widthPx, language }) => {
      openWindowOfWidth(widthPx)
      renderComponent(<SaveProbe record="Depot" />, { language })

      saveRecord('Depot')

      expect(placeOfNotice('Depot')).toBe('top-center')
    },
  )

  test('GivenTheNarrowestWideWindow_WhenARecordIsSaved_ThenTheNoticeIsAtTheEndSide', () => {
    openWindowOfWidth(768)
    renderComponent(<SaveProbe record="Depot" />, { language: 'he' })

    saveRecord('Depot')

    expect(placeOfNotice('Depot')).toBe('bottom-left')
  })
})

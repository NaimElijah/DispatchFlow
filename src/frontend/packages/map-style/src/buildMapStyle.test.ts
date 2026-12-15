import type { Language } from '@dispatchflow/i18n'
import type { StyleSpecification } from '@maplibre/maplibre-gl-style-spec'
import { describe, expect, test } from 'vitest'
import { buildMapStyle } from './buildMapStyle.ts'

const ORIGIN = 'https://dispatchflow.test'

function styleIn(language: Language): StyleSpecification {
  return buildMapStyle({
    language,
    tilesUrl: `${ORIGIN}/map/israel.pmtiles`,
    glyphsUrl: `${ORIGIN}/map/fonts/{fontstack}/{range}.pbf`,
    spriteUrl: `${ORIGIN}/map/sprites/light`,
  })
}

/** Every label expression the style draws, as text, so a test can read which name it shows. */
function labelFields(style: StyleSpecification): string[] {
  return style.layers.flatMap((layer) =>
    layer.type === 'symbol' && layer.layout?.['text-field'] !== undefined
      ? [JSON.stringify(layer.layout['text-field'])]
      : [],
  )
}

describe('buildMapStyle', () => {
  test('GivenHebrew_WhenBuildingTheStyle_ThenTheLabelsUseHebrewNames', () => {
    const fields = labelFields(styleIn('he'))

    expect(fields.length).toBeGreaterThan(0)
    expect(fields.some((field) => field.includes('"name:he"'))).toBe(true)
  })

  test('GivenEnglish_WhenBuildingTheStyle_ThenTheLabelsUseEnglishNames', () => {
    const fields = labelFields(styleIn('en'))

    expect(fields.some((field) => field.includes('"name:en"'))).toBe(true)
    expect(fields.some((field) => field.includes('"name:he"'))).toBe(false)
  })

  test('GivenTheStyle_WhenBuilt_ThenEveryUrlIsOnOurOrigin', () => {
    // The attribution's links are followed only when clicked; every other URL is loaded.
    const loaded = JSON.stringify(styleIn('he'), (key, value: unknown) =>
      key === 'attribution' ? undefined : value,
    )
    const urls = loaded.match(/[a-z]+:\/\/[^"]+/g) ?? []

    expect(urls.length).toBeGreaterThan(0)
    for (const url of urls) {
      expect(url.replace(/^pmtiles:\/\//, '').startsWith(`${ORIGIN}/`), url).toBe(true)
    }
  })

  test('GivenTheStyle_WhenBuilt_ThenTheSourceCarriesTheOpenStreetMapAttribution', () => {
    const style = styleIn('en')
    const sources = Object.values(style.sources)

    expect(sources).toHaveLength(1)
    expect(sources[0]).toMatchObject({
      type: 'vector',
      url: `pmtiles://${ORIGIN}/map/israel.pmtiles`,
      // OpenStreetMap's licence asks for a link to its copyright page, not only its name (NFR-18).
      attribution: expect.stringMatching(
        /<a href="https:\/\/www\.openstreetmap\.org\/copyright">OpenStreetMap<\/a>/,
      ) as unknown,
    })
  })

  test('GivenTheStyle_WhenBuilt_ThenItsFontsAndIconsComeFromTheGivenUrls', () => {
    const style = styleIn('he')

    expect(style.glyphs).toBe(`${ORIGIN}/map/fonts/{fontstack}/{range}.pbf`)
    expect(style.sprite).toBe(`${ORIGIN}/map/sprites/light`)
  })

  test('GivenAGlyphsUrlWithoutItsPlaceholders_WhenBuildingTheStyle_ThenItIsRefused', () => {
    expect(() =>
      buildMapStyle({
        language: 'en',
        tilesUrl: `${ORIGIN}/map/israel.pmtiles`,
        glyphsUrl: `${ORIGIN}/map/fonts`,
        spriteUrl: `${ORIGIN}/map/sprites/light`,
      }),
    ).toThrow(RangeError)
  })

  test('GivenAGlyphsUrlWithoutItsRangePlaceholder_WhenBuildingTheStyle_ThenItIsRefused', () => {
    const glyphsUrl = `${ORIGIN}/map/fonts/{fontstack}/0-255.pbf`

    expect(() =>
      buildMapStyle({
        language: 'en',
        tilesUrl: `${ORIGIN}/map/israel.pmtiles`,
        glyphsUrl,
        spriteUrl: `${ORIGIN}/map/sprites/light`,
      }),
    ).toThrow(new RangeError(`The glyphs URL ${glyphsUrl} lacks {range}`))
  })
})

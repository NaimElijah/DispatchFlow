import type { Language } from '@dispatchflow/i18n'
import {
  createExpression,
  validateStyleMin,
  type LayerSpecification,
  type StyleSpecification,
} from '@maplibre/maplibre-gl-style-spec'
import { layers, namedFlavor } from '@protomaps/basemaps'
import { describe, expect, test } from 'vitest'
import { buildMapStyle, withTownHallIcon } from './buildMapStyle.ts'

const ORIGIN = 'https://dispatchflow.test'

const LANGUAGES: readonly Language[] = ['he', 'en']

/** The kinds whose icon in the pinned sprite is not named after the kind itself. */
const RENAMED_ICONS: Readonly<Record<string, string>> = {
  station: 'train_station',
  townhall: 'building',
}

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

/** The basemap package's own layers, in the style's source and flavour. */
function basemapLayersIn(language: Language): LayerSpecification[] {
  return layers('protomaps', namedFlavor('light'), { lang: language })
}

/** The places-of-interest layer, refused if it is missing or not a symbol layer. */
function getPoisLayer(layerList: LayerSpecification[]) {
  const pois = layerList.find((layer) => layer.id === 'pois')
  if (pois?.type !== 'symbol') {
    throw new Error('The layers have no symbol layer named pois')
  }
  return pois
}

/** A layer with the pois layer's icon left out, so two styles can be compared without it. */
function withoutPoisIcon(layer: LayerSpecification): LayerSpecification {
  return layer.id === 'pois' && layer.type === 'symbol'
    ? { ...layer, layout: { ...layer.layout, 'icon-image': undefined } }
    : layer
}

/**
 * The kinds the places-of-interest layer draws, read from its filter's
 * `['in', ['get', 'kind'], ['literal', [...]]]`, so a basemap that adds a kind adds it here too.
 */
function placeKindsDrawn(): string[] {
  const filter: unknown = getPoisLayer(basemapLayersIn('en')).filter
  const clause = Array.isArray(filter)
    ? filter.find(
        (part: unknown) =>
          Array.isArray(part) && part[0] === 'in' && JSON.stringify(part[1]) === '["get","kind"]',
      )
    : undefined
  const kinds: unknown =
    Array.isArray(clause) && Array.isArray(clause[2]) ? clause[2][1] : undefined
  if (!Array.isArray(kinds) || !kinds.every((kind) => typeof kind === 'string')) {
    throw new Error('The pois layer no longer filters on a literal list of kinds')
  }
  return kinds
}

/**
 * The icon the places-of-interest layer names for a place of a kind, by evaluating its icon
 * expression, so a test checks the name and not how the expression is written. It doesn't check
 * the expression's type: validateStyleMin does.
 */
function iconOf(language: Language, kind: string): unknown {
  const parsed = createExpression(
    getPoisLayer(styleIn(language).layers).layout?.['icon-image'],
    'icon-image',
  )
  if (parsed.result !== 'success') {
    throw new Error(`The pois layer's icon-image doesn't parse: ${JSON.stringify(parsed.value)}`)
  }
  return parsed.value.evaluate({ zoom: 16 }, { type: 'Point', properties: { kind } })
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

  test.each(LANGUAGES)(
    'GivenEachLanguage_WhenBuildingTheStyle_ThenOnlyThePoisIconDiffersFromTheBasemap (%s)',
    (language) => {
      expect(styleIn(language).layers.map(withoutPoisIcon)).toEqual(
        basemapLayersIn(language).map(withoutPoisIcon),
      )
    },
  )

  test.each(LANGUAGES)(
    'GivenEachKindThePoisLayerDraws_WhenBuildingTheStyle_ThenOnlyATownHallChangesItsIcon (%s)',
    (language) => {
      const kinds = placeKindsDrawn()

      expect(kinds).toContain('townhall')
      for (const kind of kinds) {
        expect(iconOf(language, kind), kind).toBe(RENAMED_ICONS[kind] ?? kind)
      }
    },
  )

  test.each(LANGUAGES)(
    'GivenEachLanguage_WhenBuildingTheStyle_ThenTheStyleSpecFindsNoError (%s)',
    (language) => {
      expect(validateStyleMin(styleIn(language))).toEqual([])
    },
  )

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

describe('withTownHallIcon', () => {
  const background: LayerSpecification = { id: 'background', type: 'background' }

  test('GivenLayersWithoutAPoisLayer_WhenSwappingTheTownHallIcon_ThenItIsRefused', () => {
    expect(() => withTownHallIcon([background])).toThrow(
      new Error('The basemap has no symbol layer named pois'),
    )
  })

  test('GivenAPoisLayerWithoutAnIcon_WhenSwappingTheTownHallIcon_ThenItIsRefused', () => {
    const pois: LayerSpecification = { id: 'pois', type: 'symbol', source: 'protomaps' }

    expect(() => withTownHallIcon([background, pois])).toThrow(
      new Error("The pois layer's icon is neither a name nor an expression"),
    )
  })

  test('GivenAPoisLayerWithALegacyFunctionIcon_WhenSwappingTheTownHallIcon_ThenItIsRefused', () => {
    // A function object can't be the fallback of a match expression, so it is refused too.
    const pois: LayerSpecification = {
      id: 'pois',
      type: 'symbol',
      source: 'protomaps',
      layout: { 'icon-image': { type: 'interval', stops: [[0, 'building']] } },
    }

    expect(() => withTownHallIcon([background, pois])).toThrow(
      new Error("The pois layer's icon is neither a name nor an expression"),
    )
  })
})

import { screen, within } from '@testing-library/react'
import { expect, test } from 'vitest'
import { renderComponent } from '../test/renderComponent.tsx'
import { Card } from './Card.tsx'
import { NumberTile, NumberTiles } from './NumberTiles.tsx'
import { PageHeader } from './PageHeader.tsx'
import { StatusBadge } from './StatusBadge.tsx'

test('GivenATitleAPathABadgeAndAButton_WhenThePageHeaderRenders_ThenItsHeadingIsTheTitleAlone', () => {
  renderComponent(
    <PageHeader
      title="Import"
      path={['Orders', 'Import']}
      badge={<StatusBadge tone="good">Ready</StatusBadge>}
    >
      <button type="button">Upload</button>
    </PageHeader>,
  )

  expect(screen.getByRole('heading', { level: 1 }).textContent).toBe('Import')
  expect(screen.getByText('Orders › Import')).toBeDefined()
  expect(screen.getByText('Ready')).toBeDefined()
  expect(screen.getByRole('button', { name: 'Upload' })).toBeDefined()
})

test('GivenACardWithAName_WhenRendered_ThenItIsALandmark_AndOneWithoutIsNot', () => {
  renderComponent(
    <>
      <Card aria-label="Dropped orders" tone="refused">
        One order
      </Card>
      <Card>Two orders</Card>
    </>,
  )

  expect(screen.getAllByRole('region')).toEqual([
    screen.getByRole('region', { name: 'Dropped orders' }),
  ])
  expect(screen.getByText('Two orders')).toBeDefined()
})

test('GivenATone_WhenACardOrABadgeRenders_ThenItCarriesThatTone_AndIsPlainWithoutOne', () => {
  renderComponent(
    <>
      <Card aria-label="Tinted" tone="refused" />
      <Card aria-label="White" />
      <StatusBadge tone="good">Ready</StatusBadge>
      <StatusBadge>Draft</StatusBadge>
    </>,
  )

  expect(screen.getByRole('region', { name: 'Tinted' }).dataset.tone).toBe('refused')
  expect(screen.getByRole('region', { name: 'White' }).dataset.tone).toBe('plain')
  expect(screen.getByText('Ready').dataset.tone).toBe('good')
  expect(screen.getByText('Draft').dataset.tone).toBe('plain')
})

test('GivenAnOutlineColour_WhenACardRenders_ThenOnlyThatCardIsOutlinedInIt', () => {
  renderComponent(
    <>
      <Card aria-label="Chosen" outlineColour="#684AFF" />
      <Card aria-label="Other" />
    </>,
  )

  const chosen = screen.getByRole('region', { name: 'Chosen' })
  expect(chosen.dataset.outlined).toBe('true')
  expect(chosen.style.getPropertyValue('--card-outline-colour')).toBe('#684AFF')
  expect(screen.getByRole('region', { name: 'Other' }).dataset.outlined).toBeUndefined()
})

test('GivenNumberTiles_WhenRendered_ThenEachFigureIsPairedWithItsName', () => {
  renderComponent(
    <NumberTiles>
      <NumberTile label="Orders" value={60} />
      <NumberTile label="Distance" value="199 km" note="Baseline: 229 km" />
    </NumberTiles>,
  )

  const names = screen.getAllByRole('term')
  expect(names.map(({ textContent }) => textContent)).toEqual(['Orders', 'Distance'])
  const distance = names[1].parentElement
  if (distance === null) {
    throw new Error('A tile has no element around its name')
  }
  expect(
    within(distance)
      .getAllByRole('definition')
      .map(({ textContent }) => textContent),
  ).toEqual(['199 km', 'Baseline: 229 km'])
})

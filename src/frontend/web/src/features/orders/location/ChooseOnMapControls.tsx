import { Button, Text, VisuallyHidden } from '@mantine/core'
import { useId } from 'react'
import { useTranslation } from 'react-i18next'
import classes from './ChooseOnMapControls.module.css'

/**
 * The controls that place a location without a drag (WCAG 2.2 SC 2.5.7 and 2.1.1, NFR-46, ADR-070).
 * They hold no state: the page says whether the mode is on, and moves the marker. They are separate
 * pieces, because the map comes between the toggle and the centre button in the page's order.
 */

/**
 * Turns the mode on and off in which a click on the map places the location: a mode, so that a click
 * while looking around the map moves nothing. How to use it shows above the button when the page says
 * so, in the place of its text on dragging; it describes the button to a screen reader whenever the
 * button can be used. The page disables it once no save can succeed.
 */
export function ChooseOnMapToggle({
  isOn,
  isDisabled,
  isHintShown,
  onChange,
}: {
  readonly isOn: boolean
  readonly isDisabled: boolean
  readonly isHintShown: boolean
  readonly onChange: (isOn: boolean) => void
}) {
  const { t } = useTranslation('orders')
  const hintId = useId()
  return (
    <>
      <Text id={hintId} size="sm" hidden={!isHintShown}>
        {t('placeLocation.chooseHint')}
      </Text>
      <Button
        variant="default"
        disabled={isDisabled}
        aria-pressed={isOn}
        aria-describedby={isDisabled ? undefined : hintId}
        className={classes.toggle}
        onClick={() => onChange(!isOn)}
      >
        {t('placeLocation.chooseOnMap')}
      </Button>
    </>
  )
}

/**
 * Marks the middle of the map it is put on, which *Use the map's centre* takes. A screen reader finds
 * nothing of it, since the button's name says the same.
 */
export function MapCentreCrosshair() {
  return <div aria-hidden data-testid="map-centre-crosshair" className={classes.crosshair} />
}

/** Places the location at the map's middle, for whoever moves the map with the keyboard. */
export function UseMapCentreButton({
  isDisabled,
  onUse,
}: {
  readonly isDisabled: boolean
  readonly onUse: () => void
}) {
  const { t } = useTranslation('orders')
  return (
    <Button variant="default" disabled={isDisabled} onClick={onUse}>
      {t('placeLocation.useCentre')}
    </Button>
  )
}

/**
 * Tells a screen reader each time the location moves, by a drag too, since it can't see the marker.
 *
 * Two live regions take turns. The words are the same each time, and NVDA says nothing when a region's
 * words are replaced by the same ones, so each move's go where there were none. Both are here before
 * the first move: words that arrive with their region may go unheard.
 *
 * @param moves how often the location has moved since it was last saved or cancelled
 */
export function ChosenAnnouncement({ moves }: { readonly moves: number }) {
  const { t } = useTranslation('orders')
  const words = moves > 0 && t('placeLocation.chosen')
  const isOdd = moves % 2 === 1
  return (
    <>
      <VisuallyHidden aria-live="polite">{isOdd && words}</VisuallyHidden>
      <VisuallyHidden aria-live="polite">{!isOdd && words}</VisuallyHidden>
    </>
  )
}

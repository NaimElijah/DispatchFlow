import { Stack } from '@mantine/core'
import { useId, type ReactNode } from 'react'
import { Card } from '../../components/Card.tsx'
import classes from './FormCard.module.css'

/** What a form's card holds. */
export interface FormCardProps {
  /** What the form does, already translated, such as "Add a depot": the card's name and heading. */
  readonly heading: ReactNode
  /** The form. */
  readonly children: ReactNode
}

/** The card above a list of the fleet's records that holds the form adding one or changing one. */
export function FormCard({ heading, children }: FormCardProps) {
  const headingId = useId()
  return (
    <Card aria-labelledby={headingId}>
      <Stack gap="md">
        <h2 id={headingId} className={classes.heading}>
          {heading}
        </h2>
        <div className={classes.form}>{children}</div>
      </Stack>
    </Card>
  )
}

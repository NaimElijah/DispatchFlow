import type { ReactNode } from 'react'
import type { DeliveryDate } from '../lib/deliveryDate.ts'

/**
 * A delivery date's own element inside a translated text: a machine-readable `<time>`, isolated for
 * direction (NFR-136). Give it to `Trans` as the component of the text's `<date>` marker, which
 * passes the written date as its children; bare elements nested there would lose the inner one.
 */
export function DeliveryDateText({
  date,
  children,
}: {
  readonly date: DeliveryDate
  readonly children?: ReactNode
}) {
  return (
    <bdi>
      <time dateTime={date}>{children}</time>
    </bdi>
  )
}

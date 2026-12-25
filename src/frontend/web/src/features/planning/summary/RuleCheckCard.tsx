import type { components } from '@dispatchflow/api-client'
import { useTranslation } from 'react-i18next'
import { Card } from '../../../components/Card.tsx'
import type { Tone } from '../../../components/tone.ts'
import classes from './RuleCheckCard.module.css'

type RuleCheck = components['schemas']['RuleCheck']

/**
 * What each verdict looks like: its card's tone, and the line of its sign, a tick, a cross or a dash,
 * on a 16 by 16 square. Its words say the same (NFR-46).
 */
const LOOKS = {
  EVERY_RULE_KEPT: { tone: 'good', sign: 'M3 8.5 6.5 12 13 4.5' },
  RULES_BROKEN: { tone: 'refused', sign: 'M4 4l8 8M12 4l-8 8' },
  NOT_YET_CHECKED: { tone: 'warning', sign: 'M4 8h8' },
} as const satisfies Record<RuleCheck, { tone: Tone; sign: string }>

/**
 * What the validator says of a plan's routes (BR-42, FR-395), as the core gives it: the screen never
 * works it out from the plan's state, since the client never decides feasibility (TS §10).
 */
export function RuleCheckCard({ ruleCheck }: { readonly ruleCheck: RuleCheck }) {
  const { t } = useTranslation('planning')
  const { tone, sign } = LOOKS[ruleCheck]
  return (
    <Card tone={tone}>
      <div className={classes.verdict} data-tone={tone}>
        <svg aria-hidden focusable="false" viewBox="0 0 16 16" className={classes.sign}>
          <path d={sign} />
        </svg>
        <div>
          <p className={classes.text}>{t(`ruleCheck.${ruleCheck}.text`)}</p>
          <p className={classes.detail}>{t(`ruleCheck.${ruleCheck}.detail`)}</p>
        </div>
      </div>
    </Card>
  )
}

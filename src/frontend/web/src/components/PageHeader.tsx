import type { ReactNode } from 'react'
import classes from './PageHeader.module.css'

/** What stands at the top of a page. */
export interface PageHeaderProps {
  /** The page's one heading of level 1. */
  readonly title: ReactNode
  /** Where the page is, from its area to itself, already translated, such as Orders, Import. */
  readonly path?: readonly string[]
  /** What stands beside the heading, such as a `StatusBadge`. */
  readonly badge?: ReactNode
  /** The page's buttons, its main action last. */
  readonly children?: ReactNode
}

/**
 * The top of every page: where it is, its heading, and its buttons at the far side (ADR-216). The
 * path is text, not links: the menu above it leads to the same pages.
 */
export function PageHeader({ title, path = [], badge, children }: PageHeaderProps) {
  return (
    <div className={classes.header}>
      <div>
        {path.length > 0 && <p className={classes.path}>{path.join(' › ')}</p>}
        <div className={classes.heading}>
          <h1 className={classes.title}>{title}</h1>
          {badge}
        </div>
      </div>
      {children !== undefined && <div className={classes.actions}>{children}</div>}
    </div>
  )
}

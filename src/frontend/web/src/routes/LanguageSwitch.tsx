import {
  isLanguage,
  languageNames,
  languageShortNames,
  languages,
  type Language,
} from '@dispatchflow/i18n'
import { UnstyledButton } from '@mantine/core'
import { useRouteContext } from '@tanstack/react-router'
import { useTranslation } from 'react-i18next'
import { defaultLanguage } from '../lib/languageSetting.ts'
import classes from './LanguageSwitch.module.css'

/**
 * Chooses the interface language (FR-124): one button per language, the open one pressed. The
 * choice turns the whole app at once and is kept for later visits in this browser, until FR-124
 * keeps it on the account (ADR-143, ADR-216).
 *
 * Each button shows its language's short name and is named by the full one, both in that language,
 * so a reader finds their own whatever the screen's language is (WCAG 2.2 SC 3.1.2).
 */
export function LanguageSwitch() {
  const { t, i18n } = useTranslation('shell')
  const { languageSetting } = useRouteContext({ from: '__root__' })
  const current = isLanguage(i18n.language) ? i18n.language : defaultLanguage

  function choose(language: Language) {
    languageSetting.save(language)
    // The strings are bundled, so the change completes at once and its promise cannot fail.
    void i18n.changeLanguage(language)
  }

  return (
    <div role="group" aria-label={t('language')} className={classes.switch}>
      {languages.map((language) => (
        <UnstyledButton
          key={language}
          lang={language}
          aria-label={languageNames[language]}
          aria-pressed={language === current}
          className={classes.option}
          onClick={() => choose(language)}
        >
          {languageShortNames[language]}
        </UnstyledButton>
      ))}
    </div>
  )
}

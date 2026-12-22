import { Stack, Text } from '@mantine/core'
import { useTranslation } from 'react-i18next'
import { Card } from './Card.tsx'
import { PageHeader } from './PageHeader.tsx'
import { usePageTitle } from './usePageTitle.ts'

/** What an area's page shows until the ticket that builds its screen replaces it. */
export interface NotBuiltPageProps {
  /** The page's title, already translated. */
  title: string
  /** Where the page is, as `PageHeader` takes it. */
  path?: readonly string[]
}

/** A page with its title and a line saying its screen is not built yet. */
export function NotBuiltPage({ title, path }: NotBuiltPageProps) {
  const { t } = useTranslation('shell')
  usePageTitle(title)

  return (
    <Stack gap="md">
      <PageHeader title={title} path={path} />
      <Card>
        <Text>{t('notBuilt')}</Text>
      </Card>
    </Stack>
  )
}

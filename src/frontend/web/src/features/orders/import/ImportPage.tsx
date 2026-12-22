import { useTranslation } from 'react-i18next'
import { NotBuiltPage } from '../../../components/NotBuiltPage.tsx'

/** The import page, where an orders file is uploaded and previewed (#224). Not built yet. */
export function ImportPage() {
  const { t } = useTranslation('shell')
  const title = t('navigation.import')
  return <NotBuiltPage title={title} path={[t('navigation.orders'), title]} />
}

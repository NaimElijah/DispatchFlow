import type { orders as english } from '../en/orders.ts'
import type { Strings } from '../strings.ts'

/** The Hebrew strings of the Orders area, key for key with `en/orders.ts`. */
export const orders: Strings<typeof english> = {
  flagged: {
    title: 'כתובות מסומנות',
    caption: 'לקוחות שהכתובת שלהם מסומנת',
    loading: 'טוען את הכתובות המסומנות…',
    columns: {
      name: 'לקוח',
      address: 'הכתובת כפי שהוקלדה',
      flags: 'סימוני כתובת',
    },
    filter: {
      label: 'הצגת לקוחות שסומנו',
      withoutImport: 'מכל סיבה מלבד ייבוא',
      any: 'מכל סיבה',
    },
    showEvery: 'הצגת כל הלקוחות המסומנים',
    empty: 'אין לקוח שהכתובת שלו מסומנת.',
    noneMatch: 'אין לקוח מסומן שמתאים לסינון הזה.',
  },
  addressFlags: {
    NO_MATCH: 'לא נמצאה התאמה',
    PARTIAL_MATCH: 'מוקם רק בקירוב: הבית לא ודאי, או שנמצאו רק הרחוב או העיר',
    AMBIGUOUS_MATCH: 'כמה מיקומים אפשריים',
    OUTSIDE_SERVICE_AREA: 'מחוץ לאזור השירות',
    FAR_FROM_ROAD: 'רחוק מכביש',
    CREATED_BY_IMPORT: 'נוצר בייבוא',
  },
}

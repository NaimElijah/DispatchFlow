import type { fleet as english } from '../en/fleet.ts'
import type { Strings } from '../strings.ts'

/** The Hebrew strings of the Fleet area, key for key with `en/fleet.ts`. */
export const fleet: Strings<typeof english> = {
  depots: {
    title: 'מרכזי הפצה',
    caption: 'המקומות שמהם מסלולים יוצאים ושאליהם הם חוזרים',
    loading: 'מרכזי ההפצה נטענים…',
    empty: 'עדיין לא נוסף מרכז הפצה.',
    add: 'הוספת מרכז הפצה',
    change: 'שינוי',
    changeNamed: 'שינוי {{name}}',
    columns: {
      name: 'מרכז הפצה',
      location: 'מיקום',
      hours: 'שעות פתיחה',
      status: 'מצב',
      actions: 'פעולות',
    },
    noLocation: 'אין מיקום',
    noHours: 'לא הוגדרו',
    active: 'פעיל',
    retired: 'הוצא משימוש',
  },
  depotForm: {
    addTitle: 'הוספת מרכז הפצה',
    changeTitle: 'שינוי <name>{{name}}</name>',
    name: 'שם מרכז ההפצה',
    latitude: 'קו רוחב',
    latitudeHint: 'במעלות, למשל 31.2586832.',
    longitude: 'קו אורך',
    longitudeHint: 'במעלות, למשל 34.7976453.',
    withoutLocation:
      'בלי מיקום, אף מסלול לא יוצא ממרכז ההפצה הזה ולא חוזר אליו. אפשר לשמור עכשיו ולהוסיף את המיקום אחר כך.',
    hours: 'שעות פתיחה',
    hoursHint: 'יש להשאיר את שתי השעות ריקות אם מסלולים יכולים לצאת ולחזור בכל שעה.',
    save: 'שמירת מרכז ההפצה',
    cancel: 'ביטול',
    saved: 'מרכז ההפצה נשמר.',
    savedWithoutLocation:
      'מרכז ההפצה נשמר. עד שיהיה לו מיקום, אף מסלול לא יוצא ממנו ולא חוזר אליו.',
    partlySaved: 'השם והמיקום נשמרו. שעות הפתיחה לא נשמרו.',
    reloadFailed:
      'הטעינה מחדש לא הצליחה. מה שהוקלד עדיין כאן. יש לבדוק את החיבור לאינטרנט וללחוץ שוב על "טעינה מחדש".',
  },
}

import type { fleet as english } from '../en/fleet.ts'
import type { Strings } from '../strings.ts'

/** The Hebrew strings of the Fleet area, key for key with `en/fleet.ts`. */
export const fleet: Strings<typeof english> = {
  cancel: 'ביטול',
  list: {
    change: 'שינוי',
    changeNamed: 'שינוי {{name}}',
    status: 'מצב',
    actions: 'פעולות',
    active: 'פעיל',
    retired: 'הוצא משימוש',
  },
  depots: {
    title: 'מרכזי הפצה',
    caption: 'המקומות שמהם מסלולים יוצאים ושאליהם הם חוזרים',
    loading: 'מרכזי ההפצה נטענים…',
    empty: 'עדיין לא נוסף מרכז הפצה.',
    add: 'הוספת מרכז הפצה',
    columns: {
      name: 'מרכז הפצה',
      location: 'מיקום',
      hours: 'שעות פתיחה',
    },
    noLocation: 'אין מיקום',
    noHours: 'לא הוגדרו',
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
    saved: 'מרכז ההפצה נשמר.',
    savedWithoutLocation:
      'מרכז ההפצה נשמר. עד שיהיה לו מיקום, אף מסלול לא יוצא ממנו ולא חוזר אליו.',
    partlySaved: 'השם והמיקום נשמרו. שעות הפתיחה לא נשמרו.',
  },
}

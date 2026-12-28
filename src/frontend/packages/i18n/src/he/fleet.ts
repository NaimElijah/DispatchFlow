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
    partlySaved: 'השם והמיקום נשמרו. ייתכן ששעות הפתיחה לא נשמרו.',
    reloadFailed: 'הטעינה מחדש לא הצליחה. מה שהוקלד עדיין כאן. יש ללחוץ שוב על "טעינה מחדש".',
  },
  vehicles: {
    title: 'רכבים',
    caption: 'הרכבים שמבצעים את המסלולים',
    loading: 'רשימת הרכבים נטענת…',
    empty: 'עדיין לא נוסף רכב.',
    add: 'הוספת רכב',
    active: 'רכבים פעילים: {{active}} מתוך {{limit}}',
    full: 'בצי כבר יש את המספר המרבי של רכבים פעילים: {{limit}}. אפשר להוסיף רכב רק אחרי שרכב אחר יוצא משימוש.',
    columns: {
      name: 'רכב',
      plate: 'מספר רישוי',
      weight: 'קיבולת משקל',
      volume: 'קיבולת נפח',
      startDepot: 'מרכז הפצה ליציאה',
      endDepot: 'מרכז הפצה לחזרה',
    },
  },
  vehicleForm: {
    addTitle: 'הוספת רכב',
    changeTitle: 'שינוי <name>{{name}}</name>',
    name: 'שם הרכב',
    plate: 'מספר רישוי',
    plateHint: 'עם רווחים ומקפים או בלעדיהם.',
    weight: 'קיבולת משקל',
    volume: 'קיבולת נפח',
    startDepot: 'מרכז הפצה ליציאה',
    endDepot: 'מרכז הפצה לחזרה',
    save: 'שמירת הרכב',
    saved: 'הרכב נשמר.',
    reloadFailed: 'הטעינה מחדש לא הצליחה. מה שהוקלד עדיין כאן. יש ללחוץ שוב על "טעינה מחדש".',
    noDepot:
      'כל רכב יוצא ממרכז הפצה וחוזר למרכז הפצה, ואין מרכז הפצה בשימוש. יש להוסיף קודם מרכז הפצה.',
    toDepots: 'למרכזי ההפצה',
  },
}

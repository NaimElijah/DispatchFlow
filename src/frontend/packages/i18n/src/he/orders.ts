import type { orders as english } from '../en/orders.ts'
import type { Strings } from '../strings.ts'

/** The Hebrew strings of the Orders area, key for key with `en/orders.ts`. */
export const orders: Strings<typeof english> = {
  customerForm: {
    title: 'לקוח חדש',
    intro:
      'יש להזין את פרטי הלקוח. הכתובת ממוקמת על המפה אחרי השמירה; כתובת מוטלת בספק מופיעה בכתובות המסומנות.',
    name: 'שם הלקוח',
    phone: 'טלפון',
    address: 'כתובת',
    note: 'הערות לנהגים',
    noteHint: 'הנהגים רואים אותן בכל עצירה אצל הלקוח הזה.',
    window: 'חלון משלוח ברירת מחדל',
    windowHint: 'כדי להשתמש בחלון ברירת המחדל של החברה, יש להשאיר את שתי השעות ריקות.',
    serviceTime: 'זמן שירות ברירת מחדל',
    serviceTimeHint: 'רק עם חלון. אם השדה ריק, צריך להזין זמן שירות בכל הזמנה.',
    save: 'שמירת הלקוח',
    saved: 'הלקוח נשמר.',
  },
  flagged: {
    title: 'כתובות מסומנות',
    caption: 'לקוחות שהכתובת שלהם מסומנת',
    loading: 'טוען את הכתובות המסומנות…',
    columns: {
      name: 'לקוח',
      address: 'הכתובת כפי שהוקלדה',
      flags: 'סימוני כתובת',
      place: 'מיקום',
    },
    placeLink: 'קביעת מיקום',
    filter: {
      label: 'הצגת לקוחות שסומנו',
      withoutImport: 'מכל סיבה מלבד ייבוא',
      any: 'מכל סיבה',
    },
    showEvery: 'הצגת כל הלקוחות המסומנים',
    empty: 'אין לקוח שהכתובת שלו מסומנת.',
    noneMatch: 'אין לקוח מסומן שמתאים לסינון הזה.',
  },
  placeLocation: {
    title: 'כתובות לבדיקה',
    count:
      'מוצגים {{shown}} מתוך {{total}} לקוחות מסומנים. סימון אף פעם לא חוסם את חישוב המסלולים.',
    cards: 'לקוחות מסומנים',
    check: 'לבדיקה',
    heading: 'קביעת המיקום של <name>{{name}}</name>',
    instructions:
      'יש לגרור את המיקום אל כניסת המשלוחים ולשמור. מיקום שנקבע ידנית נשמר גם אחרי כל תשובה מאוחרת יותר של איתור הכתובת.',
    missing:
      'לכתובת הזו עדיין אין מיקום, ולכן הסמן מתחיל במרכז העיר. יש לגרור אותו אל כניסת המשלוחים.',
    marker: 'המיקום של {{name}}',
    oldMarker: 'המיקום לפני ההזזה',
    save: 'שמירת המיקום',
    cancel: 'ביטול',
    saved: 'המיקום נשמר.',
    changed:
      'פרטי הלקוח השתנו בזמן קביעת המיקום. הנקודה שנבחרה עדיין על המפה: יש לבדוק אותה ולשמור שוב.',
    notListed:
      'הלקוח הזה לא ברשימת הכתובות המסומנות: אין ספק לגבי הכתובת שלו, או שהלקוח הוצא משימוש.',
    backToList: 'חזרה לכתובות המסומנות',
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

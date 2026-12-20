import type { planning as english } from '../en/planning.ts'
import type { Strings } from '../strings.ts'

/** A failure that trying again may pass, and the administrator hears of if it doesn't. */
const solveAgain = 'יש לחשב שוב. אם זה חוזר, יש לפנות למנהל המערכת.'

/** The Hebrew strings of the Planning area, key for key with `en/planning.ts`. */
export const planning: Strings<typeof english> = {
  heading: 'תוכנית ליום <date>{{date}}</date>',
  title: 'תוכנית ליום {{date}}',
  deliveryDate: 'תאריך חלוקה',
  loading: 'התוכנית נטענת',
  noPlan: 'אין תוכנית לתאריך הזה.',
  openPlan: 'פתיחת תוכנית',
  planStatus: 'מצב התוכנית: {{status}}',
  status: {
    DRAFT: 'טיוטה',
    SOLVING: 'בחישוב',
    READY: 'מוכנה',
    PUBLISHED: 'פורסמה',
    COMPLETED: 'הושלמה',
    CANCELLED: 'בוטלה',
    ABANDONED: 'נזנחה, לא פורסמה',
  },
  solve: {
    title: 'חישוב מסלולים',
    limit: 'מגבלת זמן',
    limitHint: 'מ־{{min}} עד {{max}} שניות',
    submit: 'חישוב מסלולים',
    requestedAt: 'התבקש בשעה <time>{{time}}</time>',
    phase: {
      QUEUED: 'ממתין בתור',
      BUILDING_MATRIX: 'זמני הנסיעה מחושבים',
      RUNNING: 'מתבצע חיפוש של המסלולים הטובים ביותר',
      SUCCEEDED: 'לקראת סיום',
      FAILED: 'לקראת סיום',
    },
    searchTime: 'זמן החיפוש',
    elapsed: '{{elapsed}} מתוך {{limit}}',
    overrun: 'חריגה של {{overrun}} מהמגבלה של {{limit}}',
    succeeded: {
      text: 'חישוב המסלולים הסתיים.',
      nextStep: 'התוכנית מוכנה.',
    },
    planChanged: {
      text: 'התוכנית השתנתה אחרי שנפתחה כאן, ולכן הבקשה לא התקבלה.',
      nextStep: 'המסך מציג עכשיו את התוכנית כפי שהיא. יש לבדוק אותה לפני שמחשבים שוב.',
    },
  },
  solveFailures: {
    QUEUED_TOO_LONG: {
      text: 'החישוב המתין בתור זמן רב מדי, ולכן נעצר.',
      nextStep: 'יש להמתין כמה דקות ולחשב שוב.',
    },
    MATRIX_TOO_LONG: {
      text: 'חישוב זמני הנסיעה נמשך זמן רב מדי, ולכן החישוב נעצר.',
      nextStep: solveAgain,
    },
    OVERRAN: {
      text: 'החיפוש חרג יותר מדי ממגבלת הזמן, ולכן נעצר.',
      nextStep: solveAgain,
    },
    OPTIMIZER_UNAVAILABLE: {
      text: 'לא ניתן היה להתחבר לשירות שמחשב את המסלולים.',
      nextStep: solveAgain,
    },
    ROAD_NETWORK_UNAVAILABLE: {
      text: 'לא ניתן היה לחשב את זמני הנסיעה, כי שירות הדרכים לא היה זמין.',
      nextStep: solveAgain,
    },
    INTERRUPTED: {
      text: 'החישוב הופסק לפני שהסתיים.',
      nextStep: solveAgain,
    },
    DATE_PASSED: {
      text: 'תאריך החלוקה עבר לפני שהחישוב הסתיים.',
      nextStep: 'יש לבחור את היום או תאריך מאוחר יותר.',
    },
    NO_ORDERS: {
      text: 'אין הזמנות לחלוקה בתאריך הזה.',
      nextStep: 'יש להוסיף או לייבא הזמנות לתאריך הזה ולחשב שוב.',
    },
    VALIDATOR_REJECTED: {
      text: 'המסלולים שנמצאו הפרו כלל תכנון, ולכן לא נעשה בהם שימוש.',
      nextStep: solveAgain,
    },
    LOCK_NOT_HONOURED: {
      text: 'לא ניתן היה לשמור מסלול נעול כפי שהוא.',
      nextStep: 'יש לבטל את נעילת המסלול או לשנות את התחנות שלו, ולחשב שוב.',
    },
    SOLVER_FAILED: {
      text: 'החיפוש אחר מסלולים נכשל לפני שהסתיים.',
      nextStep: solveAgain,
    },
    NO_SOLUTION_WITHIN_BUDGET: {
      text: 'לא נמצאו מסלולים במסגרת מגבלת הזמן.',
      nextStep: 'יש לחשב שוב עם מגבלת זמן ארוכה יותר.',
    },
    REQUEST_REFUSED: {
      text: 'השירות שמחשב את המסלולים דחה את הבקשה. זו תקלה במערכת, לא בנתונים שלך.',
      nextStep: 'יש לפנות למנהל המערכת.',
    },
  },
  unknownSolveFailure: {
    text: 'חישוב המסלולים נכשל.',
    nextStep: solveAgain,
  },
}

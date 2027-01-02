import type { planning as english } from '../en/planning.ts'
import type { Strings } from '../strings.ts'

/** The next step for a solve failure that a retry may fix, and who to tell if it keeps failing. */
const solveAgain = 'יש לחשב שוב. אם זה חוזר, יש לפנות למנהל המערכת.'

/** The Hebrew strings of the Planning area, key for key with `en/planning.ts`. */
export const planning: Strings<typeof english> = {
  heading: 'תוכנית ליום <date>{{date}}</date>',
  title: 'תוכנית ליום {{date}}',
  loading: 'התוכנית נטענת',
  noPlan: 'אין תוכנית לתאריך הזה.',
  openPlan: 'פתיחת תוכנית',
  details: 'פרטי התוכנית',
  planStatus: '<word>מצב התוכנית:</word> {{status}}',
  status: {
    DRAFT: 'טיוטה',
    SOLVING: 'בחישוב',
    READY: 'מוכנה',
    PUBLISHED: 'פורסמה',
    COMPLETED: 'הושלמה',
    CANCELLED: 'בוטלה',
    ABANDONED: 'נזנחה, לא פורסמה',
  },
  ruleCheck: {
    EVERY_RULE_KEPT: {
      text: 'בדיקת התוכנית: כל הכללים נשמרים',
      detail: 'חלונות זמן · קיבולת · משמרות · מרכזי הפצה',
    },
    RULES_BROKEN: {
      text: 'בדיקת התוכנית: יש הפרה של כלל',
      detail: 'לפחות מסלול אחד מפר כלל תכנון.',
    },
    NOT_YET_CHECKED: {
      text: 'בדיקת התוכנית: עדיין לא נבדקה',
      detail: 'מסלול השתנה אחרי הבדיקה האחרונה.',
    },
  },
  numbers: {
    orders: 'הזמנות',
    planned: 'שובצו',
    dropped: 'לא שובצו',
    vehicles: 'רכבים',
    distance: 'מרחק',
    driving: 'נסיעה',
    notKnown: 'עדיין לא ידוע',
  },
  routes: {
    title: 'מסלולים',
    none: 'אף רכב לא נוסע בתוכנית הזאת.',
    number: '<word>מסלול</word> {{index}}',
    stops_one: 'תחנה אחת',
    stops_two: 'שתי תחנות',
    stops_other: '{{count}} תחנות',
    load: '{{load}} / {{capacity}}',
    loadNotKnown: 'המטען לא ידוע',
    vehicleNotKnown: 'רכב לא ידוע',
    driver: 'נהג:',
    driverNotKnown: 'נהג לא ידוע',
    withdrawn: 'הוצא',
    selected: 'נבחר:',
    choose: 'יש לבחור מסלול כדי לראות את התחנות שלו.',
  },
  stops: {
    title: 'התחנות של מסלול {{index}}',
    ofChosenRoute: 'התחנות של המסלול שנבחר',
    none: 'אין תחנות במסלול הזה.',
    select: 'תחנה {{number}}',
    notTimed: 'ללא זמן',
    columns: {
      number: '#',
      arrival: 'הגעה',
      order: 'הזמנה',
      customer: 'לקוח',
      address: 'כתובת',
      window: 'חלון זמן',
      weight: 'ק״ג',
      loadAfter: 'מטען אחרי (ק״ג)',
    },
  },
  map: {
    legend: 'מקרא המפה',
    depot: 'מרכז הפצה',
    dropped: 'הזמנה שלא שובצה',
    routesNotDrawn_one: 'לא מוצג על המפה: מסלול {{routes}}.',
    routesNotDrawn_two: 'לא מוצגים על המפה: מסלולים {{routes}}.',
    routesNotDrawn_other: 'לא מוצגים על המפה: מסלולים {{routes}}.',
    noRouteDrawn: 'אף מסלול לא מוצג על המפה.',
    noStopsShown: 'לא ניתן היה לקרוא את ההזמנות לתאריך הזה, ולכן המפה לא מציגה תחנות.',
  },
  solve: {
    title: 'חישוב מסלולים',
    submit: 'חישוב מסלולים',
    submitAgain: 'חישוב מסלולים שוב',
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
      nextStep: solveAgain,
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
  timeOnDate: '{{time}} ביום {{date}}',
  loadingName: 'הפרטים נטענים…',
  dropped: {
    title: 'הזמנות שלא שובצו',
    none: 'כל ההזמנות בתוכנית הזאת שובצו.',
    unnamedOrder: 'הזמנה שפרטיה לא נמצאו',
    reasons: {
      MISSING_LOCATION: '<reason>אין מיקום:</reason> לכתובת של הלקוח עדיין אין מיקום',
      NO_VEHICLE_AVAILABLE: {
        alone: '<reason>אין רכב:</reason> אף רכב לא יכול לצאת למסלול בתאריך הזה',
        withExcluded:
          '<reason>אין רכב:</reason> אף רכב לא יכול לצאת למסלול בתאריך הזה; הרכבים שנשארו בחוץ מופיעים למטה',
      },
      UNREACHABLE_LOCATION:
        '<reason>אין גישה:</reason> אף רכב לא יכול להגיע אליה בכביש ולחזור למרכז ההפצה שלו',
      REMOVED_BY_DISPATCHER: '<reason>הוסרה:</reason> סדרן הוציא אותה מהמסלול שלה',
      PIN_NOT_HONOURED: {
        vehicleOut:
          '<reason>הצמדה:</reason> לרכב שאליו היא מוצמדת<vehicle/> אין מסלול בתוכנית הזאת',
        vehicleUnable: '<reason>הצמדה:</reason> הרכב שאליו היא מוצמדת<vehicle/> לא יכול לשרת אותה',
        driverOut: '<reason>הצמדה:</reason> לנהג שאליו היא מוצמדת אין מסלול בתוכנית הזאת',
        driverUnable: '<reason>הצמדה:</reason> הנהג שאליו היא מוצמדת לא יכול לשרת אותה',
      },
      CAPACITY: {
        weight: '<reason>קיבולת:</reason> {{weight}}; הרכב הגדול ביותר נושא {{largestWeight}}',
        volume: '<reason>קיבולת:</reason> {{volume}}; הרכב הגדול ביותר נושא {{largestVolume}}',
        weightAndVolume:
          '<reason>קיבולת:</reason> {{weight}} וגם {{volume}}; הרכבים הגדולים ביותר נושאים {{largestWeight}} וגם {{largestVolume}}',
        noOneVehicle:
          '<reason>קיבולת:</reason> {{weight}} וגם {{volume}}; אין רכב אחד שנושא את שניהם, אף שהגדולים ביותר נושאים {{largestWeight}} וגם {{largestVolume}}',
      },
      TIME_WINDOW:
        '<reason>חלון זמן:</reason> הוא מסתיים בשעה {{windowEnd}}; ההגעה המוקדמת ביותר היא בשעה {{earliestArrival}}',
      SHIFT:
        '<reason>משמרת:</reason> החזרה המאוחרת ביותר שהמשמרת מאפשרת היא בשעה {{latestReturn}}; החזרה המוקדמת ביותר היא בשעה {{earliestReturn}}',
      DEPOT_HOURS:
        '<reason>שעות מרכז ההפצה:</reason> מרכז ההפצה נסגר בשעה {{depotCloses}}; החזרה המוקדמת ביותר היא בשעה {{earliestReturn}}',
      VEHICLE_LIMIT: '<reason>מגבלת רכב:</reason> מגבלה על הרכבים לא מאפשרת לשבץ אותה',
      DISPLACED: '<reason>אין מקום:</reason> לבדה היא הייתה נכנסת, אבל הזמנות אחרות תפסו את מקומה',
    },
  },
  excluded: {
    title: 'רכבים שנשארו בחוץ',
    unnamedVehicle: 'רכב שפרטיו לא נמצאו',
    causes: {
      DEPOT_WITHOUT_LOCATION: 'למרכז ההפצה שממנו הוא יוצא או שאליו הוא חוזר אין מיקום.',
      NO_ROAD_BETWEEN_DEPOTS: 'אין דרך ממרכז ההפצה שממנו הוא יוצא אל זה שאליו הוא חוזר.',
      VEHICLE_UNAVAILABLE: 'הוא סומן כלא זמין לפני שהגיע לתחנה כלשהי.',
      NO_DRIVER: 'הוא נשאר בלי נהג לפני שהגיע לתחנה כלשהי.',
      SHIFT_RAN_OUT: 'המשמרת של הנהג שלו נגמרה לפני שהגיע לתחנה כלשהי.',
      ROUTE_FINISHED: 'הנהג שלו סיים את המסלול.',
      WITHDRAWN: 'הוא הוצא מהמסלול שלו אחרי שכבר הגיע לתחנות.',
    },
    unknownCause: 'החישוב השאיר את הרכב הזה בחוץ.',
  },
}

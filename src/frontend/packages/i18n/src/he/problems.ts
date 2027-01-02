import type { problems as english } from '../en/problems.ts'
import type { Strings } from '../strings.ts'

/**
 * What to say when the app and the server disagree on the contract: the server could not take a
 * request, or refused a field that the form doesn't have.
 */
const appMismatch = {
  text: 'האפליקציה והשרת אינם תואמים.',
  nextStep: 'יש לטעון את הדף מחדש כדי לקבל את הגרסה העדכנית של האפליקציה, ולנסות שוב.',
}

/** The Hebrew texts of refused requests, key for key with `en/problems.ts`. */
export const problems: Strings<typeof english> = {
  codes: {
    INVALID_REQUEST: {
      text: 'חלק מהפרטים שנשלחו לא התקבלו.',
      nextStep: 'יש לתקן את השדות המסומנים ולשמור שוב.',
    },
    ACCESS_TOKEN_REFUSED: {
      text: 'ההתחברות שלך הסתיימה.',
      nextStep: 'יש להתחבר שוב כדי להמשיך.',
    },
    NOT_FOUND: {
      text: 'הרשומה הזאת כבר לא קיימת.',
      nextStep: 'יש לחזור לרשימה ולפתוח אותה מחדש.',
    },
    STALE_VERSION: {
      text: 'מישהו אחר שינה את הרשומה אחרי שנפתחה כאן, ולכן השינויים לא נשמרו.',
      nextStep:
        'השינויים עדיין מופיעים במסך. יש לטעון מחדש כדי לראות את הרשומה כפי שהיא עכשיו, ואז לבצע את השינויים שוב.',
    },
    TRY_AGAIN_LATER: {
      text: 'השרת עמוס ולא הצליח להשלים את הפעולה כרגע.',
      nextStep: 'יש לנסות שוב בעוד כמה שניות.',
    },
    UNEXPECTED_ERROR: {
      text: 'משהו השתבש בשרת. ייתכן שהשינוי נשמר.',
      nextStep: 'יש לטעון את הדף מחדש ולבדוק, לפני ששולחים אותו שוב.',
    },
    BODY_TOO_LARGE: {
      text: 'מה שנשלח גדול מדי.',
      nextStep: 'יש לשלוח משהו קטן יותר, למשל קובץ קטן יותר.',
    },
    NO_SUCH_OPERATION: appMismatch,
    METHOD_NOT_ALLOWED: appMismatch,
    NOT_ACCEPTABLE: appMismatch,
    UNSUPPORTED_MEDIA_TYPE: appMismatch,
    UNREADABLE_BODY: appMismatch,
    UNKNOWN_PROPERTY: appMismatch,
    DUPLICATE_PROPERTY: appMismatch,
    WRONG_TYPE: appMismatch,
    MISSING_PARAMETER: appMismatch,
    REQUIRED: {
      text: 'זהו שדה חובה.',
      nextStep: 'יש למלא אותו.',
    },
    WRONG_SIZE: {
      text: 'האורך אינו מתאים.',
      nextStep: 'יש לשנות את האורך ולשמור שוב.',
    },
    TOO_SMALL: {
      text: 'הערך קטן מהמותר.',
      nextStep: 'יש להזין ערך גדול יותר.',
    },
    TOO_LARGE: {
      text: 'הערך גדול מהמותר.',
      nextStep: 'יש להזין ערך קטן יותר.',
    },
    WRONG_FORMAT: {
      text: 'הערך אינו בתבנית הנכונה.',
      nextStep: 'יש לבדוק את מה שהוזן ולתקן.',
    },
    INVALID_VALUE: {
      text: 'הערך הזה אינו מותר.',
      nextStep: 'יש להזין או לבחור ערך אחר.',
    },
    NONEXISTENT_LOCAL_TIME: {
      text: 'השעה הזאת לא קיימת ביום הזה: השעון מדלג עליה במעבר לשעון קיץ.',
      nextStep: 'יש לבחור שעה מחוץ לשעה שהשעון מדלג עליה.',
    },
    OUTSIDE_THE_DAY: {
      text: 'השעה הזאת מחוץ ליום.',
      nextStep: 'יש לבחור שעה בתוך אותו יום.',
    },
    INVALID_TIME_WINDOW: {
      text: 'החלון מסתיים לפני שהוא מתחיל.',
      nextStep: 'יש לבחור שעת סיום מאוחרת משעת ההתחלה.',
    },
    INVALID_PHONE_NUMBER: {
      text: 'זה אינו מספר טלפון תקין.',
      nextStep: 'יש להזין את המספר המלא עם הקידומת, למשל 050-001-2345.',
    },
    NON_POSITIVE_QUANTITY: {
      text: 'הכמות חייבת להיות גדולה מאפס.',
      nextStep: 'יש להזין כמות גדולה מאפס.',
    },
    QUANTITY_OUT_OF_RANGE: {
      text: 'הכמות גדולה מדי, או שיש בה יותר משתי ספרות אחרי הנקודה.',
      nextStep: 'יש להזין כמות קטנה יותר, עם שתי ספרות לכל היותר אחרי הנקודה.',
    },
    TEXT_TOO_LONG: {
      text: 'הטקסט ארוך מדי.',
      nextStep: 'יש לקצר אותו ל־{{maxLength}} תווים לכל היותר.',
    },
    TEXT_HAS_FORBIDDEN_CHARACTERS: {
      text: 'בטקסט יש תווים שלא ניתן לשמור.',
      nextStep: 'יש להסיר תווים חריגים ולשמור שוב.',
    },
    DATE_OUT_OF_RANGE: {
      text: 'התאריך רחוק מדי בעבר או בעתיד.',
      nextStep: 'יש לבחור תאריך קרוב יותר.',
    },
    PRIORITY_OUT_OF_RANGE: {
      text: 'העדיפות מחוץ לטווח המותר.',
      nextStep: 'יש לבחור עדיפות מהטווח שהשדה מציג.',
    },
    INVALID_COORDINATES: {
      text: 'זו אינה נקודה על המפה.',
      nextStep: 'יש למקם את המיקום מחדש.',
    },
    BLANK_DEPOT_NAME: {
      text: 'חסר שם למרכז ההפצה.',
      nextStep: 'יש להזין את השם ולשמור שוב.',
    },
    INVALID_DEPOT_HOURS: {
      text: 'שעת הסגירה אינה מאוחרת משעת הפתיחה.',
      nextStep: 'יש לבחור שעת סגירה מאוחרת משעת הפתיחה.',
    },
    UNKNOWN_DEPOT: {
      text: 'מרכז ההפצה הזה כבר לא בשימוש.',
      nextStep: 'יש לבחור מרכז הפצה שבשימוש.',
    },
    BLANK_VEHICLE_NAME: {
      text: 'חסר שם לרכב.',
      nextStep: 'יש להזין את השם ולשמור שוב.',
    },
    INVALID_PLATE: {
      text: 'מספר רישוי יכול לכלול עד 10 ספרות ואותיות באנגלית.',
      nextStep: 'יש לבדוק את המספר. אפשר לכתוב אותו עם רווחים ומקפים.',
    },
    FLEET_FULL: {
      text: 'בצי כבר יש את המספר המרבי של רכבים פעילים: {{limit}}.',
      nextStep: 'אפשר להוסיף רכב רק אחרי שרכב אחר יוצא משימוש.',
    },
    DUPLICATE_VEHICLE_NAME: {
      text: 'לרכב פעיל אחר כבר יש את השם הזה, או שם שנראה כמוהו.',
      nextStep: 'יש לבחור שם אחר.',
    },
    DUPLICATE_PLATE: {
      text: 'לרכב פעיל אחר כבר יש את מספר הרישוי הזה.',
      nextStep: 'יש לבדוק את המספר. ייתכן שהרכב כבר נמצא ברשימה.',
    },
    UNKNOWN_VEHICLE: {
      text: 'הרכב הזה לא נמצא בצי.',
      nextStep: 'יש לסגור את הטופס ולבחור רכב מהרשימה.',
    },
    VEHICLE_NOT_ACTIVE: {
      text: 'הרכב הזה כבר לא בשימוש.',
      nextStep: 'יש לבחור רכב שבשימוש.',
    },
    VEHICLE_ALREADY_ASSIGNED: {
      text: 'הרכב הזה כבר משויך לנהג אחר בתאריך הזה.',
      nextStep: 'יש לבחור רכב אחר, או לקחת אותו קודם מהנהג האחר.',
    },
    DRIVER_NOT_ROSTERED: {
      text: 'לנהג הזה אין משמרת בתאריך הזה.',
      nextStep: 'יש להוסיף לנהג משמרת, ואז לבחור רכב.',
    },
    DRIVER_ALREADY_HAS_VEHICLE: {
      text: 'לנהג הזה כבר יש רכב אחר בתאריך הזה.',
      nextStep: 'יש לבחור "ללא רכב" ולשמור, ואז לבחור את הרכב החדש.',
    },
    BLANK_DRIVER_NAME: {
      text: 'חסר שם לנהג.',
      nextStep: 'יש להזין את השם ולשמור שוב.',
    },
    INVALID_SHIFT: {
      text: 'המשמרת לא מסתיימת אחרי שהיא מתחילה.',
      nextStep: 'יש לבחור שעת סיום מאוחרת משעת ההתחלה, באותו יום.',
    },
    DRIVER_ALREADY_REGISTERED: {
      text: 'לחשבון הזה כבר יש נהג.',
      nextStep: 'יש לחפש את הנהג ברשימה שלמטה. כדי להוסיף מישהו אחר, יש לבחור חשבון אחר.',
    },
    NOT_AN_ACTIVE_DRIVER: {
      text: 'הנהג הזה כבר לא בשימוש, או שהחשבון שלו כבר לא חשבון של נהג.',
      nextStep: 'יש לבחור חשבון אחר או נהג אחר.',
    },
    INVALID_DAILY_WINDOW: {
      text: 'חלון הזמן מסתיים לפני שהוא מתחיל.',
      nextStep: 'יש לבחור שעת סיום מאוחרת משעת ההתחלה.',
    },
    BLANK_CONTACT_NAME: {
      text: 'יש להזין שם.',
      nextStep: 'יש להזין את השם ולשמור שוב.',
    },
    BLANK_ADDRESS: {
      text: 'יש להזין כתובת לקוח.',
      nextStep: 'יש להזין את כתובת הלקוח ולשמור שוב.',
    },
    CUSTOMER_RETIRED: {
      text: 'הלקוח הוצא משימוש, ולכן אי אפשר לשנות אותו או להוסיף לו הזמנות.',
      nextStep: 'אם המשלוחים לכתובת הזו נמשכים, יש להוסיף אותה כלקוח חדש.',
    },
    CUSTOMER_ANONYMIZED: {
      text: 'הפרטים האישיים של הלקוח נמחקו בתום תקופת השמירה, ולכן אי אפשר לשנות אותו או להוסיף לו הזמנות.',
      nextStep: 'אם המשלוחים לכתובת הזו נמשכים, יש להוסיף אותה כלקוח חדש.',
    },
    OUTSIDE_SERVICE_AREA: {
      text: 'הנקודה נמצאת מחוץ לאזור שבו החברה מבצעת משלוחים.',
      nextStep: 'יש למקם את המיקום בתוך אזור השירות שעל המפה.',
    },
    NO_SERVICE_TIME: {
      text: 'להזמנה אין זמן שירות, וללקוח שלה אין זמן שירות ברירת מחדל.',
      nextStep: 'יש להזין את זמן השירות של ההזמנה ולשמור שוב.',
    },
    SERVICE_TIME_TOO_LONG: {
      text: 'זמן השירות ארוך מיממה.',
      nextStep: 'יש להזין 1,440 דקות (24 שעות) לכל היותר.',
    },
    DUPLICATE_ORDER_REFERENCE: {
      text: 'מספר ההזמנה הזה כבר שייך להזמנה אחרת ביום {{date}}.',
      nextStep: 'יש לבדוק את מספר ההזמנה, או להשאיר את השדה ריק.',
    },
    DATE_FULL: {
      text: 'ביום {{date}} כבר יש את מספר ההזמנות המרבי ליום: {{limit}}.',
      nextStep: 'יש לבחור תאריך אחר.',
    },
    DATE_TOO_FAR_AHEAD: {
      text: 'התאריך {{date}} רחוק מהיום ביותר משנה.',
      nextStep: 'יש לבדוק את השנה. התאריך המאוחר ביותר שאפשר לבחור הוא {{latest}}.',
    },
    IMPORT_FILE_IS_A_WORKBOOK: {
      text: 'הקובץ הזה הוא חוברת Excel, והייבוא לא יכול לקרוא אותה.',
      nextStep: 'יש לשמור אותו ב-Excel בתור "CSV UTF-8", ולהעלות את הקובץ הזה.',
    },
    IMPORT_FILE_HAS_FORBIDDEN_BYTES: {
      text: 'הקובץ הזה שמור בקידוד UTF-16, או שיש בו תו ריק, ולכן אי אפשר לקרוא אותו.',
      nextStep: 'יש לשמור אותו שוב בתור "CSV UTF-8", ולהעלות אותו.',
    },
    IMPORT_FILE_NOT_UTF8: {
      text: 'הקובץ הזה לא שמור בקידוד UTF-8, ולכן אי אפשר לקרוא את העברית שבו.',
      nextStep: 'יש לשמור אותו שוב בתור "CSV UTF-8", ולהעלות אותו.',
    },
    IMPORT_FILE_EMPTY: {
      text: 'אין בקובץ הזה שורות של הזמנות.',
      nextStep: 'יש לבדוק שזה הקובץ הנכון, להוסיף את ההזמנות מתחת לכותרת, ולהעלות אותו.',
    },
    IMPORT_FILE_NO_HEADER: {
      text: 'השורה הראשונה בקובץ לא נותנת שם לאף עמודה.',
      nextStep: 'יש לכתוב את שמות העמודות בשורה הראשונה, ולהעלות את הקובץ שוב.',
    },
    IMPORT_FILE_UNKNOWN_COLUMN: {
      text: 'לעמודה {{position}} בכותרת יש שם שהייבוא לא מכיר.',
      nextStep:
        'יש לשנות את שם העמודה לשם שהייבוא מכיר, או להסיר אותה, ולהעלות את הקובץ שוב. כל קובץ צריך את העמודות: {{columns}}',
    },
    IMPORT_FILE_REPEATED_COLUMN: {
      text: 'העמודה {{column}} מופיעה בכותרת פעמיים.',
      nextStep: 'יש להשאיר רק אחת משתי העמודות, ולהעלות את הקובץ שוב.',
    },
    IMPORT_FILE_MISSING_COLUMN: {
      text: 'בכותרת אין את העמודה {{column}}, שכל קובץ צריך.',
      nextStep: 'יש להוסיף עמודה עם הכותרת {{header}} ועם הערכים שלה, ולהעלות את הקובץ שוב.',
    },
    IMPORT_FILE_MALFORMED: {
      text: 'בשורה {{row}} יש מירכאה שלא נסגרה או שלא הוכפלה, או ירידת שורה בתוך תא.',
      nextStep: 'יש לבדוק את המירכאות וירידות השורה בשורה הזו, לתקן אותן, ולהעלות את הקובץ שוב.',
    },
    IMPORT_FILE_LINE_TOO_LONG: {
      text: 'שורה {{row}} בקובץ ארוכה מ-{{limit}} תווים.',
      nextStep: 'יש לקצר את השורה הזו, ולהעלות את הקובץ שוב.',
    },
    IMPORT_FILE_TOO_MANY_ROWS: {
      text: 'בקובץ הזה יש יותר מ-{{limit}} שורות של הזמנות.',
      nextStep:
        'יש לפצל אותו לקבצים של {{limit}} שורות לכל היותר, כל אחד עם שורת הכותרת, ולהעלות כל אחד מהם.',
    },
    IMPORT_ALREADY_CONFIRMED: {
      text: 'התצוגה המקדימה הזאת כבר אושרה: ההזמנות שלה במערכת.',
      nextStep:
        'אין להעלות שוב את הקובץ שלה. אם חלק מהשורות שלו נדחו, יש להעלות רק את השורות שמתקנים, בקובץ משלהן.',
    },
    IMPORT_DISCARDED: {
      text: 'התצוגה המקדימה הזאת נמחקה, ולכן לא יובא ממנה דבר.',
      nextStep: 'כדי לייבא את הקובץ שלה, יש להעלות אותו שוב.',
    },
    IMPORT_EXPIRED: {
      text: 'תוקף התצוגה המקדימה הזאת פג: תצוגה מקדימה נשמרת שעה אחת.',
      nextStep: 'יש להעלות שוב את הקובץ שלה כדי לבדוק אותו מחדש, ואז לאשר אותו.',
    },
    ENCODING_NOT_CONFIRMED: {
      text: 'הקובץ הזה לא שמור בקידוד UTF-8, ולכן הוא לא יובא.',
      nextStep: 'יש לשמור אותו שוב בתור "CSV UTF-8", ולהעלות אותו.',
    },
    NOTHING_TO_IMPORT: {
      text: 'לא יובא דבר: אף שורה אינה תקינה עכשיו.',
      nextStep: 'יש לתקן את השורות, ולהעלות את הקובץ שוב.',
    },
    ROW_REFUSED: {
      text: 'שורה {{row}} נדחתה.',
      nextStep: 'יש לתקן את השורה, ולהעלות את הקובץ שוב.',
    },
    DATE_IN_PAST: {
      text: 'התאריך {{date}} כבר עבר.',
      nextStep: 'יש לבחור את היום או תאריך מאוחר יותר.',
    },
    PLAN_ALREADY_EXISTS: {
      text: 'כבר קיימת תוכנית ליום {{date}}.',
      nextStep: 'יש לטעון את הדף מחדש כדי לפתוח אותה.',
    },
    PLAN_NOT_DRAFT_OR_READY: {
      text: 'אי אפשר לחשב מסלולים לתוכנית במצבה הנוכחי.',
      nextStep: 'אם מתבצע חישוב, יש להמתין לסיומו. אחרת, יש לבחור תאריך אחר.',
    },
    SOLVE_QUEUE_FULL: {
      text: 'התור מלא: הוא מכיל לכל היותר {{limit}} חישובים שממתינים.',
      nextStep: 'יש לנסות שוב אחרי שאחד מהם יתחיל.',
    },
    ROAD_NETWORK_UNAVAILABLE: {
      text: 'שירות הדרכים לא היה זמין, ולכן לא ניתן לצייר את המסלול.',
      nextStep:
        'יש לנסות שוב בעוד דקה. אם זה נכשל שוב, ייתכן שאחת התחנות רחוקה מכל כביש: כדאי לבדוק את המיקום שלה.',
    },
    INCOMPLETE_TIME_WINDOW: {
      text: 'בחלון מולאה רק אחת משתי השעות.',
      nextStep: 'יש למלא את שתי השעות, או להשאיר את שתיהן ריקות.',
    },
    INCOMPLETE_LOCATION: {
      text: 'מולאה רק אחת משתי הקואורדינטות.',
      nextStep: 'יש למלא את שתי הקואורדינטות, או להשאיר את שתיהן ריקות.',
    },
    COORDINATE_TOO_LARGE: {
      text: 'הערך הגדול ביותר שמותר כאן הוא {{limit}} מעלות.',
      nextStep: 'יש לבדוק את הערך ולהזין אותו במעלות עשרוניות, כמו בדוגמה.',
    },
    NOT_A_WHOLE_NUMBER: {
      text: 'נדרש מספר שלם.',
      nextStep: 'יש להזין מספר בלי ספרות אחרי הנקודה.',
    },
    SERVICE_TIME_NEEDS_WINDOW: {
      text: 'זמן שירות דורש חלון זמן.',
      nextStep: 'יש למלא את שתי השעות של החלון, או להשאיר את זמן השירות ריק.',
    },
  },
  unknown: {
    text: 'משהו השתבש.',
    nextStep: 'יש לנסות שוב. אם זה חוזר, יש לפנות למנהל המערכת.',
  },
  mismatch: appMismatch,
  network: {
    text: 'לא ניתן היה להתחבר לשרת.',
    nextStep: 'יש לבדוק את החיבור לאינטרנט ולנסות שוב.',
  },
  create: {
    network: {
      text: 'לא הגיעה תשובה מהשרת, וייתכן שהפרטים כבר נשמרו.',
      nextStep: 'יש לבדוק את החיבור לאינטרנט. שמירה נוספת עלולה לשמור אותם פעמיים.',
    },
    unexpected: {
      text: 'משהו השתבש בשרת, וייתכן שהפרטים כבר נשמרו.',
      nextStep: 'שמירה נוספת עלולה לשמור אותם פעמיים.',
    },
    stale: {
      text: 'הרשימה השתנתה אחרי שהטופס נפתח, ולכן הפרטים לא נשמרו הפעם.',
      nextStep:
        'יש לבדוק ברשימה שלמטה: ייתכן שהפרטים כבר נשמרו בשמירה קודמת שלך. אם הם מופיעים בה, יש ללחוץ על "ביטול". אם לא, יש לטעון מחדש ולשמור שוב.',
    },
  },
  reference: 'אסמכתה: <id>{{traceId}}</id>',
}

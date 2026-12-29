import type { shell as english } from '../en/shell.ts'
import type { Strings } from '../strings.ts'

/** The Hebrew strings of the web app's shell, key for key with `en/shell.ts`. */
export const shell: Strings<typeof english> = {
  productName: 'DispatchFlow',
  pageTitle: '{{page}} · DispatchFlow',
  navigation: {
    label: 'ראשי',
    open: 'פתיחת התפריט',
    close: 'סגירת התפריט',
    pagesOf: 'הדפים של {{area}}',
    plan: 'תכנון',
    orders: 'הזמנות',
    allOrders: 'כל ההזמנות',
    newOrder: 'הזמנה חדשה',
    import: 'ייבוא',
    customers: 'לקוחות',
    allCustomers: 'כל הלקוחות',
    flagged: 'כתובות מסומנות',
    newCustomer: 'לקוח חדש',
    fleet: 'צי רכב',
    depots: 'מרכזי הפצה',
    vehicles: 'רכבים',
    drivers: 'נהגים',
    roster: 'סידור עבודה',
  },
  deliveryDate: {
    shown: 'תאריך חלוקה: {{date}}',
    previous: 'ליום הקודם',
    next: 'ליום הבא',
  },
  language: 'שפת הממשק',
  notFound: {
    title: 'הדף לא נמצא',
    body: 'אין דף בכתובת הזאת.',
    home: 'למסך התכנון',
  },
  error: {
    title: 'משהו השתבש',
    body: 'לא ניתן היה להציג את הדף. אפשר לנסות שוב, ולטעון את הדף מחדש אם זה חוזר.',
    retry: 'לנסות שוב',
    reload: 'לא ניתן היה להציג את האפליקציה. יש לטעון את הדף מחדש.',
  },
}

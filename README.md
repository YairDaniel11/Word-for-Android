# וורד לאוצריא — אפליקציית אנדרואיד

עטיפת התוסף "וורד לאוצריא" (v1.3.5) כאפליקציית אנדרואיד עצמאית, מבוססת Capacitor.
העורך, ייבוא/ייצוא DOCX, בדיקת איות, פתקיות וקטעים — הכל עובד מקומית ללא אוצריא.
מה שלא זמין בגרסה העצמאית: חיפוש/פתיחת ספרים מספריית אוצריא (מושבת בעדינות).

## מבנה הפרויקט

```
וורד-אנדרואיד/
├─ www/                     קבצי הווב (מקור האפליקציה)
│  ├─ index.html
│  ├─ js/native-bridge.js   גשר מקורי: stub ל-Otzaria + שמירת קבצים דרך אנדרואיד
│  ├─ js/app.js, export.js, dictionary.js ...
│  ├─ mammoth.min.js, jszip.min.js
│  └─ fonts/
├─ package.json
├─ capacitor.config.json
└─ android/                 (נוצר אוטומטית בשלב 3 — לא קיים עדיין)
```

## דרישות מקדימות (התקנה חד-פעמית)

1. **JDK 17** — למשל Temurin/Adoptium 17.
2. **Node.js 18+** (כולל npm).
3. **Android SDK** — הכי פשוט להתקין את **Android Studio** (כולל SDK + platform-tools).
   לחלופין רק `commandline-tools`.
4. הגדרת משתני סביבה:
   - `JAVA_HOME` → תיקיית ה-JDK
   - `ANDROID_HOME` → למשל `C:\Users\HP\AppData\Local\Android\Sdk`

> **NetFree:** אם ההתקנות/הורדות נכשלות בגלל אישור SSL, יש לייצא את תעודת ה-CA של NetFree
> ולהגדיר אותה ל-npm (`npm config set cafile ...`) ול-Gradle. ראה מדריך רשת פנימי.

## בנייה — צעד אחר צעד

הרץ מתוך תיקיית הפרויקט (`C:\Users\HP\Desktop\וורד-אנדרואיד`):

```powershell
# 1. התקנת תלויות ה-npm (Capacitor + הפלאגינים)
npm install

# 2. יצירת פרויקט האנדרואיד (יוצר את תיקיית android/)
npx cap add android

# 3. הגדרת גרסת אנדרואיד מינימלית (7.0) — ערוך את הקובץ:
#    android/variables.gradle  →  minSdkVersion = 24

# 4. סנכרון קבצי הווב + הפלאגינים אל תוך פרויקט האנדרואיד
npx cap sync android

# 5א. בנייה מהירה ל-APK לבדיקה (debug):
cd android
.\gradlew.bat assembleDebug
#    ה-APK ייווצר ב:
#    android\app\build\outputs\apk\debug\app-debug.apk

# 5ב. או פתיחה ב-Android Studio לבנייה/חתימה/הפצה:
#    npx cap open android
```

## הרשאות (AndroidManifest)

הפלאגינים `@capacitor/filesystem` ו-`@capacitor/share` מוסיפים את ההרשאות הנדרשות
אוטומטית בעת `cap sync`. שמירה מתבצעת לתיקיית **Documents** ואז נפתח תפריט שיתוף,
כך שאין צורך בהרשאות אחסון מסוכנות ברוב מכשירי אנדרואיד 10+.

## APK חתום להפצה (release)

```powershell
# יצירת מפתח חתימה (חד-פעמי)
keytool -genkey -v -keystore otzaria-word.keystore -alias otzword -keyalg RSA -keysize 2048 -validity 10000
```
לאחר מכן הגדר את החתימה ב-`android/app/build.gradle` (בלוק `signingConfigs`)
ובנה עם `.\gradlew.bat assembleRelease`.

## אייקון האפליקציה

כרגע ישתמש באייקון ברירת המחדל של Capacitor. להחלפה: שים אייקון והרץ
`npx @capacitor/assets generate --iconBackgroundColor "#ffffff"`
(דורש `npm i -D @capacitor/assets` וקובץ `assets/icon.png` בגודל 1024×1024).

## הערות תאימות

- **מינימום מומלץ: אנדרואיד 7 (API 24).** רצפה מוחלטת: 5.1 (API 22, מגבלת Capacitor 6).
- **אנדרואיד 4.4 אינו נתמך** — ה-WebView הישן אינו מריץ את `async/await`,
  optional chaining ו-mammoth.js שבקוד התוסף.

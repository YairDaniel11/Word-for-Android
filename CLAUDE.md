> טיוטה שנוצרה אוטומטית מקריאת קבצי המאגר. יש לאמת פרטים לפני הסתמכות.

# וורד לאנדרואיד

עטיפת התוסף "וורד לאוצריא" (עורך מסמכים, ייבוא/ייצוא DOCX, בדיקת איות, פתקיות) כאפליקציית Android עצמאית. טכנולוגיה: Capacitor 6 + JavaScript/HTML (ללא framework). `appId`: `com.otzaria_word_editor.android`, גרסה 1.6.0 ב-`package.json`. חיפוש/פתיחת ספרים מאוצריא מושבת בגרסה העצמאית.

## מבנה
- `www/` - קוד הווב (webDir): `index.html`, `manifest.json`, `mammoth.min.js`, `jszip.min.js`, `fonts/`.
- `www/js/` - `app.js`, `docs.js`, `export.js`, `dictionary.js`, `globals.js`, `utils.js`, `native-bridge.js` (stub ל-Otzaria ושמירת קבצים דרך אנדרואיד), `android-fixes.js`.
- `capacitor.config.json`, `package.json` - הגדרות Capacitor ותלויות (core, android, filesystem, share, toast).
- `android/` - פרויקט אנדרואיד שנוצר ע"י `npx cap add android`; **מתעלמים ממנו ב-.gitignore** (קיים מקומית בלבד, לא במאגר).
- `install_prereqs.ps1/.py`, `check_prereqs.py`, `validate_zips.ps1` - סקריפטי עזר להתקנת דרישות מקדימות בנתיבים מקומיים (`C:\Temp\installers`); לא נבדקו.
- `netfree-certs/`, `netfree-cacerts` - תעודות CA של NetFree להורדות/npm.
- `word-android-v1.5.0.apK` - APK מקומי בשורש (מתעלמים ב-.gitignore).

## בנייה והרצה (כפי שב-README, לא הורצו)
1. `npm install`
2. `npx cap add android` (אם `android/` חסר)
3. `npx cap sync android`
4. `cd android` ואז `.\gradlew.bat assembleDebug` -> `android\app\build\outputs\apk\debug\app-debug.apk` (או `npm run build:apk`).
5. אפשרות: `npx cap open android` (Android Studio).
- דרישות לפי README: JDK 17, Node 18+, Android SDK, `JAVA_HOME`/`ANDROID_HOME`. release חתום דורש keystore (לא במאגר; אין לכלול).
- אזהרה: אין להוריד SDK/כלים או לבנות בלי אישור המשתמש (לא צוין במאגר עצמו, אך זו הנחיית עבודה כללית).

## שחרור / CI
אין `.github` ואין workflows. שחרור ידני; ה-APK נבנה מקומית.

## מוסכמות ומלכודות
- מינימום מומלץ לפי README: API 24; רצפה API 22. ב-`android/variables.gradle` המקומי: minSdk 22, compile/target 34 (README אומר לשנות ל-24 - לא תואם למצב המקומי).
- אנדרואיד 4.4 אינו נתמך (WebView ישן, async/await ו-mammoth).
- שמירה לתיקיית Documents ואז תפריט שיתוף (Filesystem + Share).
- NetFree: כשל SSL בהורדות דורש הגדרת cafile ל-npm ול-Gradle.
- `package.json` ו-README מזכירים גרסאות שונות (README: התוסף v1.3.5; האפליקציה 1.5.0).

## מצב נוכחי
- ענף `main`, אין upstream מוגדר; remote בשם `A` (לא `origin`): github.com/YairDaniel11/Word-for-Android. עץ העבודה נקי.
- קומיט יחיד: "1".

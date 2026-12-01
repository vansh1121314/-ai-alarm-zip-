# AI Planner Alarm (Soft Black & White • Quick Toggle)

A minimalist, eye-friendly **soft black-and-white** Android alarm app that syncs automatically with your **Weekly_Planner** Google Sheet (`Plan`, `Track`, and `Invest 500` tabs). Gemini AI slots your untimed habits around your fixed schedule and keeps your alarms updated whenever you edit the sheet.

---

## 1. Setup Google Apps Script (2 minutes)

1. Open your **Weekly_Planner** Google Sheet.
2. Click **Extensions → Apps Script**.
3. Delete any existing code in `Code.gs` and paste the entire contents of `apps-script/Code.gs`.
4. Click **Project Settings** (gear icon) → scroll to **Script Properties** → click **Add script property**:
   - **Property:** `GEMINI_API_KEY`
   - **Value:** Paste your Gemini API key (never put your API key inside the GitHub repo).
5. Click **Triggers** (clock icon) → **Add Trigger**:
   - Function: `onSheetEdit`
   - Event source: `From spreadsheet`
   - Event type: `On edit`
   - Click **Save** and grant permissions.
6. Click **Deploy → New deployment**:
   - Type: **Web app**
   - Execute as: **Me**
   - Who has access: **Anyone**
   - Click **Deploy** and copy the **Web app URL** (ends in `/exec`).

---

## 2. Build the Android APK on GitHub (3 minutes, Free)

1. Create a free repo on [GitHub](https://github.com/new) (Private recommended).
2. Upload all files inside this unzipped folder so `.github`, `android-app`, and `apps-script` are at the root of the repo.
3. Open the **Actions** tab → click **Build Android APK** → click **Run workflow** (or wait for the automatic push build).
4. Once green (~3 min), open the run → scroll to **Artifacts** → download **WeeklyPlannerAIAlarm-APK**.
5. Unzip and install `app-debug.apk` on your Realme GT 6.

---

## 3. Realme GT 6 Setup (30 seconds — Ensures Alarms Never Miss)

1. Open **AI Planner Alarm** → tap the **Settings (gear)** icon → paste your **Apps Script Web App URL** → tap **Save & Sync Now**.
2. Grant **Notifications** and **Exact Alarms** when prompted.
3. In Settings, tap **Open App Info (Realme Auto-Launch)** → go to **Battery usage**:
   - Turn ON **Allow foreground activity**
   - Turn ON **Allow background activity**
   - Turn ON **Allow auto-launch**
4. Tap **Test 5s** on the home screen and lock your phone — it will ring with your Realme GT 6's default alarm ringtone.

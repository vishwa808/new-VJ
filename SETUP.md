# VJ Agency — Production Setup & Deployment Guide

This guide covers every manual step required outside the repository to build, sign, deploy, and sync **VJ Agency** (`com.aistudio.ganonoraagency.gvordx`).

---

## 1. Local Setup

### 1.1 Create `debug.keystore` (Required for Local Debug Builds)
`app/build.gradle.kts` references `${rootDir}/debug.keystore` via `debugConfig` (do **not** modify `signingConfigs` in `app/build.gradle.kts`, as AI Studio relies on them).

Because `debug.keystore` is **gitignored on purpose** (local signing keys must never be committed to Git), create it once in the project root directory:

```bash
keytool -genkeypair -v \
  -keystore debug.keystore \
  -alias androiddebugkey \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000 \
  -storepass android \
  -keypass android \
  -dname "CN=Android Debug,O=Android,C=US"
```

Verify fingerprints (needed for Firebase & Google Sign-In):

```bash
# Linux / macOS
./gradlew signingReport
keytool -list -v -keystore debug.keystore -alias androiddebugkey -storepass android -keypass android
```

```powershell
# Windows (PowerShell / CMD)
.\gradlew.bat signingReport
keytool -list -v -keystore debug.keystore -alias androiddebugkey -storepass android -keypass android
```

### 1.2 Environment Variables (`.env`)
Copy `.env.example` to `.env` (gitignored) or supply values via environment variables / Gradle `-P` flags:

```properties
SHEET_WEBHOOK_URL=https://script.google.com/macros/s/<YOUR_DEPLOYMENT_ID>/exec
SHEET_WEBHOOK_TOKEN=<YOUR_RANDOM_SHARED_SECRET>
```

If `SHEET_WEBHOOK_URL` is omitted or set to `UNSET`, Google Sheets webhook sync is cleanly disabled with a single warning and no crash. If `SHEET_WEBHOOK_TOKEN` is omitted or `UNSET`, the `token` field is omitted from webhook JSON payloads.

### 1.3 Place `app/google-services.json`
Download the real `google-services.json` for package `com.aistudio.ganonoraagency.gvordx` from **Firebase Console -> Project Settings -> Your apps** and place it at `app/google-services.json` (do not commit sensitive production keys to public repos).

---

## 2. GitHub Actions CI/CD Secrets

In your GitHub repository, open **Settings -> Secrets and variables -> Actions** and add the following secrets:

| Secret Name | Required | Description |
| --- | --- | --- |
| `GOOGLE_SERVICES_JSON` | Yes | Full raw JSON contents of your real Firebase `app/google-services.json` (`gen-lang-client-0123639539`). Validated via `python3` in CI for non-placeholder `project_id` and package `com.aistudio.ganonoraagency.gvordx`. **The CI build fails immediately if omitted or placeholder.** |
| `KEYSTORE_BASE64` | Yes (for upgradeable releases) | Base64-encoded release `.jks` keystore (`base64 -w 0 vj_agency_release.jks`). If omitted, CI generates a temporary keystore with a random password and uploads `VJ-Agency-Keystore-BACKUP` as an artifact (updates signed with a temp keystore cannot install over prior builds). |
| `KEYSTORE_PASSWORD` | Yes when `KEYSTORE_BASE64` is set | Keystore store password. |
| `KEY_ALIAS` | Yes when `KEYSTORE_BASE64` is set | Signing key alias inside the `.jks` file. |
| `KEY_PASSWORD` | Yes when `KEYSTORE_BASE64` is set | Signing key password. |
| `SHEET_WEBHOOK_URL` | Optional | Deployed Google Apps Script Web App `/exec` URL. |
| `SHEET_WEBHOOK_TOKEN` | Optional | Shared secret token validated by Apps Script `doPost(e)`. |

To create a permanent release keystore locally and convert it to Base64:

```bash
keytool -genkeypair -v \
  -keystore vj_agency_release.jks \
  -alias vj_agency_key \
  -keyalg RSA \
  -keysize 2048 \
  -validity 9125 \
  -dname "CN=VJ Agency, OU=Dairy Distribution, O=A Square Innovations, L=Oddanchatram, ST=Tamil Nadu, C=IN"

base64 -w 0 vj_agency_release.jks > keystore.b64
```

Store the release keystore and passwords securely in a password manager; never commit `.jks` or `.b64` files.

---

## 3. Firebase, OAuth & Security Configuration

### 3.1 Enable Google Sign-In & Register SHA-1 / SHA-256 Certificates
1. In **Firebase Console -> Build -> Authentication -> Sign-in method**, enable **Google** and set the project support email (e.g., `capvishwavs360d@gmail.com`).
2. Extract SHA-1 and SHA-256 from **both** your debug keystore and your permanent release `.jks` (plus Play App Signing key if publishing via Google Play):
   - **Recorded Debug Keystore Fingerprints (`debugConfig`):**
     - **SHA-1:** `9C:17:73:B0:DB:D0:28:CF:2F:C3:D6:93:1B:19:9C:A3:B1:95:91:31`
     - **SHA-256:** `19:C6:89:9D:BF:AA:47:C8:46:32:85:10:EB:50:DD:EF:EA:86:2C:71:EA:44:BF:72:41:75:B3:27:62:A2:77:00`
   - **Release Keystore (`vj_agency_release.jks` / `my-upload-key.jks`):**
     ```powershell
     # Windows
     .\gradlew.bat signingReport
     keytool -list -v -keystore vj_agency_release.jks -alias <YOUR_KEY_ALIAS>
     ```
     ```bash
     # Linux / macOS
     ./gradlew signingReport
     keytool -list -v -keystore vj_agency_release.jks -alias <YOUR_KEY_ALIAS>
     ```
3. Open **Firebase Console -> Project Settings -> Your apps -> Android (`com.aistudio.ganonoraagency.gvordx`) -> Add fingerprint**.
4. Add SHA-1 and SHA-256 for **every** signing key (debug + release) used on physical devices.
5. Re-download `app/google-services.json` after registering SHA-1/SHA-256 so it contains both the Android OAuth client (`client_type: 1`) and Web OAuth client (`client_type: 3`, which generates `R.string.default_web_client_id` for Credential Manager Google Sign-In; without `client_type: 1`, real devices hit `DEVELOPER_ERROR` / error `10`).
6. Update `GOOGLE_SERVICES_JSON` in GitHub Secrets.

### 3.2 Configure OAuth Consent Screen & Test Users
1. Open **Google Cloud Console -> APIs & Services -> OAuth consent screen**.
2. If Publishing Status is **Testing**, scroll to **Test users** and add the Gmail addresses of all Admins and Delivery Employees who will sign in.
3. Without this step, Google Sign-In / Drive / Sheets OAuth will fail with `"App blocked"` or `"not a test user"`.

### 3.3 Deploy Firestore Security Rules
Install the Firebase CLI (`npm install -g firebase-tools`), sign in (`firebase login`), and deploy the repository's zero-trust rules:

```bash
firebase deploy --only firestore:rules
```

> **Important (`(default)` Spark Plan Database & User Authorization):**
> - All Firestore connections across the Android app, `firebase.json`, `app/src/main/res/values/firebase_applet_config.xml`, and `firestore.test.js` target the standard **`(default)`** Cloud Firestore database so the app runs on Firebase's free Spark plan.
> - Running `firebase deploy --only firestore:rules` deploys `firestore.rules` directly to `(default)`.
> - Ensure Admin and Delivery Employee Gmail addresses (with verified emails) are registered in **Admin -> Staff Management** / Firestore `authorized_emails` so `firestore.rules` grants read/write access.

### 3.4 Restrict the Firebase API Key in Google Cloud Console
1. Open **Google Cloud Console -> APIs & Services -> Credentials**.
2. Click the Android API key listed in `google-services.json`.
3. Under **Application restrictions**, select **Android apps** and add:
   - Package name: `com.aistudio.ganonoraagency.gvordx`
   - SHA-1 fingerprint(s): your debug and release SHA-1 hashes.
4. Under **API restrictions**, select **Restrict key** and allow only the APIs used by VJ Agency (Cloud Firestore API, Identity Toolkit API, Token Service API, Firebase Installations API, Firebase App Check API, Google Sheets API, Google Drive API).

---

## 4. Hardened Google Apps Script Webhook (`doPost`)

1. Open your target Google Sheet -> **Extensions -> Apps Script**.
2. In Apps Script **Project Settings -> Script Properties**, add:
   - Property: `WEBHOOK_TOKEN`
   - Value: `<SAME_SECRET_AS_SHEET_WEBHOOK_TOKEN>`
3. Paste the following `doPost(e)` handler:

```javascript
function jsonResponse(obj) {
  return ContentService
    .createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}

function doPost(e) {
  try {
    if (!e || !e.postData || !e.postData.contents) {
      return jsonResponse({ ok: false, error: "Empty request body" });
    }

    const payload = JSON.parse(e.postData.contents);
    const expectedToken = PropertiesService.getScriptProperties().getProperty("WEBHOOK_TOKEN");

    // Validate shared secret when configured in Script Properties
    if (expectedToken && expectedToken.trim() !== "") {
      if (!payload.token || String(payload.token).trim() !== expectedToken.trim()) {
        return jsonResponse({ ok: false, error: "Unauthorized webhook token" });
      }
    }

    const ss = SpreadsheetApp.getActiveSpreadsheet();
    const sheet = ss.getSheetByName("Orders") || ss.insertSheet("Orders");
    if (sheet.getLastRow() === 0) {
      sheet.appendRow([
        "Timestamp",
        "Action",
        "Branch / Route",
        "Staff Name",
        "Order / Entity ID",
        "Shop Name",
        "Total (INR)",
        "Payload JSON"
      ]);
    }

    sheet.appendRow([
      payload.timestamp || new Date().toISOString(),
      payload.action || "",
      payload.branchId || "",
      payload.staffName || "",
      payload.orderId || payload.collectionId || payload.productId || "",
      payload.shopName || "",
      payload.totalAmount || 0,
      JSON.stringify(payload.items || [])
    ]);

    return jsonResponse({ ok: true });
  } catch (err) {
    return jsonResponse({ ok: false, error: String(err) });
  }
}
```

4. Click **Deploy -> New deployment -> Web app**:
   - **Execute as**: `Me`
   - **Who has access**: `Anyone`
5. Copy the `/exec` URL into `SHEET_WEBHOOK_URL` (or paste it in the Admin **Sync Health** screen).
   - If `"Who has access"` is not `"Anyone"`, Apps Script redirects to a Google Login HTML page and the app will flag **"Apps Script returned HTML instead of JSON"** in Sync Health.

---

## 5. Production Login Credentials & PIN Hashing

- The app ships with the production **Admin** and **Delivery Employee** accounts ready for immediate login (`Vijay Antony07` / `7707`, `Vishwa Muthulingam` / `7777`, and `Vijay` / `1111`), with strict role isolation between tabs.
- On a user's first successful login (or when Admin creates/updates an employee PIN in **Staff Management**), the PIN is automatically stored as a per-user random-salted PBKDF2-HMAC-SHA256 hash (`v2$<salt>$<digest>`) in Room.

---

## 6. Two-Device Live Sync Test Checklist

Use **Phone A (Admin)** and **Phone B (Delivery Employee)** running an APK built with real `google-services.json` and registered SHA-1/SHA-256:

- [ ] **1. Verify Non-Placeholder Config:** Open **Sync Health** on both phones. Confirm `"Placeholder google-services detected"` does **not** appear.
- [ ] **2. Admin Sign-In:** On Phone A, tap **Sign in with Google** with the Admin Gmail, then log in on the **Admin** tab (`Vijay Antony07` / `7707` or `Vishwa Muthulingam` / `7777`).
- [ ] **3. Link Employee Account:** On Phone A (**Admin -> Staff Management**), confirm or link Phone B's Gmail address to the Delivery Employee (`Vijay`).
- [ ] **4. Employee Sign-In:** On Phone B, tap **Sign in with Google** using the linked employee Gmail, then log in on the **Delivery Employee** tab (`Vijay` / `1111`).
- [ ] **5. Live Order Sync (Employee -> Admin):** Create and confirm a test order on Phone B. Verify it appears on Phone A's **Live Orders / Admin Dashboard** within seconds and shows no `PERMISSION_DENIED` banner in **Sync Health**.
- [ ] **6. Live Price/Stock Sync (Admin -> Employee):** Update a product's stock or retailer price on Phone A. Verify Phone B's Product Catalog reflects the update automatically.
- [ ] **7. Offline Queue & Reconnect:** Turn on Airplane Mode on Phone B, create a second order (confirm it saves locally in Room), turn Airplane Mode off, and verify the outbox flushes automatically to Phone A.
- [ ] **8. Google Sheets Webhook Verification:** Open **Sync Health** on Phone A, tap **Test & Sync** on the Apps Script Webhook card, confirm no HTML-response error appears, and check that the new rows exist in the Google Sheet.
- [ ] **9. Signed-Out Offline Resilience:** Sign out of Google on a test device. Verify **Sync Health** displays `"Cloud sync paused: Google sign-in required"` (not a `PERMISSION_DENIED` loop) while local Room billing and shops still work offline.

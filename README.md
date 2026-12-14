# IronKey — Offline Android Password Manager & 2FA Authenticator

**IronKey** è un password manager professionale per Android progettato con architettura **100% Offline (zero permessi Internet)**, crittografia **AES-256 + Argon2id + SQLCipher**, tema scuro minimale ad alto contrasto (*Obsidian Titanium*), **Android Autofill Service**, **Autenticatore 2FA TOTP con scanner QR offline** e sincronizzazione su **Google Drive** tramite Storage Access Framework (SAF) + **Viewer PC offline**.

---

## Architettura di Sicurezza

1. **Zero Permessi Internet**: `AndroidManifest.xml` non dichiara `android.permission.INTERNET`.
2. **Envelope Encryption (Key Wrapping)**:
   - Chiave dati casuale **DEK a 256 bit** (`SecureRandom`) che cifra l'intero database SQLite con **SQLCipher** (`AES-256`).
   - **Slot 1 (Master Password)**: DEK cifrata con AES-256-GCM tramite chiave derivata con **Argon2id** (BouncyCastle).
   - **Slot 2 (Biometria Hardware)**: copia della DEK cifrata tramite **Android Keystore** (`BIOMETRIC_STRONG` + `setInvalidatedByBiometricEnrollment(true)` + `BiometricPrompt.CryptoObject`).
3. **Hardening a Runtime**:
   - `FLAG_SECURE` su tutte le Activity (anti-screenshot e anti-anteprima app recenti).
   - Auto-lock configurabile in background con azzeramento della DEK in RAM (`Arrays.fill`).
   - Clipboard sensibile (`EXTRA_IS_SENSITIVE`) con pulizia automatica.
   - `android:allowBackup="false"` e rimozione log in release via R8.

---

## Compilazione APK Firmato con GitHub Actions

1. Crea un repository privato su GitHub e carica tutti i file di questo progetto.
2. Genera la tua chiave di firma release (sul PC, una sola volta):
   ```bash
   keytool -genkey -v -keystore ironkey-release.keystore -alias ironkey -keyalg RSA -keysize 2048 -validity 10000
   ```
3. Converti il keystore in Base64:
   - **Windows PowerShell**:
     ```powershell
     [Convert]::ToBase64String([IO.File]::ReadAllBytes("ironkey-release.keystore")) | Set-Clipboard
     ```
4. Su GitHub vai in **Settings → Secrets and variables → Actions → New repository secret** e aggiungi:
   - `KEYSTORE_BASE64`: la stringa Base64 copiata
   - `KEYSTORE_PASSWORD`: la password del keystore
   - `KEY_ALIAS`: `ironkey`
   - `KEY_PASSWORD`: la password della chiave
5. Avvia il workflow **Build Signed IronKey APK** nella scheda **Actions** (o fai un push su `main`).
6. Scarica l'artifact **`IronKey-Release-APK`** e installalo sullo smartphone. *(Se non configuri i Secrets, GitHub Actions compila automaticamente un APK Debug pronto da testare).*

---

## Sincronizzazione Google Drive & Lettura su PC

- **Su Android**: vai in **Opzioni → Esporta .ironkey**, scegli **Google Drive** nel selettore file di Android e salva `ironkey_vault.ironkey`. Da quel momento l'app ricorderà il collegamento e potrai aggiornare lo stesso file con un tocco (**Aggiorna File Collegato**), sempre senza permesso Internet.
- **Su PC Windows**: apri `pc-viewer/IronKey-PC-Viewer.html` con Chrome o Edge (funziona 100% offline), trascina il file `ironkey_vault.ironkey` sincronizzato da Google Drive e inserisci la password per consultare password, carte, note e **codici 2FA TOTP in tempo reale**.

---

## Abilitare Android Autofill

1. Apri IronKey → **Opzioni → Configura Autofill Android** (oppure *Impostazioni Android → Password e account → Servizio di compilazione automatica*).
2. Seleziona **IronKey Autofill**.

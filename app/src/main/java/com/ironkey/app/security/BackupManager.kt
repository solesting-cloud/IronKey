package com.ironkey.app.security

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Xml
import com.ironkey.app.data.EntryType
import com.ironkey.app.data.VaultEntry
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipInputStream

object BackupManager {

    private const val FORMAT_VERSION = 1
    private const val EXPORT_PBKDF2_ITERATIONS = 310_000
    private const val MAX_IMPORT_ROWS = 5_000
    private const val MAX_IMPORT_COLS = 32

    fun buildEncryptedContainerJson(
        entries: List<VaultEntry>,
        masterPassword: CharArray
    ): JSONObject {
        val entriesJson = JSONArray()
        for (e in entries) {
            entriesJson.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("type", e.type)
                    put("title", e.title)
                    put("username", e.username)
                    put("password", e.password)
                    put("url", e.url)
                    put("totpSecret", e.totpSecret)
                    put("totpIssuer", e.totpIssuer)
                    put("cardHolder", e.cardHolder)
                    put("cardNumber", e.cardNumber)
                    put("cardExpiry", e.cardExpiry)
                    put("cardCvv", e.cardCvv)
                    put("cardPin", e.cardPin)
                    put("documentNumber", e.documentNumber)
                    put("notes", e.notes)
                    put("category", e.category)
                    put("isFavorite", e.isFavorite)
                    put("passwordHistoryJson", e.passwordHistoryJson)
                    put("createdAt", e.createdAt)
                    put("updatedAt", e.updatedAt)
                }
            )
        }

        val payloadObj = JSONObject().apply {
            put("app", "IronKey")
            put("exportedAt", System.currentTimeMillis())
            put("entries", entriesJson)
        }

        val plaintext = payloadObj.toString().toByteArray(Charsets.UTF_8)
        val salt = CryptoEngine.randomBytes(16)
        val key = CryptoEngine.deriveKeyPbkdf2(masterPassword, salt, EXPORT_PBKDF2_ITERATIONS)
        val encrypted = try {
            CryptoEngine.encryptAesGcm(plaintext, key)
        } finally {
            CryptoEngine.wipe(key)
            CryptoEngine.wipe(plaintext)
        }

        return JSONObject().apply {
            put("format", "ironkey-vault")
            put("version", FORMAT_VERSION)
            put("kdf", "PBKDF2-SHA256")
            put("iterations", EXPORT_PBKDF2_ITERATIONS)
            put("cipher", "AES-256-GCM")
            put("salt", CryptoEngine.toBase64(salt))
            put("iv", CryptoEngine.toBase64(encrypted.iv))
            put("ciphertext", CryptoEngine.toBase64(encrypted.ciphertext))
        }
    }

    fun buildEncryptedIronKeyBytes(
        entries: List<VaultEntry>,
        masterPassword: CharArray
    ): ByteArray {
        val containerJson = buildEncryptedContainerJson(entries, masterPassword)
        return containerJson.toString(2).toByteArray(Charsets.UTF_8)
    }

    fun buildSelfContainedHtmlBytes(
        entries: List<VaultEntry>,
        masterPassword: CharArray
    ): ByteArray {
        val containerJson = buildEncryptedContainerJson(entries, masterPassword)
        val safeJsonLiteral = containerJson.toString().replace("<", "\\u003c")

        val html = """<!DOCTYPE html>
<html lang="it">
<head>
<meta charset="UTF-8" />
<meta name="viewport" content="width=device-width, initial-scale=1.0" />
<title>IronKey — Vault Protetto</title>
<style>
  :root {
    --obsidian: #050608;
    --carbon: #0D1117;
    --slate: #161B22;
    --border: #28303D;
    --ivory: #F4F6FA;
    --steel: #8B949E;
    --cyan: #38BDF8;
    --cyan-dim: #0C2D42;
    --emerald: #10B981;
    --crimson: #EF4444;
  }
  * { box-sizing: border-box; margin: 0; padding: 0; }
  body {
    background: var(--obsidian);
    color: var(--ivory);
    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
    min-height: 100vh;
    padding: 28px 18px;
  }
  .container { max-width: 960px; margin: 0 auto; }
  header {
    display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 12px;
    padding-bottom: 20px; border-bottom: 1px solid var(--border); margin-bottom: 24px;
  }
  .brand { display: flex; align-items: center; gap: 14px; }
  .badge {
    width: 44px; height: 44px; border-radius: 12px; background: var(--cyan-dim);
    border: 1.5px solid var(--cyan); display: grid; place-items: center;
    font-weight: 800; color: var(--cyan); font-size: 18px;
  }
  h1 { font-size: 22px; letter-spacing: 1px; }
  .sub { font-size: 12px; color: var(--steel); }
  .card {
    background: var(--carbon); border: 1px solid var(--border);
    border-radius: 16px; padding: 20px; margin-bottom: 16px;
  }
  input[type="password"], input[type="text"], textarea, select {
    width: 100%; background: var(--slate); border: 1px solid var(--border);
    color: var(--ivory); border-radius: 10px; padding: 11px 13px; font-size: 14px;
    outline: none; font-family: inherit;
  }
  input:focus, textarea:focus, select:focus { border-color: var(--cyan); }
  button {
    background: var(--cyan); color: var(--obsidian); border: none; border-radius: 10px;
    padding: 10px 16px; font-weight: 700; cursor: pointer; font-size: 13px;
    white-space: nowrap;
  }
  button.secondary {
    background: var(--slate); color: var(--ivory); border: 1px solid var(--border);
  }
  button.emerald {
    background: var(--emerald); color: var(--obsidian);
  }
  button.danger { background: transparent; color: var(--crimson); border: 1px solid var(--crimson); }
  .row { display: flex; gap: 10px; align-items: center; margin-top: 12px; flex-wrap: wrap; }
  .mono { font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace; }
  .entry {
    background: var(--carbon); border: 1px solid var(--border);
    border-radius: 14px; padding: 16px; margin-bottom: 12px;
  }
  .entry-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 10px; gap: 8px; flex-wrap: wrap; }
  .tag {
    font-size: 11px; padding: 3px 8px; border-radius: 6px;
    background: var(--cyan-dim); color: var(--cyan); font-weight: 600;
  }
  .field {
    display: flex; justify-content: space-between; align-items: center;
    padding: 8px 0; border-top: 1px solid #1C212B; gap: 12px;
  }
  .field-label { font-size: 12px; color: var(--steel); }
  .field-val { font-size: 14px; word-break: break-all; }
  .totp-box {
    background: var(--slate); border: 1px solid var(--cyan); border-radius: 10px;
    padding: 8px 12px; display: inline-flex; align-items: center; gap: 12px; margin-bottom: 8px;
  }
  .totp-code { font-size: 20px; font-weight: 800; color: var(--cyan); letter-spacing: 2px; }
  .error { color: var(--crimson); font-size: 13px; margin-top: 10px; }
  .toast {
    position: fixed; bottom: 20px; right: 20px; background: var(--emerald);
    color: var(--obsidian); padding: 10px 16px; border-radius: 10px;
    font-weight: 700; display: none; z-index: 999;
  }
  .modal-bg {
    position: fixed; inset: 0; background: rgba(0,0,0,0.8); display: flex;
    align-items: center; justify-content: center; padding: 16px; z-index: 900;
  }
  .modal-card {
    background: var(--carbon); border: 1px solid var(--cyan); border-radius: 16px;
    padding: 20px; width: 100%; max-width: 560px; max-height: 90vh; overflow-y: auto;
  }
  .grid2 { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; margin-top: 10px; }
  .hidden { display: none !important; }
</style>
</head>
<body>
<div class="container">
  <header>
    <div class="brand">
      <div class="badge">IK</div>
      <div>
        <h1>IRONKEY VAULT</h1>
        <div class="sub" id="headerSub">100% Offline · Cifratura AES-256-GCM + PBKDF2-SHA256</div>
      </div>
    </div>
    <div style="display:flex;gap:8px;flex-wrap:wrap;">
      <button type="button" id="addEntryBtn" class="hidden" onclick="openEditorModal(-1)">+ Nuova Voce</button>
      <button type="button" id="exportIronKeyBtn" class="emerald hidden" onclick="downloadUpdatedIronKeyFile()">Esporta .ironkey (Android/Drive)</button>
      <button type="button" id="exportUpdatedBtn" class="secondary hidden" onclick="downloadUpdatedVaultHtml()">Salva HTML PC</button>
      <button type="button" id="lockBtn" class="danger hidden" onclick="lockVault()">Blocca Vault</button>
    </div>
  </header>

  <div id="unlockPanel" class="card">
    <div style="font-size:16px;font-weight:600;margin-bottom:6px;">Sblocca il tuo Archivio IronKey</div>
    <div class="sub">Inserisci la password impostata durante l'esportazione dall'app (di default la Master Password di IronKey).</div>
    <div class="row">
      <input type="password" id="masterPw" class="mono" style="flex:1;" placeholder="Password del vault..." autofocus />
      <button type="button" class="secondary" id="togglePwBtn" onclick="toggleMainPw()">Mostra</button>
      <button type="button" onclick="decryptVault()">SBLOCCA</button>
    </div>
    <div id="errorBox" class="error"></div>
    <div id="jsBlockedWarning" style="margin-top:14px;padding:12px;border-radius:10px;background:#3B1D1D;border:1px solid #EF4444;color:#FCA5A5;font-size:13px;line-height:1.45;">
      <b>Attenzione: stai guardando l'anteprima statica di Google Drive (JavaScript disattivato da Google).</b><br/>
      In questa anteprima il tasto SBLOCCA non puo funzionare.<br/>
      &bull; <b>Su Android:</b> tocca i <b>3 puntini (&vellip;)</b> in alto a destra &rarr; <b>Invia una copia</b> &rarr; <b>IronKey</b>, oppure apri <b>IronKey &rarr; Opzioni &rarr; Importa</b>.<br/>
      &bull; <b>Su PC:</b> scarica il file e aprilo con Chrome o Edge.
    </div>
  </div>

  <div id="vaultPanel" class="hidden">
    <div class="card" style="padding:14px;">
      <input type="text" id="searchInput" placeholder="Cerca per titolo, username, carta, documento, campi extra, note o cartella..." oninput="renderEntries()" />
      <div class="row" style="margin-top:10px;gap:6px;" id="folderFilterBar"></div>
      <div class="row" style="margin-top:8px;gap:6px;" id="typeFilterBar">
        <button type="button" class="secondary" data-filter="ALL" onclick="setSectionFilter('ALL')">Tutti i dati</button>
        <button type="button" class="secondary" data-filter="LOGIN" onclick="setSectionFilter('LOGIN')">Login</button>
        <button type="button" class="secondary" data-filter="CARD" onclick="setSectionFilter('CARD')">Carta</button>
        <button type="button" class="secondary" data-filter="IDENTITY" onclick="setSectionFilter('IDENTITY')">Documento</button>
        <button type="button" class="secondary" data-filter="NOTE" onclick="setSectionFilter('NOTE')">Note Sicure</button>
      </div>
    </div>
    <div id="entriesContainer"></div>
  </div>
</div>

<div id="editorModal" class="modal-bg hidden">
  <div class="modal-card">
    <div style="font-size:18px;font-weight:700;margin-bottom:12px;" id="editorModalTitle">Nuova Voce</div>
    <div class="grid2">
      <div>
        <div class="field-label" style="margin-bottom:4px;">Titolo *</div>
        <input type="text" id="edTitle" placeholder="Es. Banca, Google..." />
      </div>
      <div>
        <div class="field-label" style="margin-bottom:4px;">Cartella</div>
        <input type="text" id="edCategory" placeholder="Es. Banche & Carte" />
      </div>
    </div>
    <div class="grid2">
      <div>
        <div class="field-label" style="margin-bottom:4px;">Username / Email</div>
        <input type="text" id="edUsername" />
      </div>
      <div>
        <div class="field-label" style="margin-bottom:4px;">Password</div>
        <input type="text" id="edPassword" class="mono" />
      </div>
    </div>
    <div class="grid2">
      <div>
        <div class="field-label" style="margin-bottom:4px;">Sito Web / URL</div>
        <input type="text" id="edUrl" />
      </div>
      <div>
        <div class="field-label" style="margin-bottom:4px;">Chiave 2FA TOTP</div>
        <input type="text" id="edTotp" class="mono" />
      </div>
    </div>
    <div class="grid2">
      <div>
        <div class="field-label" style="margin-bottom:4px;">Intestatario Carta / Doc</div>
        <input type="text" id="edCardHolder" />
      </div>
      <div>
        <div class="field-label" style="margin-bottom:4px;">Numero Carta</div>
        <input type="text" id="edCardNumber" class="mono" />
      </div>
    </div>
    <div class="grid2">
      <div>
        <div class="field-label" style="margin-bottom:4px;">Scadenza (MM/AA)</div>
        <input type="text" id="edCardExpiry" class="mono" />
      </div>
      <div>
        <div class="field-label" style="margin-bottom:4px;">CVV / PIN</div>
        <div style="display:flex;gap:6px;">
          <input type="text" id="edCardCvv" class="mono" placeholder="CVV" />
          <input type="text" id="edCardPin" class="mono" placeholder="PIN" />
        </div>
      </div>
    </div>
    <div style="margin-top:10px;">
      <div class="field-label" style="margin-bottom:4px;">Numero Documento / Codice Fiscale</div>
      <input type="text" id="edDocNum" class="mono" />
    </div>
    <div style="margin-top:10px;">
      <div class="field-label" style="margin-bottom:4px;">Note Sicure</div>
      <textarea id="edNotes" rows="3"></textarea>
    </div>
    <div class="row" style="justify-content:flex-end;margin-top:16px;">
      <button type="button" class="secondary" onclick="closeEditorModal()">Annulla</button>
      <button type="button" onclick="saveEditorModal()">SALVA VOCE</button>
    </div>
  </div>
</div>

<div id="toast" class="toast">Copiato negli appunti</div>

<script id="ironkey-data" type="application/json">$safeJsonLiteral</script>
<script>
try { const w = document.getElementById('jsBlockedWarning'); if (w) w.style.display = 'none'; } catch (_) {}
const rawContainer = JSON.parse(document.getElementById('ironkey-data').textContent);
const CUSTOM_MARKER = '\n---IK_CUSTOM_JSON---\n';
let decryptedEntries = [];
let activeUnlockPassword = '';
let totpTimer = null;
let activeSectionFilter = 'ALL';
let activeFolderFilter = 'ALL';
let editingIndex = -1;

document.getElementById('masterPw').addEventListener('keydown', e => {
  if (e.key === 'Enter') decryptVault();
});

function toggleMainPw() {
  const inp = document.getElementById('masterPw');
  const btn = document.getElementById('togglePwBtn');
  if (inp.type === 'password') {
    inp.type = 'text';
    btn.textContent = 'Nascondi';
  } else {
    inp.type = 'password';
    btn.textContent = 'Mostra';
  }
}

function b64ToBytes(b64) {
  const bin = atob(b64);
  const arr = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) arr[i] = bin.charCodeAt(i);
  return arr;
}

function bytesToB64(bytes) {
  let bin = '';
  for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
  return btoa(bin);
}

function parseNotesAndCustom(rawNotes) {
  const str = String(rawNotes || '');
  const idx = str.indexOf(CUSTOM_MARKER);
  if (idx < 0) return { plain: str, custom: [] };
  const plain = str.slice(0, idx).trim();
  let custom = [];
  try { custom = JSON.parse(str.slice(idx + CUSTOM_MARKER.length).trim()); } catch (_) {}
  return { plain, custom };
}

async function decryptVault() {
  const errBox = document.getElementById('errorBox');
  errBox.textContent = '';
  const pw = document.getElementById('masterPw').value;
  if (!pw) { errBox.textContent = 'Inserisci la password.'; return; }

  try {
    const salt = b64ToBytes(rawContainer.salt);
    const iv = b64ToBytes(rawContainer.iv);
    const ciphertext = b64ToBytes(rawContainer.ciphertext);
    const iterations = rawContainer.iterations || 310000;

    const baseKey = await crypto.subtle.importKey(
      'raw', new TextEncoder().encode(pw), 'PBKDF2', false, ['deriveKey']
    );
    const aesKey = await crypto.subtle.deriveKey(
      { name: 'PBKDF2', salt, iterations, hash: 'SHA-256' },
      baseKey,
      { name: 'AES-GCM', length: 256 },
      false,
      ['decrypt']
    );
    const plainBuf = await crypto.subtle.decrypt({ name: 'AES-GCM', iv }, aesKey, ciphertext);
    const payload = JSON.parse(new TextDecoder().decode(plainBuf));
    decryptedEntries = payload.entries || [];
    activeUnlockPassword = pw;

    document.getElementById('masterPw').value = '';
    document.getElementById('unlockPanel').classList.add('hidden');
    document.getElementById('vaultPanel').classList.remove('hidden');
    document.getElementById('lockBtn').classList.remove('hidden');
    document.getElementById('addEntryBtn').classList.remove('hidden');
    document.getElementById('exportIronKeyBtn').classList.remove('hidden');
    document.getElementById('exportUpdatedBtn').classList.remove('hidden');
    updateHeaderCount();
    renderFolderBar();
    setSectionFilter('ALL');
    startTotpLoop();
  } catch (e) {
    errBox.textContent = 'Password errata: impossibile decifrare il vault.';
  }
}

function updateHeaderCount() {
  document.getElementById('headerSub').textContent = decryptedEntries.length + ' elementi sbloccati · 100% Offline';
}

function lockVault() {
  decryptedEntries = [];
  activeUnlockPassword = '';
  if (totpTimer) clearInterval(totpTimer);
  document.getElementById('entriesContainer').innerHTML = '';
  document.getElementById('vaultPanel').classList.add('hidden');
  document.getElementById('lockBtn').classList.add('hidden');
  document.getElementById('addEntryBtn').classList.add('hidden');
  document.getElementById('exportIronKeyBtn').classList.add('hidden');
  document.getElementById('exportUpdatedBtn').classList.add('hidden');
  document.getElementById('unlockPanel').classList.remove('hidden');
  document.getElementById('headerSub').textContent = '100% Offline · Cifratura AES-256-GCM + PBKDF2-SHA256';
}

function showToast(msg) {
  const t = document.getElementById('toast');
  t.textContent = msg;
  t.style.display = 'block';
  setTimeout(() => { t.style.display = 'none'; }, 2000);
}

function copyText(val) {
  navigator.clipboard.writeText(val);
  showToast('Copiato negli appunti');
}

function esc(s) {
  return String(s || '').replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
}

function setFolderFilter(folder) {
  activeFolderFilter = folder;
  renderFolderBar();
  renderEntries();
}

function renderFolderBar() {
  const folders = ['ALL'];
  for (const e of decryptedEntries) {
    const c = (e.category || 'Generale').trim();
    if (c && !folders.some(f => f.toLowerCase() === c.toLowerCase())) folders.push(c);
  }
  const bar = document.getElementById('folderFilterBar');
  bar.innerHTML = folders.map(f => {
    const isAct = f.toLowerCase() === activeFolderFilter.toLowerCase();
    const label = f === 'ALL' ? 'Tutte le cartelle' : f;
    const style = isAct ? 'border-color:var(--cyan);color:var(--cyan);' : '';
    return `<button type="button" class="secondary" style="padding:6px 12px;font-size:12px;${'$'}{style}" onclick="setFolderFilter('${'$'}{esc(f)}')">${'$'}{esc(label)}</button>`;
  }).join('');
}

function setSectionFilter(sec) {
  activeSectionFilter = sec;
  document.querySelectorAll('#typeFilterBar button').forEach(btn => {
    const isAct = btn.getAttribute('data-filter') === sec;
    btn.style.borderColor = isAct ? 'var(--cyan)' : 'var(--border)';
    btn.style.color = isAct ? 'var(--cyan)' : 'var(--ivory)';
  });
  renderEntries();
}

function decodeBase32(str) {
  const clean = str.toUpperCase().replace(/[^A-Z2-7]/g, '');
  let bits = '';
  const alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567';
  for (const ch of clean) bits += alphabet.indexOf(ch).toString(2).padStart(5, '0');
  const bytes = new Uint8Array(Math.floor(bits.length / 8));
  for (let i = 0; i < bytes.length; i++) bytes[i] = parseInt(bits.slice(i * 8, i * 8 + 8), 2);
  return bytes;
}

async function computeTotp(secret) {
  const keyBytes = decodeBase32(secret);
  if (!keyBytes.length) return '------';
  const counter = Math.floor(Date.now() / 1000 / 30);
  const buf = new ArrayBuffer(8);
  const view = new DataView(buf);
  view.setUint32(4, counter, false);
  const key = await crypto.subtle.importKey('raw', keyBytes, { name: 'HMAC', hash: 'SHA-1' }, false, ['sign']);
  const sig = new Uint8Array(await crypto.subtle.sign('HMAC', key, buf));
  const offset = sig[sig.length - 1] & 0x0f;
  const bin = ((sig[offset] & 0x7f) << 24) | (sig[offset+1] << 16) | (sig[offset+2] << 8) | sig[offset+3];
  return String(bin % 1000000).padStart(6, '0');
}

async function refreshTotpWidgets() {
  const rem = 30 - (Math.floor(Date.now() / 1000) % 30);
  const nodes = document.querySelectorAll('[data-totp-secret]');
  for (const el of nodes) {
    const code = await computeTotp(el.getAttribute('data-totp-secret'));
    el.querySelector('.totp-code').textContent = code.slice(0,3) + ' ' + code.slice(3);
    el.querySelector('.totp-rem').textContent = rem + 's';
    el.setAttribute('data-last-code', code);
  }
}

function startTotpLoop() {
  refreshTotpWidgets();
  if (totpTimer) clearInterval(totpTimer);
  totpTimer = setInterval(refreshTotpWidgets, 1000);
}

function renderEntries() {
  const q = (document.getElementById('searchInput').value || '').toLowerCase().trim();
  const indexed = decryptedEntries.map((e, realIdx) => ({ e, realIdx }));
  const list = indexed.filter(({ e }) => {
    const cat = (e.category || 'Generale').trim();
    if (activeFolderFilter !== 'ALL' && cat.toLowerCase() !== activeFolderFilter.toLowerCase()) return false;
    const parsedNotes = parseNotesAndCustom(e.notes);
    const customBlob = parsedNotes.custom.map(c => (c.l || '') + ' ' + (c.v || '')).join(' ').toLowerCase();
    const matchesQ = !q ||
      (e.title || '').toLowerCase().includes(q) ||
      (e.username || '').toLowerCase().includes(q) ||
      (e.url || '').toLowerCase().includes(q) ||
      (e.cardHolder || '').toLowerCase().includes(q) ||
      (e.documentNumber || '').toLowerCase().includes(q) ||
      parsedNotes.plain.toLowerCase().includes(q) ||
      customBlob.includes(q) ||
      cat.toLowerCase().includes(q);
    if (!matchesQ) return false;
    if (activeSectionFilter === 'LOGIN') return Boolean(e.username || e.password || e.url || e.totpSecret);
    if (activeSectionFilter === 'CARD') return Boolean(e.cardHolder || e.cardNumber || e.cardExpiry || e.cardCvv || e.cardPin);
    if (activeSectionFilter === 'IDENTITY') return Boolean(e.documentNumber || e.cardHolder);
    if (activeSectionFilter === 'NOTE') return Boolean(parsedNotes.plain || parsedNotes.custom.length);
    return true;
  });

  const container = document.getElementById('entriesContainer');
  if (!list.length) {
    container.innerHTML = '<div class="card sub">Nessun elemento trovato.</div>';
    return;
  }
  container.innerHTML = list.map(({ e, realIdx }, idx) => {
    const parsedNotes = parseNotesAndCustom(e.notes);
    const fields = [];
    if (e.username) fields.push(['Username / Email', e.username, false]);
    if (e.password) fields.push(['Password', e.password, true]);
    if (e.url) fields.push(['Sito Web / URL', e.url, false]);
    if (e.cardHolder) fields.push(['Intestatario', e.cardHolder, false]);
    if (e.cardNumber) fields.push(['Numero Carta', e.cardNumber, true]);
    if (e.cardExpiry) fields.push(['Scadenza Carta', e.cardExpiry, false]);
    if (e.cardCvv) fields.push(['CVV', e.cardCvv, true]);
    if (e.cardPin) fields.push(['PIN Carta', e.cardPin, true]);
    if (e.documentNumber) fields.push(['Documento / CF', e.documentNumber, false]);
    for (const cf of parsedNotes.custom) {
      fields.push([cf.l || 'Campo extra', cf.v || '', Boolean(cf.s)]);
    }
    if (parsedNotes.plain) fields.push(['Nota Sicura', parsedNotes.plain, false]);

    const rowsHtml = fields.map(([lbl, val, secret], fIdx) => `
      <div class="field">
        <div>
          <div class="field-label">${'$'}{esc(lbl)}</div>
          <div class="field-val ${'$'}{secret ? 'mono' : ''}" id="f_${'$'}{idx}_${'$'}{fIdx}" data-raw="${'$'}{esc(val)}" data-hidden="${'$'}{secret}">
            ${'$'}{secret ? '••••••••••••' : esc(val)}
          </div>
        </div>
        <div style="display:flex;gap:6px;">
          ${'$'}{secret ? `<button class="secondary" style="padding:6px 10px;" onclick="toggleField('f_${'$'}{idx}_${'$'}{fIdx}')">Mostra</button>` : ''}
          <button class="secondary" style="padding:6px 10px;" onclick="copyById('f_${'$'}{idx}_${'$'}{fIdx}')">Copia</button>
        </div>
      </div>
    `).join('');

    const totpHtml = e.totpSecret ? `
      <div class="totp-box" data-totp-secret="${'$'}{esc(e.totpSecret)}" onclick="copyText(this.getAttribute('data-last-code') || '')" style="cursor:pointer;">
        <span class="sub">2FA</span>
        <span class="totp-code mono">--- ---</span>
        <span class="totp-rem sub mono">--s</span>
      </div>` : '';

    return `
      <div class="entry">
        <div class="entry-head">
          <div style="font-size:17px;font-weight:700;">${'$'}{esc(e.title)}</div>
          <div style="display:flex;gap:6px;align-items:center;">
            ${'$'}{e.category ? `<span class="tag">${'$'}{esc(e.category)}</span>` : ''}
            <button class="secondary" style="padding:5px 10px;font-size:12px;" onclick="openEditorModal(${'$'}{realIdx})">Modifica</button>
          </div>
        </div>
        ${'$'}{totpHtml}
        ${'$'}{rowsHtml}
      </div>
    `;
  }).join('');
  refreshTotpWidgets();
}

function toggleField(id) {
  const el = document.getElementById(id);
  const hidden = el.getAttribute('data-hidden') === 'true';
  el.setAttribute('data-hidden', String(!hidden));
  el.textContent = hidden ? el.getAttribute('data-raw') : '••••••••••••';
}

function copyById(id) {
  const el = document.getElementById(id);
  copyText(el.getAttribute('data-raw') || '');
}

function openEditorModal(realIdx) {
  editingIndex = realIdx;
  const e = realIdx >= 0 ? decryptedEntries[realIdx] : {};
  const parsedNotes = parseNotesAndCustom(e.notes);
  document.getElementById('editorModalTitle').textContent = realIdx >= 0 ? 'Modifica Voce' : 'Nuova Voce';
  document.getElementById('edTitle').value = e.title || '';
  document.getElementById('edCategory').value = e.category || (activeFolderFilter !== 'ALL' ? activeFolderFilter : 'Generale');
  document.getElementById('edUsername').value = e.username || '';
  document.getElementById('edPassword').value = e.password || '';
  document.getElementById('edUrl').value = e.url || '';
  document.getElementById('edTotp').value = e.totpSecret || '';
  document.getElementById('edCardHolder').value = e.cardHolder || '';
  document.getElementById('edCardNumber').value = e.cardNumber || '';
  document.getElementById('edCardExpiry').value = e.cardExpiry || '';
  document.getElementById('edCardCvv').value = e.cardCvv || '';
  document.getElementById('edCardPin').value = e.cardPin || '';
  document.getElementById('edDocNum').value = e.documentNumber || '';
  document.getElementById('edNotes').value = parsedNotes.plain || '';
  document.getElementById('editorModal').classList.remove('hidden');
}

function closeEditorModal() {
  document.getElementById('editorModal').classList.add('hidden');
}

function saveEditorModal() {
  const title = document.getElementById('edTitle').value.trim();
  if (!title) { alert('Inserisci un titolo'); return; }
  const prev = editingIndex >= 0 ? decryptedEntries[editingIndex] : null;
  const prevParsed = prev ? parseNotesAndCustom(prev.notes) : { custom: [] };
  const plainNotes = document.getElementById('edNotes').value.trim();
  const encodedNotes = prevParsed.custom.length
    ? plainNotes + CUSTOM_MARKER + JSON.stringify(prevParsed.custom)
    : plainNotes;

  const updated = {
    id: prev ? prev.id : ('pc-' + Date.now() + '-' + Math.random().toString(16).slice(2)),
    type: prev ? prev.type : 'LOGIN',
    title,
    category: document.getElementById('edCategory').value.trim() || 'Generale',
    username: document.getElementById('edUsername').value.trim(),
    password: document.getElementById('edPassword').value,
    url: document.getElementById('edUrl').value.trim(),
    totpSecret: document.getElementById('edTotp').value.trim(),
    totpIssuer: prev ? (prev.totpIssuer || '') : '',
    cardHolder: document.getElementById('edCardHolder').value.trim(),
    cardNumber: document.getElementById('edCardNumber').value.trim(),
    cardExpiry: document.getElementById('edCardExpiry').value.trim(),
    cardCvv: document.getElementById('edCardCvv').value.trim(),
    cardPin: document.getElementById('edCardPin').value.trim(),
    documentNumber: document.getElementById('edDocNum').value.trim(),
    notes: encodedNotes,
    isFavorite: prev ? Boolean(prev.isFavorite) : false,
    passwordHistoryJson: prev ? (prev.passwordHistoryJson || '[]') : '[]',
    createdAt: prev ? (prev.createdAt || Date.now()) : Date.now(),
    updatedAt: Date.now()
  };

  if (editingIndex >= 0) decryptedEntries[editingIndex] = updated;
  else decryptedEntries.unshift(updated);

  closeEditorModal();
  updateHeaderCount();
  renderFolderBar();
  renderEntries();
  showToast('Voce salvata! Clicca "Esporta .ironkey" per Android/Drive o "Salva HTML PC".');
}

async function buildEncryptedContainerObject() {
  const salt = crypto.getRandomValues(new Uint8Array(16));
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const iterations = 310000;
  const baseKey = await crypto.subtle.importKey(
    'raw', new TextEncoder().encode(activeUnlockPassword), 'PBKDF2', false, ['deriveKey']
  );
  const aesKey = await crypto.subtle.deriveKey(
    { name: 'PBKDF2', salt, iterations, hash: 'SHA-256' },
    baseKey,
    { name: 'AES-GCM', length: 256 },
    false,
    ['encrypt']
  );
  const payloadStr = JSON.stringify({
    app: 'IronKey',
    exportedAt: Date.now(),
    entries: decryptedEntries
  });
  const cipherBuf = await crypto.subtle.encrypt(
    { name: 'AES-GCM', iv },
    aesKey,
    new TextEncoder().encode(payloadStr)
  );
  return {
    format: 'ironkey-vault',
    version: 1,
    kdf: 'PBKDF2-SHA256',
    iterations,
    cipher: 'AES-256-GCM',
    salt: bytesToB64(salt),
    iv: bytesToB64(iv),
    ciphertext: bytesToB64(new Uint8Array(cipherBuf))
  };
}

async function downloadUpdatedIronKeyFile() {
  if (!activeUnlockPassword) return;
  try {
    const newContainer = await buildEncryptedContainerObject();
    const jsonStr = JSON.stringify(newContainer, null, 2);
    const blob = new Blob([jsonStr], { type: 'application/octet-stream' });
    const a = document.createElement('a');
    a.href = URL.createObjectURL(blob);
    a.download = 'ironkey_backup.ironkey';
    a.click();
    showToast('File ironkey_backup.ironkey pronto per Google Drive / Android!');
  } catch (err) {
    alert('Errore cifratura .ironkey: ' + err.message);
  }
}

async function downloadUpdatedVaultHtml() {
  if (!activeUnlockPassword) return;
  try {
    const salt = crypto.getRandomValues(new Uint8Array(16));
    const iv = crypto.getRandomValues(new Uint8Array(12));
    const iterations = 310000;
    const baseKey = await crypto.subtle.importKey(
      'raw', new TextEncoder().encode(activeUnlockPassword), 'PBKDF2', false, ['deriveKey']
    );
    const aesKey = await crypto.subtle.deriveKey(
      { name: 'PBKDF2', salt, iterations, hash: 'SHA-256' },
      baseKey,
      { name: 'AES-GCM', length: 256 },
      false,
      ['encrypt']
    );
    const payloadStr = JSON.stringify({
      app: 'IronKey',
      exportedAt: Date.now(),
      entries: decryptedEntries
    });
    const cipherBuf = await crypto.subtle.encrypt(
      { name: 'AES-GCM', iv },
      aesKey,
      new TextEncoder().encode(payloadStr)
    );
    const newContainer = {
      format: 'ironkey-vault',
      version: 1,
      kdf: 'PBKDF2-SHA256',
      iterations,
      cipher: 'AES-256-GCM',
      salt: bytesToB64(salt),
      iv: bytesToB64(iv),
      ciphertext: bytesToB64(new Uint8Array(cipherBuf))
    };
    const safeJson = JSON.stringify(newContainer).replace(/</g, '\\u003c');
    const docClone = document.documentElement.cloneNode(true);
    docClone.querySelector('#ironkey-data').textContent = safeJson;
    docClone.querySelector('#entriesContainer').innerHTML = '';
    docClone.querySelector('#vaultPanel').classList.add('hidden');
    docClone.querySelector('#lockBtn').classList.add('hidden');
    docClone.querySelector('#addEntryBtn').classList.add('hidden');
    const ikBtn = docClone.querySelector('#exportIronKeyBtn'); if (ikBtn) ikBtn.classList.add('hidden');
    docClone.querySelector('#exportUpdatedBtn').classList.add('hidden');
    docClone.querySelector('#unlockPanel').classList.remove('hidden');
    docClone.querySelector('#headerSub').textContent = '100% Offline · Cifratura AES-256-GCM + PBKDF2-SHA256';
    const fullHtml = '<!DOCTYPE html>\n' + docClone.outerHTML;
    const blob = new Blob([fullHtml], { type: 'text/html;charset=utf-8' });
    const a = document.createElement('a');
    a.href = URL.createObjectURL(blob);
    a.download = 'ironkey_vault.html';
    a.click();
    showToast('File ironkey_vault.html aggiornato scaricato!');
  } catch (err) {
    alert('Errore cifratura: ' + err.message);
  }
}
</script>
</body>
</html>"""

        return html.toByteArray(Charsets.UTF_8)
    }

    fun exportToCacheFile(
        context: Context,
        entries: List<VaultEntry>,
        masterPassword: CharArray,
        asHtml: Boolean = false
    ): Result<File> = runCatching {
        val outBytes = if (asHtml) {
            buildSelfContainedHtmlBytes(entries, masterPassword)
        } else {
            buildEncryptedIronKeyBytes(entries, masterPassword)
        }
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val fileName = if (asHtml) "ironkey_vault.html" else "ironkey_backup.ironkey"
        val outFile = File(exportDir, fileName)
        FileOutputStream(outFile).use { fos ->
            fos.write(outBytes)
            fos.flush()
        }
        outFile
    }

    fun exportAutoBackupToDownloads(
        context: Context,
        entries: List<VaultEntry>,
        masterPassword: CharArray
    ): Result<String> = runCatching {
        val outBytes = buildEncryptedIronKeyBytes(entries, masterPassword)
        val fileName = "ironkey_autobackup.ironkey"
        val resolver = context.contentResolver

        runCatching {
            resolver.delete(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                "${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
                arrayOf(fileName)
            )
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }
        val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("Impossibile creare auto-backup in Download")
        resolver.openOutputStream(itemUri)?.use { out ->
            out.write(outBytes)
            out.flush()
        } ?: error("Impossibile scrivere auto-backup")
        "Download/$fileName"
    }

    fun exportToDownloads(
        context: Context,
        entries: List<VaultEntry>,
        masterPassword: CharArray,
        asHtml: Boolean = false
    ): Result<String> = runCatching {
        val outBytes = if (asHtml) {
            buildSelfContainedHtmlBytes(entries, masterPassword)
        } else {
            buildEncryptedIronKeyBytes(entries, masterPassword)
        }
        val ts = System.currentTimeMillis() / 1000L
        val fileName = if (asHtml) "ironkey_vault_$ts.html" else "ironkey_backup_$ts.ironkey"
        val mime = if (asHtml) "text/html" else "application/octet-stream"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }
        val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("Impossibile creare il file nella cartella Download")
        resolver.openOutputStream(itemUri)?.use { out ->
            out.write(outBytes)
            out.flush()
        } ?: error("Impossibile scrivere nella cartella Download")
        "Download/$fileName"
    }

    fun exportToUri(
        context: Context,
        uri: Uri,
        entries: List<VaultEntry>,
        masterPassword: CharArray,
        asHtml: Boolean = false
    ): Result<Int> = runCatching {
        val outBytes = if (asHtml) {
            buildSelfContainedHtmlBytes(entries, masterPassword)
        } else {
            buildEncryptedIronKeyBytes(entries, masterPassword)
        }

        val stream = runCatching {
            context.contentResolver.openOutputStream(uri, "wt")
        }.getOrNull() ?: runCatching {
            context.contentResolver.openOutputStream(uri, "w")
        }.getOrNull() ?: runCatching {
            context.contentResolver.openOutputStream(uri)
        }.getOrNull()

        if (stream != null) {
            stream.use { out ->
                out.write(outBytes)
                out.flush()
            }
        } else {
            val pfd = runCatching {
                context.contentResolver.openFileDescriptor(uri, "w")
            }.getOrNull() ?: runCatching {
                context.contentResolver.openFileDescriptor(uri, "rw")
            }.getOrNull()
                ?: error("Il provider selezionato non consente la scrittura diretta. Usa 'Invia Copia su Google Drive'.")

            pfd.use { descriptor ->
                FileOutputStream(descriptor.fileDescriptor).use { fos ->
                    fos.write(outBytes)
                    fos.flush()
                }
            }
        }

        entries.size
    }

    fun isIronKeyBackupBytes(bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return false
        // Scan up to 128 KB (HTML header+CSS+body is ~10 KB before <script id="ironkey-data">)
        val checkLen = bytes.size.coerceAtMost(131_072)
        val sample = String(bytes, 0, checkLen, Charsets.UTF_8)
        return sample.contains("ironkey-vault", ignoreCase = true) ||
            sample.contains("ironkey-data", ignoreCase = true) ||
            sample.contains("IRONKEY VAULT", ignoreCase = true) ||
            (sample.contains("\"ciphertext\"") && sample.contains("\"salt\"") && sample.contains("\"iv\""))
    }

    fun readBytesFromUri(context: Context, uri: Uri): ByteArray = readAllBytesFromUri(context, uri)

    fun importFromUri(
        context: Context,
        uri: Uri,
        backupPassword: CharArray
    ): Result<List<VaultEntry>> = importFromBytes(
        runCatching { readAllBytesFromUri(context, uri) }.getOrElse { return Result.failure(it) },
        backupPassword
    )

    fun importFromBytes(
        rawBytes: ByteArray,
        backupPassword: CharArray
    ): Result<List<VaultEntry>> = runCatching {
        val rawText = rawBytes.toString(Charsets.UTF_8).removePrefix("\uFEFF").trim()
        val jsonText = if (rawText.contains("ironkey-data", ignoreCase = true) || rawText.startsWith("<")) {
            val idPos = rawText.indexOf("ironkey-data", ignoreCase = true)
            require(idPos >= 0) { "File HTML non valido: dati IronKey non trovati" }
            val jsonStart = rawText.indexOf(">", idPos)
            require(jsonStart >= 0) { "Tag script IronKey non valido" }
            val actualStart = jsonStart + 1
            val end = rawText.indexOf("</script>", actualStart, ignoreCase = true)
            require(end > actualStart) { "File HTML IronKey corrotto" }
            rawText.substring(actualStart, end).trim()
        } else {
            rawText
        }

        val container = JSONObject(jsonText)
        require(container.optString("format") == "ironkey-vault") {
            "Formato file non valido (atteso file .ironkey o ironkey_vault.html)"
        }

        val primaryIter = container.optInt("iterations", CryptoEngine.PBKDF2_ITERATIONS)
        val salt = CryptoEngine.fromBase64(container.getString("salt"))
        val iv = CryptoEngine.fromBase64(container.getString("iv"))
        val ciphertext = CryptoEngine.fromBase64(container.getString("ciphertext"))

        val candidateIters = linkedSetOf(primaryIter, 310_000, 120_000, 100_000, 600_000)
        var decryptedPlain: ByteArray? = null
        var lastDecErr: Throwable? = null
        for (iters in candidateIters) {
            val k = CryptoEngine.deriveKeyPbkdf2(backupPassword, salt, iters)
            try {
                decryptedPlain = CryptoEngine.decryptAesGcm(ciphertext, iv, k)
                break
            } catch (ex: Exception) {
                lastDecErr = ex
            } finally {
                CryptoEngine.wipe(k)
            }
        }
        val plaintext = decryptedPlain ?: throw (lastDecErr ?: IllegalArgumentException("Password errata"))

        val payload = JSONObject(plaintext.toString(Charsets.UTF_8))
        CryptoEngine.wipe(plaintext)

        val arr = payload.getJSONArray("entries")
        val list = mutableListOf<VaultEntry>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(
                VaultEntry(
                    id = o.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                    type = o.optString("type", EntryType.LOGIN.name),
                    title = o.optString("title", "Senza titolo"),
                    username = o.optString("username", ""),
                    password = o.optString("password", ""),
                    url = o.optString("url", ""),
                    totpSecret = o.optString("totpSecret", ""),
                    totpIssuer = o.optString("totpIssuer", ""),
                    cardHolder = o.optString("cardHolder", ""),
                    cardNumber = o.optString("cardNumber", ""),
                    cardExpiry = o.optString("cardExpiry", ""),
                    cardCvv = o.optString("cardCvv", ""),
                    cardPin = o.optString("cardPin", ""),
                    documentNumber = o.optString("documentNumber", ""),
                    notes = o.optString("notes", ""),
                    category = o.optString("category", "Generale"),
                    isFavorite = o.optBoolean("isFavorite", false),
                    passwordHistoryJson = o.optString("passwordHistoryJson", "[]"),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                    updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                    deletedAt = null
                )
            )
        }
        list
    }

    private fun readAllBytesFromUri(context: Context, uri: Uri): ByteArray {
        if (uri.scheme == "file" && uri.path != null) {
            return File(uri.path!!).readBytes()
        }
        val resolver = context.contentResolver
        val mime = runCatching { resolver.getType(uri) }.getOrNull() ?: ""

        if (mime == "application/vnd.google-apps.spreadsheet") {
            val afd = runCatching {
                resolver.openTypedAssetFileDescriptor(
                    uri,
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    null
                )
            }.getOrNull() ?: error("Impossibile esportare il Foglio Google")
            afd.use { descriptor ->
                descriptor.createInputStream().use { input ->
                    return input.readBytes()
                }
            }
        }

        val streamBytes = runCatching {
            resolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
        if (streamBytes != null) return streamBytes

        val pfdBytes = runCatching {
            resolver.openFileDescriptor(uri, "r")?.use { pfd ->
                java.io.FileInputStream(pfd.fileDescriptor).use { it.readBytes() }
            }
        }.getOrNull()
        if (pfdBytes != null) return pfdBytes

        error("Impossibile leggere il file selezionato. Scaricalo nella cartella Download del telefono e riprova.")
    }

    fun importSpreadsheetFromUri(context: Context, uri: Uri): Result<List<VaultEntry>> = importSpreadsheetFromBytes(
        runCatching { readAllBytesFromUri(context, uri) }.getOrElse { return Result.failure(it) }
    )

    fun importSpreadsheetFromBytes(bytes: ByteArray): Result<List<VaultEntry>> = runCatching {
        require(bytes.isNotEmpty()) { "Il file selezionato è vuoto (0 byte)." }

        val isZip = bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte()

        val isLegacyOleXls = bytes.size >= 8 &&
            bytes[0] == 0xD0.toByte() &&
            bytes[1] == 0xCF.toByte() &&
            bytes[2] == 0x11.toByte() &&
            bytes[3] == 0xE0.toByte()

        val detectedFormat: String
        val rows: List<List<String>> = when {
            isZip -> {
                val zipEntries = listZipEntries(bytes)
                when {
                    zipEntries.any { it.equals("content.xml", ignoreCase = true) } -> {
                        detectedFormat = "OpenDocument (.ods)"
                        parseOdsRows(bytes)
                    }
                    zipEntries.any { it.lowercase().contains("worksheets/") && it.lowercase().endsWith(".xml") } -> {
                        detectedFormat = "Excel (.xlsx)"
                        parseAllXlsxSheets(bytes)
                    }
                    else -> {
                        val innerBytes = extractInnerFileFromZip(bytes)
                        if (isIronKeyBackupBytes(innerBytes)) {
                            error("L'archivio ZIP contiene un backup IronKey (.html/.ironkey). Usa 'Importa Backup'.")
                        }
                        return importSpreadsheetFromBytes(innerBytes)
                    }
                }
            }
            isLegacyOleXls -> {
                detectedFormat = "Excel 97-2003 (.xls)"
                parseLegacyXlsRows(bytes)
            }
            else -> {
                val text = decodeTextSmart(bytes)
                val trimmedStart = text.trimStart().take(900).lowercase()
                when {
                    trimmedStart.contains("<dl") || trimmedStart.contains("netscape-bookmark-file") -> {
                        detectedFormat = "Segnalibri / Preferiti HTML"
                        parseHtmlBookmarksRows(text)
                    }
                    trimmedStart.contains("<html") || trimmedStart.contains("<table") || trimmedStart.contains("<tr") -> {
                        detectedFormat = "Tabella HTML (.xls)"
                        parseHtmlTableRows(text)
                    }
                    trimmedStart.contains("<workbook") || trimmedStart.contains("<worksheet") -> {
                        detectedFormat = "Excel XML 2003"
                        parseXml2003SpreadsheetRows(text)
                    }
                    else -> {
                        detectedFormat = "CSV / Testo"
                        parseCsvRows(text)
                    }
                }
            }
        }

        val entries = mapRowsToVaultEntries(rows)
        if (entries.isEmpty()) {
            val nonBlankRows = rows.filter { r -> r.any { it.isNotBlank() } }
            val sample = nonBlankRows.firstOrNull()?.take(4)?.joinToString(" | ") ?: "nessuna riga"
            error(
                "Formato rilevato: $detectedFormat (${nonBlankRows.size} righe lette, prima riga: '$sample'), " +
                    "ma nessuna credenziale valida estratta. Assicurati di avere almeno 2 colonne (es. Servizio e Password)."
            )
        }
        entries
    }

    private fun extractInnerFileFromZip(zipBytes: ByteArray): ByteArray {
        val preferredExts = listOf("xlsx", "xls", "ods", "csv", "tsv", "txt", "html", "htm", "ironkey")
        var bestBytes: ByteArray? = null
        var bestPriority = Int.MAX_VALUE

        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name.trimStart('/')
                if (!entry.isDirectory && !name.startsWith("__MACOSX") && !name.substringAfterLast('/').startsWith(".")) {
                    val ext = name.substringAfterLast('.', "").lowercase()
                    val prio = preferredExts.indexOf(ext).let { if (it >= 0) it else 99 }
                    if (prio < bestPriority) {
                        val data = zis.readBytes()
                        if (data.isNotEmpty()) {
                            bestBytes = data
                            bestPriority = prio
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return bestBytes ?: error("Nessun file Excel, CSV o backup trovato dentro l'archivio ZIP.")
    }

    private fun listZipEntries(zipBytes: ByteArray): List<String> {
        val names = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                names.add(entry.name.trimStart('/'))
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return names
    }

    private fun decodeTextSmart(bytes: ByteArray): String {
        if (bytes.size >= 2) {
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            }
            if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            }
        }
        val start = if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) 3 else 0

        return try {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes, start, bytes.size - start)).toString()
        } catch (_: CharacterCodingException) {
            String(bytes, start, bytes.size - start, Charsets.ISO_8859_1)
        }
    }

    private fun mapRowsToVaultEntries(rawRows: List<List<String>>): List<VaultEntry> {
        val rows = rawRows.filter { row -> row.any { it.isNotBlank() } }.take(MAX_IMPORT_ROWS)
        if (rows.isEmpty()) return emptyList()

        val titleKeys = setOf(
            "name", "title", "titolo", "servizio", "service", "account",
            "piattaforma", "portale", "descrizione", "voce", "app", "sito/servizio", "nome", "banca", "ente"
        )
        val urlKeys = setOf(
            "url", "login_uri", "website", "sito", "sito web", "link",
            "indirizzo", "web", "dominio", "pagina", "indirizzo web", "www"
        )
        val userKeys = setOf(
            "username", "login_username", "email", "e-mail", "mail", "utente",
            "nome utente", "user", "login", "id", "codice utente", "account utente", "utenza", "user id"
        )
        val passKeys = setOf(
            "password", "login_password", "pass", "pwd", "psw", "chiave",
            "parola d'ordine", "segreto", "codice", "pin", "passw", "pw"
        )
        val noteKeys = setOf(
            "note", "notes", "annotazioni", "commenti", "dettagli", "altro", "info", "extra", "osservazioni"
        )
        val catKeys = setOf(
            "category", "categoria", "cartella", "folder", "gruppo", "tipo"
        )
        val totpKeys = setOf("login_totp", "totp", "2fa", "otp")

        var headerRowIndex = -1
        var idxTitle = -1
        var idxUrl = -1
        var idxUser = -1
        var idxPass = -1
        var idxNote = -1
        var idxCat = -1
        var idxTotp = -1

        for (rIdx in 0 until rows.size.coerceAtMost(6)) {
            val candidate = rows[rIdx].map {
                it.removePrefix("\uFEFF").lowercase().trim()
            }
            val t = candidate.indexOfFirst { it in titleKeys }
            val u = candidate.indexOfFirst { it in urlKeys }
            val us = candidate.indexOfFirst { it in userKeys }
            val p = candidate.indexOfFirst { it in passKeys }
            val matchCount = listOf(t, u, us, p).count { it >= 0 }
            if (matchCount >= 2 || (matchCount == 1 && (p >= 0 || us >= 0))) {
                headerRowIndex = rIdx
                idxTitle = t
                idxUrl = u
                idxUser = us
                idxPass = p
                idxNote = candidate.indexOfFirst { it in noteKeys }
                idxCat = candidate.indexOfFirst { it in catKeys }
                idxTotp = candidate.indexOfFirst { it in totpKeys }
                break
            }
        }

        val hasHeader = headerRowIndex >= 0
        val startIndex = if (hasHeader) headerRowIndex + 1 else 0

        val entries = mutableListOf<VaultEntry>()
        for (i in startIndex until rows.size) {
            val cols = rows[i]
            fun col(idx: Int): String = if (idx in cols.indices) cols[idx].trim() else ""

            val title: String
            val username: String
            val password: String
            val url: String
            val notes: String
            val category: String
            val rawTotp: String

            if (hasHeader) {
                val rawTitle = col(idxTitle)
                url = col(idxUrl)
                username = col(idxUser)
                password = col(idxPass)
                notes = col(idxNote)
                category = col(idxCat).ifBlank { "Excel" }
                rawTotp = col(idxTotp)
                title = rawTitle.ifBlank { url.ifBlank { username.ifBlank { "Voce #$i" } } }
            } else {
                val nonEmptyCols = if (cols.firstOrNull().isNullOrBlank()) {
                    cols.dropWhile { it.isBlank() }
                } else {
                    cols
                }
                if (nonEmptyCols.isEmpty()) continue
                if (nonEmptyCols.count { it.isNotBlank() } == 1 && rows.any { r -> r.count { it.isNotBlank() } >= 2 }) {
                    continue
                }
                when (nonEmptyCols.size) {
                    1 -> {
                        title = nonEmptyCols[0].trim()
                        username = ""
                        password = ""
                        url = if (title.startsWith("http", ignoreCase = true)) title else ""
                        notes = ""
                    }
                    2 -> {
                        title = nonEmptyCols[0].trim()
                        username = ""
                        password = nonEmptyCols[1].trim()
                        url = ""
                        notes = ""
                    }
                    else -> {
                        title = nonEmptyCols[0].trim().ifBlank { "Voce #${i + 1}" }
                        username = nonEmptyCols[1].trim()
                        password = nonEmptyCols[2].trim()
                        val c3 = nonEmptyCols.getOrElse(3) { "" }.trim()
                        val c4 = nonEmptyCols.getOrElse(4) { "" }.trim()
                        if (c3.startsWith("http", ignoreCase = true) ||
                            (c3.contains(".") && !c3.contains(" "))
                        ) {
                            url = c3
                            notes = c4
                        } else {
                            url = ""
                            notes = listOf(c3, c4).filter { it.isNotBlank() }.joinToString(" · ")
                        }
                    }
                }
                category = "Excel"
                rawTotp = ""
            }

            if (title.isBlank() && username.isBlank() && password.isBlank() && notes.isBlank() && url.isBlank()) {
                continue
            }

            val totpSecret = if (rawTotp.startsWith("otpauth://", ignoreCase = true)) {
                TotpGenerator.parseOtpAuthUri(rawTotp)?.secret ?: ""
            } else {
                rawTotp
            }

            entries.add(
                VaultEntry(
                    type = EntryType.LOGIN.name,
                    title = title,
                    url = url,
                    username = username,
                    password = password,
                    notes = notes,
                    totpSecret = totpSecret,
                    category = category
                )
            )
        }
        return entries
    }

    private fun parseAllXlsxSheets(zipBytes: ByteArray): List<List<String>> {
        var sharedStringsXml: ByteArray? = null
        val sheets = sortedMapOf<String, ByteArray>()

        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name.trimStart('/')
                val lower = name.lowercase()
                if (lower.endsWith("sharedstrings.xml")) {
                    sharedStringsXml = zis.readBytes()
                } else if (lower.contains("worksheets/") && lower.endsWith(".xml") && !lower.contains("_rels")) {
                    sheets[lower] = zis.readBytes()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        if (sheets.isEmpty()) {
            error("Nessun foglio di lavoro trovato nel file .xlsx")
        }

        val sharedStrings = sharedStringsXml?.let { parseSharedStrings(it) } ?: emptyList()
        val parsedSheets = sheets.values.map { sheetBytes ->
            parseWorksheetXml(sheetBytes, sharedStrings, MAX_IMPORT_ROWS)
        }.filter { it.isNotEmpty() }

        if (parsedSheets.isEmpty()) return emptyList()
        if (parsedSheets.size == 1) return parsedSheets.first()

        val merged = mutableListOf<List<String>>()
        for (sheetRows in parsedSheets) {
            if (sheetRows.any { r -> r.count { it.isNotBlank() } >= 2 }) {
                merged.addAll(sheetRows)
            }
        }
        return if (merged.isNotEmpty()) merged else parsedSheets.first()
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val list = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var inSi = false
        var inPhonetic = false
        var inT = false
        val sb = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(':') ?: ""
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "si" -> {
                            inSi = true
                            sb.clear()
                        }
                        "rPh" -> inPhonetic = true
                        "t" -> if (inSi && !inPhonetic) inT = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inSi && !inPhonetic && inT) sb.append(parser.text ?: "")
                }
                XmlPullParser.END_TAG -> {
                    when (tag) {
                        "t" -> inT = false
                        "rPh" -> inPhonetic = false
                        "si" -> {
                            list.add(sb.toString())
                            inSi = false
                        }
                    }
                }
            }
            event = parser.next()
        }
        return list
    }

    private fun parseWorksheetXml(
        xmlBytes: ByteArray,
        sharedStrings: List<String>,
        maxNonEmptyRows: Int
    ): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var currentRow = mutableListOf<String>()
        var inRow = false
        var inCell = false
        var inValue = false
        var inInlineText = false
        var cellType = ""
        var cellColIndex = 0
        val valueSb = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT && rows.size < maxNonEmptyRows) {
            val tag = parser.name?.substringAfter(':') ?: ""
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "row" -> {
                            inRow = true
                            currentRow = mutableListOf()
                        }
                        "c" -> if (inRow) {
                            inCell = true
                            cellType = parser.getAttributeValue(null, "t") ?: ""
                            val ref = parser.getAttributeValue(null, "r") ?: ""
                            cellColIndex = if (ref.isNotEmpty()) colIndexFromRef(ref) else currentRow.size
                            valueSb.clear()
                        }
                        "v" -> if (inCell) inValue = true
                        "t" -> if (inCell) inInlineText = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inCell && (inValue || inInlineText)) {
                        valueSb.append(parser.text ?: "")
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (tag) {
                        "v" -> inValue = false
                        "t" -> inInlineText = false
                        "c" -> if (inRow && inCell) {
                            val rawVal = valueSb.toString()
                            if (rawVal.isNotEmpty() && cellColIndex in 0 until MAX_IMPORT_COLS) {
                                val resolved = when (cellType) {
                                    "s" -> {
                                        val idx = rawVal.trim().toIntOrNull() ?: -1
                                        if (idx in sharedStrings.indices) sharedStrings[idx] else ""
                                    }
                                    "inlineStr", "str" -> rawVal
                                    "b" -> if (rawVal.trim() == "1") "TRUE" else "FALSE"
                                    else -> {
                                        if (rawVal.endsWith(".0") && rawVal.length > 2) {
                                            rawVal.dropLast(2)
                                        } else {
                                            rawVal
                                        }
                                    }
                                }
                                if (resolved.isNotBlank()) {
                                    while (currentRow.size < cellColIndex) {
                                        currentRow.add("")
                                    }
                                    if (cellColIndex == currentRow.size) {
                                        currentRow.add(resolved)
                                    } else {
                                        currentRow[cellColIndex] = resolved
                                    }
                                }
                            }
                            inCell = false
                        }
                        "row" -> if (inRow) {
                            if (currentRow.any { it.isNotBlank() }) {
                                rows.add(currentRow)
                            }
                            inRow = false
                        }
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun colIndexFromRef(ref: String): Int {
        var col = 0
        for (ch in ref) {
            if (ch in 'A'..'Z') {
                col = col * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                col = col * 26 + (ch - 'a' + 1)
            } else {
                break
            }
        }
        return (col - 1).coerceAtLeast(0)
    }

    private fun parseOdsRows(zipBytes: ByteArray): List<List<String>> {
        var contentXml: ByteArray? = null
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name.trimStart('/').equals("content.xml", ignoreCase = true)) {
                    contentXml = zis.readBytes()
                    break
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        val xmlBytes = contentXml ?: error("content.xml non trovato nel file .ods")
        val rows = mutableListOf<List<String>>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var currentRow = mutableListOf<String>()
        var inRow = false
        var inCell = false
        var inPara = false
        var repeatCols = 1
        val cellSb = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT && rows.size < MAX_IMPORT_ROWS) {
            val tag = parser.name?.substringAfter(':') ?: ""
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "table-row" -> {
                            inRow = true
                            currentRow = mutableListOf()
                        }
                        "table-cell" -> if (inRow) {
                            inCell = true
                            cellSb.clear()
                            repeatCols = 1
                            for (a in 0 until parser.attributeCount) {
                                if (parser.getAttributeName(a).endsWith("number-columns-repeated")) {
                                    repeatCols = parser.getAttributeValue(a).toIntOrNull()?.coerceIn(1, 20) ?: 1
                                }
                            }
                        }
                        "p" -> if (inCell) {
                            if (cellSb.isNotEmpty()) cellSb.append(" ")
                            inPara = true
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inCell && inPara) cellSb.append(parser.text ?: "")
                }
                XmlPullParser.END_TAG -> {
                    when (tag) {
                        "p" -> inPara = false
                        "table-cell" -> if (inRow && inCell) {
                            val valStr = cellSb.toString()
                            if (valStr.isNotEmpty() || currentRow.size < 16) {
                                repeat(repeatCols) {
                                    if (currentRow.size < MAX_IMPORT_COLS) currentRow.add(valStr)
                                }
                            }
                            inCell = false
                        }
                        "table-row" -> if (inRow) {
                            if (currentRow.any { it.isNotBlank() }) {
                                rows.add(currentRow)
                            }
                            inRow = false
                        }
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun parseHtmlBookmarksRows(html: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        rows.add(listOf("title", "url"))
        val aRegex = Regex("""(?is)<a\s+[^>]*href=["']([^"']+)["'][^>]*>(.*?)</a>""")
        val tagStrip = Regex("<[^>]+>")
        for (m in aRegex.findAll(html)) {
            if (rows.size >= MAX_IMPORT_ROWS) break
            val href = m.groupValues[1].trim()
            val label = m.groupValues[2].replace(tagStrip, "").trim().ifBlank { href }
            if (href.isNotBlank()) {
                rows.add(listOf(label, href))
            }
        }
        return rows
    }

    private fun parseHtmlTableRows(html: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val trRegex = Regex("(?is)<tr[^>]*>(.*?)</tr>")
        val tdRegex = Regex("(?is)<t[dh][^>]*>(.*?)</t[dh]>")
        val tagStrip = Regex("<[^>]+>")

        for (trMatch in trRegex.findAll(html)) {
            if (rows.size >= MAX_IMPORT_ROWS) break
            val cells = mutableListOf<String>()
            for (tdMatch in tdRegex.findAll(trMatch.groupValues[1])) {
                if (cells.size >= MAX_IMPORT_COLS) break
                val cleaned = tdMatch.groupValues[1]
                    .replace(tagStrip, " ")
                    .replace("&nbsp;", " ")
                    .replace("&amp;", "&")
                    .replace("&lt;", "<")
                    .replace("&gt;", ">")
                    .replace("&quot;", "\"")
                    .replace("&#39;", "'")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                cells.add(cleaned)
            }
            if (cells.any { it.isNotBlank() }) rows.add(cells)
        }
        return rows
    }

    private fun parseXml2003SpreadsheetRows(xml: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)), "UTF-8")

        var currentRow = mutableListOf<String>()
        var inRow = false
        var inData = false
        val sb = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT && rows.size < MAX_IMPORT_ROWS) {
            val tag = parser.name?.substringAfter(':') ?: ""
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "Row" -> {
                            inRow = true
                            currentRow = mutableListOf()
                        }
                        "Data" -> if (inRow) {
                            inData = true
                            sb.clear()
                        }
                    }
                }
                XmlPullParser.TEXT -> if (inData) sb.append(parser.text ?: "")
                XmlPullParser.END_TAG -> {
                    when (tag) {
                        "Data" -> if (inData) {
                            if (currentRow.size < MAX_IMPORT_COLS) currentRow.add(sb.toString())
                            inData = false
                        }
                        "Row" -> if (inRow) {
                            if (currentRow.any { it.isNotBlank() }) rows.add(currentRow)
                            inRow = false
                        }
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun parseLegacyXlsRows(oleBytes: ByteArray): List<List<String>> {
        val buf = ByteBuffer.wrap(oleBytes).order(ByteOrder.LITTLE_ENDIAN)
        if (oleBytes.size < 512) error("File .xls corrotto o troncato")

        val sectorShift = buf.getShort(30).toInt() and 0xFFFF
        val sectorSize = 1 shl sectorShift
        val firstDirSector = buf.getInt(48)

        val difat = mutableListOf<Int>()
        for (i in 0 until 109) {
            val sec = buf.getInt(76 + i * 4)
            if (sec >= 0) difat.add(sec)
        }

        fun sectorOffset(secId: Int): Int = (secId + 1) * sectorSize

        val fat = mutableListOf<Int>()
        for (fatSec in difat) {
            val off = sectorOffset(fatSec)
            if (off < 0 || off + sectorSize > oleBytes.size) continue
            for (j in 0 until sectorSize / 4) {
                fat.add(buf.getInt(off + j * 4))
            }
        }

        fun readChain(startSec: Int): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            var sec = startSec
            val visited = HashSet<Int>()
            while (sec >= 0 && sec < fat.size && visited.add(sec)) {
                val off = sectorOffset(sec)
                if (off < 0 || off + sectorSize > oleBytes.size) break
                out.write(oleBytes, off, sectorSize)
                sec = fat[sec]
            }
            return out.toByteArray()
        }

        val dirBytes = readChain(firstDirSector)
        var workbookStartSec = -1
        var workbookSize = 0
        var off = 0
        while (off + 128 <= dirBytes.size) {
            val dirBuf = ByteBuffer.wrap(dirBytes, off, 128).order(ByteOrder.LITTLE_ENDIAN)
            val nameLen = (dirBuf.getShort(64).toInt() and 0xFFFF)
            if (nameLen >= 2 && nameLen <= 64) {
                val nameChars = CharArray((nameLen / 2) - 1)
                for (c in nameChars.indices) {
                    nameChars[c] = dirBuf.getShort(c * 2).toInt().toChar()
                }
                val entryName = String(nameChars)
                if (entryName.equals("Workbook", ignoreCase = true) ||
                    entryName.equals("Book", ignoreCase = true)
                ) {
                    workbookStartSec = dirBuf.getInt(116)
                    workbookSize = dirBuf.getInt(120)
                    break
                }
            }
            off += 128
        }

        if (workbookStartSec < 0) {
            error("Impossibile leggere il flusso Workbook dal file .xls. Salvalo come .xlsx o .csv in Excel.")
        }

        val rawWb = readChain(workbookStartSec)
        val wbLen = if (workbookSize in 1..rawWb.size) workbookSize else rawWb.size
        val wb = ByteBuffer.wrap(rawWb, 0, wbLen).order(ByteOrder.LITTLE_ENDIAN)

        val sharedStrings = mutableListOf<String>()
        val cells = mutableMapOf<Int, MutableMap<Int, String>>()

        var pos = 0
        while (pos + 4 <= wbLen) {
            val recType = wb.getShort(pos).toInt() and 0xFFFF
            val recLen = wb.getShort(pos + 2).toInt() and 0xFFFF
            val dataStart = pos + 4
            if (dataStart + recLen > wbLen) break

            when (recType) {
                0x00FC -> {
                    if (recLen >= 8) {
                        val uniqueCount = wb.getInt(dataStart + 4)
                        var p = dataStart + 8
                        val end = dataStart + recLen
                        for (sIdx in 0 until uniqueCount.coerceAtMost(50_000)) {
                            if (p + 3 > end) break
                            val cch = wb.getShort(p).toInt() and 0xFFFF
                            val flags = wb.get(p + 2).toInt() and 0xFF
                            p += 3
                            val isUnicode = (flags and 0x01) != 0
                            val hasAsian = (flags and 0x04) != 0
                            val hasRich = (flags and 0x08) != 0
                            var rtRuns = 0
                            var asianBytes = 0
                            if (hasRich && p + 2 <= end) {
                                rtRuns = wb.getShort(p).toInt() and 0xFFFF
                                p += 2
                            }
                            if (hasAsian && p + 4 <= end) {
                                asianBytes = wb.getInt(p)
                                p += 4
                            }
                            val byteCount = if (isUnicode) cch * 2 else cch
                            if (p + byteCount > end) break
                            val str = if (isUnicode) {
                                String(rawWb, p, byteCount, Charsets.UTF_16LE)
                            } else {
                                String(rawWb, p, byteCount, Charsets.ISO_8859_1)
                            }
                            sharedStrings.add(str)
                            p += byteCount + (rtRuns * 4) + asianBytes
                        }
                    }
                }
                0x00FD -> {
                    if (recLen >= 10) {
                        val r = wb.getShort(dataStart).toInt() and 0xFFFF
                        val c = wb.getShort(dataStart + 2).toInt() and 0xFFFF
                        if (r in 0 until MAX_IMPORT_ROWS && c in 0 until MAX_IMPORT_COLS) {
                            val sstIdx = wb.getInt(dataStart + 6)
                            val text = if (sstIdx in sharedStrings.indices) sharedStrings[sstIdx] else ""
                            if (text.isNotBlank()) cells.getOrPut(r) { mutableMapOf() }[c] = text
                        }
                    }
                }
                0x0204 -> {
                    if (recLen >= 8) {
                        val r = wb.getShort(dataStart).toInt() and 0xFFFF
                        val c = wb.getShort(dataStart + 2).toInt() and 0xFFFF
                        val len = wb.getShort(dataStart + 6).toInt() and 0xFFFF
                        if (r in 0 until MAX_IMPORT_ROWS && c in 0 until MAX_IMPORT_COLS &&
                            dataStart + 8 + len <= dataStart + recLen
                        ) {
                            val text = String(rawWb, dataStart + 8, len, Charsets.ISO_8859_1)
                            if (text.isNotBlank()) cells.getOrPut(r) { mutableMapOf() }[c] = text
                        }
                    }
                }
                0x0203 -> {
                    if (recLen >= 14) {
                        val r = wb.getShort(dataStart).toInt() and 0xFFFF
                        val c = wb.getShort(dataStart + 2).toInt() and 0xFFFF
                        if (r in 0 until MAX_IMPORT_ROWS && c in 0 until MAX_IMPORT_COLS) {
                            val num = wb.getDouble(dataStart + 6)
                            val str = if (num % 1.0 == 0.0) num.toLong().toString() else num.toString()
                            cells.getOrPut(r) { mutableMapOf() }[c] = str
                        }
                    }
                }
            }
            pos = dataStart + recLen
        }

        if (cells.isEmpty()) {
            error("Nessuna cella leggibile nel file .xls. Aprilo in Excel e salvalo come .xlsx o .csv.")
        }

        return cells.keys.sorted().map { rIdx ->
            val rowMap = cells[rIdx] ?: emptyMap()
            val maxCol = (rowMap.keys.maxOrNull() ?: 0).coerceAtMost(MAX_IMPORT_COLS - 1)
            (0..maxCol).map { cIdx -> rowMap[cIdx] ?: "" }
        }
    }

    private fun parseCsvRows(text: String): List<List<String>> {
        val cleanText = text.removePrefix("\uFEFF")
        val firstLine = cleanText.lineSequence().firstOrNull { it.isNotBlank() } ?: return emptyList()

        val semicolons = firstLine.count { it == ';' }
        val commas = firstLine.count { it == ',' }
        val tabs = firstLine.count { it == '\t' }
        val pipes = firstLine.count { it == '|' }
        val delimiter = when {
            semicolons >= commas && semicolons >= tabs && semicolons >= pipes && semicolons > 0 -> ';'
            tabs > commas && tabs > semicolons && tabs >= pipes -> '\t'
            pipes > commas && pipes > semicolons -> '|'
            else -> ','
        }

        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0

        while (i < cleanText.length && rows.size < MAX_IMPORT_ROWS) {
            val c = cleanText[i]
            when {
                c == '"' -> {
                    if (inQuotes && i + 1 < cleanText.length && cleanText[i + 1] == '"') {
                        sb.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                c == delimiter && !inQuotes -> {
                    if (currentRow.size < MAX_IMPORT_COLS) currentRow.add(sb.toString())
                    sb.clear()
                }
                (c == '\n' || c == '\r') && !inQuotes -> {
                    if (c == '\r' && i + 1 < cleanText.length && cleanText[i + 1] == '\n') {
                        i++
                    }
                    if (currentRow.size < MAX_IMPORT_COLS) currentRow.add(sb.toString())
                    sb.clear()
                    if (currentRow.any { it.isNotBlank() }) rows.add(currentRow.toList())
                    currentRow.clear()
                }
                else -> sb.append(c)
            }
            i++
        }
        if ((sb.isNotEmpty() || currentRow.isNotEmpty()) && rows.size < MAX_IMPORT_ROWS) {
            if (currentRow.size < MAX_IMPORT_COLS) currentRow.add(sb.toString())
            if (currentRow.any { it.isNotBlank() }) rows.add(currentRow.toList())
        }
        return rows
    }
}

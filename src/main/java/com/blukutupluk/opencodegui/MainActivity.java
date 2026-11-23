package com.blukutupluk.opencodegui.debug;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Base64;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final String PAIR_URL = "http://127.0.0.1:3000/auto-pair";
    private static final String PREF = "gui_prefs";
    private static final String PREF_THEME = "theme_id";
    private static final String PREF_BATTERY_PROMPT = "battery_prompt_done";
    private static final int PICK_FILE = 1001;

    // ID tema bawaan OpenCode (36 tema tersedia; ini yang paling mirip AI populer).
    private static final String[] THEME_IDS = {
            "oc-2", "vercel", "cursor", "github", "dracula", "nord",
            "tokyonight", "catppuccin", "one-dark", "gruvbox", "amoled", "mercury"
    };
    private static final String[] THEME_LABELS = {
            "OpenCode (bawaan)", "Vercel / v0 — minimal", "Cursor — editor AI",
            "GitHub Dark", "Dracula", "Nord", "Tokyo Night", "Catppuccin",
            "One Dark", "Gruvbox", "AMOLED — hitam pekat", "Mercury — terang"
    };
    private static final String[] THEME_SCHEMES = {
            "dark", "dark", "dark", "dark", "dark", "dark",
            "dark", "dark", "dark", "dark", "dark", "light"
    };

    private WebView webView;
    private ProgressBar progress;
    private View loadingPanel;
    private View errorPanel;
    private TextView loadingLabel;
    private SharedPreferences prefs;
    private String currentTheme = "oc-2";
    private boolean hasError = false;
    private boolean themeReady = false;
    private boolean healing = false;
    private long lastHealAt = 0L;
    private PowerManager.WakeLock wakeLock;
    private ValueCallback<Uri[]> filePathCallback;
    private SpeechRecognizer speechRecognizer;
    private RecognitionListener speechRecognitionListener;
    private TextToSpeech textToSpeech;
    private boolean ttsEnabled = false;
    private boolean speechListening = false;
    private boolean ttsReady = false;
    private String pendingSpeak = null;
    private int ttsRetryCount = 0;
    private String authToken = null;
    private String currentSessionId = null;
    private android.os.Handler uiHandler = new android.os.Handler(android.os.Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        getWindow().setStatusBarColor(0xFF0B0B0F);
        getWindow().setNavigationBarColor(0xFF0B0B0F);

        prefs = getSharedPreferences(PREF, MODE_PRIVATE);
        currentTheme = prefs.getString(PREF_THEME, "oc-2");

        // Tahan CPU walau layar mati — service OpenCode di Termux ikut hidup.
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ocgui:keepalive");
            wakeLock.setReferenceCounted(false);
            try { wakeLock.acquire(); } catch (Exception ignored) { }
        }

        webView = findViewById(R.id.webview);
        progress = findViewById(R.id.load_progress);
        loadingPanel = findViewById(R.id.loading_panel);
        errorPanel = findViewById(R.id.error_panel);
        loadingLabel = findViewById(R.id.loading_label);

        webView.setBackgroundColor(0xFF0B0B0F);

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);

        // Jembatan attachment: tombol + bawaan OpenCode (web) tidak punya file picker.
        webView.addJavascriptInterface(new FileBridge(), "AndroidFile");
        webView.addJavascriptInterface(new HealBridge(), "AndroidHeal");

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progress.setProgress(newProgress);
                progress.setVisibility(newProgress > 0 && newProgress < 100 ? View.VISIBLE : View.GONE);
                if (newProgress > 0 && newProgress < 100 && !hasError) {
                    loadingLabel.setText(R.string.connecting);
                }
            }

            // Kalau OpenCode someday pakai <input type="file">, ini juga jalan.
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (filePathCallback != null) filePathCallback.onReceiveValue(null);
                filePathCallback = callback;
                openFilePicker();
                return true;
            }
        });

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                try {
                    android.net.Uri u = android.net.Uri.parse(url);
                    String t = u.getQueryParameter("auth_token");
                    if (t != null && !t.isEmpty()) authToken = t;
                    java.util.regex.Matcher m = java.util.regex.Pattern.compile("/session/([^/?#]+)").matcher(url);
                    if (m.find()) currentSessionId = m.group(1);
                } catch (Exception ignored) { }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                progress.setVisibility(View.GONE);
                injectReceiver();
                injectWatchdog();
                if (hasError) return;
                if (!themeReady) {
                    themeReady = true;
                    applyTheme();
                } else {
                    revealContent();
                }
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                super.onReceivedError(view, request, error);
                if (request != null && request.isForMainFrame()) showError();
            }
        });

        findViewById(R.id.attach_btn).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openFilePicker();
            }
        });

        findViewById(R.id.mic_btn).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startSpeechRecognition();
            }
        });

        findViewById(R.id.tts_btn).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleSpeechOutput();
            }
        });

        findViewById(R.id.theme_btn).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showThemePicker();
            }
        });

        findViewById(R.id.retry_btn).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                freshPair();
            }
        });

        // v1.8: pastikan semua server lokal (OpenCode dll) aktif sebelum WebView load.
        try {
            Runtime.getRuntime().exec(new String[] {
                    "/data/data/com.termux/files/usr/bin/bash",
                    "/data/data/com.termux/files/home/bin/start-all-services"
            });
        } catch (Exception ignored) { }

        webView.loadUrl(PAIR_URL);
        maybePromptBattery();
    }

    /** Pengecualian battery optimization: wajib supaya Termux + app nggak dimatikan Doze. */
    private void maybePromptBattery() {
        if (prefs.getBoolean(PREF_BATTERY_PROMPT, false)) return;
        prefs.edit().putBoolean(PREF_BATTERY_PROMPT, true).apply();

        new AlertDialog.Builder(this)
                .setTitle("Biar tetap hidup")
                .setMessage("Supaya OpenCode nggak mati saat layar HP padam, matikan battery optimization untuk Termux dan aplikasi ini. Termux juga sebaiknya dikunci di Recent Apps.")
                .setPositiveButton("Aktifkan untuk app ini", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        try {
                            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                            i.setData(Uri.parse("package:" + getPackageName()));
                            startActivity(i);
                        } catch (Exception e) {
                            openBatterySettings();
                        }
                    }
                })
                .setNeutralButton("Atur manual", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        openBatterySettings();
                    }
                })
                .setNegativeButton("Nanti", null)
                .show();
    }

    private void openBatterySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        } catch (Exception ignored) { }
    }

    @Override
    protected void onDestroy() {
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        if (speechRecognizer != null) {
            speechRecognizer.cancel();
            speechRecognizer.destroy();
            speechRecognizer = null;
        }
        if (textToSpeech != null) {
            textToSpeech.stop();
            textToSpeech.shutdown();
            textToSpeech = null;
        }
        super.onDestroy();
    }

    /* ===================== REPAIR / PAIR ULANG ===================== */

    /**
     * Bikin pairing baru dari nol. Dipakai saat:
     *  - app balik dari background (service bisa restart saat HP ngunci)
     *  - client OpenCode lempar "Failed to fetch" (token lama / in-memory state mati)
     *  - user pencet tombol retry
     */
    private void freshPair() {
        if (webView == null) return;
        hasError = false;
        themeReady = false;
        errorPanel.setVisibility(View.GONE);
        loadingPanel.animate().cancel();
        loadingPanel.setAlpha(1f);
        loadingPanel.setVisibility(View.VISIBLE);
        progress.setVisibility(View.VISIBLE);
        webView.setVisibility(View.INVISIBLE);

        // Buang state auth/service worker lama supaya tidak menyajikan app shell stale.
        webView.evaluateJavascript(
                "(function(){try{navigator.serviceWorker&&navigator.serviceWorker.getRegistrations()"
                        + ".then(function(rs){rs.forEach(function(r){try{r.unregister()}catch(e){}})})}catch(e){}"
                        + "try{Object.keys(localStorage).forEach(function(k){"
                        + "if(/auth|token|server|session/i.test(k))localStorage.removeItem(k)})}catch(e){}"
                        + "return 1})()", null);
        webView.clearCache(true);

        String url = PAIR_URL + (PAIR_URL.contains("?") ? "&" : "?") + "_r=" + System.currentTimeMillis();
        webView.loadUrl(url);
    }

    /** Jembatan pasif: cuma lapor kalau ada promise rejection "Failed to fetch". */
    public class HealBridge {
        @JavascriptInterface
        public void failed() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    long now = System.currentTimeMillis();
                    if (healing || now - lastHealAt < 15000L) return;
                    lastHealAt = now;
                    healing = true;
                    freshPair();
                    webView.postDelayed(new Runnable() {
                        @Override
                        public void run() { healing = false; }
                    }, 5000L);
                }
            });
        }
    }

    private void injectWatchdog() {
        String js = "(function(){if(window.__ocHealHooked)return;window.__ocHealHooked=true;"
                + "window.addEventListener('unhandledrejection',function(ev){"
                + "var r=ev&&ev.reason;var m=String(r&&(r.message||r)||'');"
                + "if(m.indexOf('Failed to fetch')>=0&&window.AndroidHeal)window.AndroidHeal.failed();"
                + "});})()";
        webView.evaluateJavascript(js, null);
    }

    /* ===================== LAMPIRAN ===================== */

    public class FileBridge {
        @JavascriptInterface
        public void pick() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    openFilePicker();
                }
            });
        }
    }

    private void openFilePicker() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        try {
            startActivityForResult(Intent.createChooser(intent, "Pilih file"), PICK_FILE);
        } catch (Exception e) {
            filePathCallback = null;
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_FILE) return;

        Uri uri = (resultCode == RESULT_OK && data != null) ? data.getData() : null;

        if (filePathCallback != null) {
            filePathCallback.onReceiveValue(uri == null ? null : new Uri[]{uri});
            filePathCallback = null;
            return;
        }
        if (uri != null) attachUri(uri);
    }

    private void attachUri(Uri uri) {
        String name = "lampiran";
        try {
            String display = android.provider.OpenableColumns.DISPLAY_NAME;
            android.database.Cursor c = getContentResolver().query(uri, null, null, null, null);
            if (c != null) {
                int i = c.getColumnIndex(display);
                if (i >= 0 && c.moveToFirst()) name = c.getString(i);
                c.close();
            }
        } catch (Exception ignored) {
        }

        try {
            InputStream is = getContentResolver().openInputStream(uri);
            if (is == null) return;
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
            is.close();
            byte[] bytes = bos.toByteArray();

            String text;
            if (bytes.length > 2 * 1024 * 1024) {
                text = "[File terlalu besar untuk disisipkan sebagai teks: " + bytes.length + " byte]";
            } else {
                String decoded = new String(bytes, "UTF-8");
                boolean printable = true;
                for (int i = 0; i < decoded.length(); i++) {
                    char ch = decoded.charAt(i);
                    if (ch < 32 && ch != '\n' && ch != '\r' && ch != '\t') { printable = false; break; }
                }
                text = printable ? decoded
                        : "[File biner: " + Base64.encodeToString(bytes, Base64.NO_WRAP) + "]";
            }

            String payload = "\n@" + name + "\n```\n" + text + "\n```\n";
            String js = "window.__ocReceiveFile && window.__ocReceiveFile("
                    + JSONObject.quote(name) + "," + JSONObject.quote(payload) + ")";
            webView.evaluateJavascript(js, null);
        } catch (Exception e) {
            webView.evaluateJavascript(
                    "window.__ocToast && window.__ocToast(" + JSONObject.quote("Gagal membaca file") + ")", null);
        }
    }

    /** Shim: menyisipkan lampiran ke composer OpenCode + menimpa tombol + web agar buka picker native. */
    private void injectReceiver() {
        String js = "(function(){"
                + "if(window.__ocHooked)return;window.__ocHooked=true;"
                + "window.__ocReceiveFile=function(name,payload){"
                + "var el=document.querySelector('textarea')||document.querySelector('[contenteditable=\"true\"]');"
                + "if(!el)return false;el.focus();"
                + "try{document.execCommand('insertText',false,payload);}"
                + "catch(e){var proto=el.tagName==='TEXTAREA'?HTMLTextAreaElement.prototype:HTMLElement.prototype;"
                + "var d=Object.getOwnPropertyDescriptor(proto,'value');"
                + "if(d&&d.set)d.set.call(el,(el.value||'')+payload);"
                + "el.dispatchEvent(new Event('input',{bubbles:true}));}"
                + "return true;};"
                + "document.addEventListener('click',function(e){"
                + "var t=e.target;if(!t||!t.closest)return;"
                + "var b=t.closest('button,[role=button]');if(!b)return;"
                + "var k=(b.getAttribute('aria-label')||b.getAttribute('data-slot')||b.textContent||'').toLowerCase();"
                + "if(k.indexOf('attach')>=0||k.indexOf('lampir')>=0||k.indexOf('paperclip')>=0){"
                + "e.preventDefault();e.stopPropagation();"
                + "if(window.AndroidFile)window.AndroidFile.pick();}},true);"
                + "})()";
        webView.evaluateJavascript(js, null);
    }

    /* ===================== TEMA ===================== */

    private void showThemePicker() {
        int selected = 0;
        for (int i = 0; i < THEME_IDS.length; i++) {
            if (THEME_IDS[i].equals(currentTheme)) selected = i;
        }
        final int current = selected;
        new AlertDialog.Builder(this)
                .setTitle(R.string.theme)
                .setSingleChoiceItems(THEME_LABELS, current, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        dialog.dismiss();
                        if (!THEME_IDS[which].equals(currentTheme)) {
                            currentTheme = THEME_IDS[which];
                            prefs.edit().putString(PREF_THEME, currentTheme).apply();
                            applyTheme();
                        }
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private String schemeFor(String id) {
        for (int i = 0; i < THEME_IDS.length; i++) {
            if (THEME_IDS[i].equals(id)) return THEME_SCHEMES[i];
        }
        return "dark";
    }

    private void applyTheme() {
        if (hasError) return;
        String scheme = schemeFor(currentTheme);
        String js = "(function(){"
                + "var set=function(k,v){try{if(localStorage.getItem(k)!==v){localStorage.setItem(k,v);return true;}}catch(e){}return false;};"
                + "var c=false;"
                + "c=set('opencode-theme-id'," + JSONObject.quote(currentTheme) + ")||c;"
                + "c=set('opencode-color-scheme'," + JSONObject.quote(scheme) + ")||c;"
                + "return c;})()";

        webView.evaluateJavascript(js, new ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                boolean changed = "true".equals(value);
                if (changed) {
                    freshPair();
                } else {
                    revealContent();
                }
            }
        });
    }

    /* ===================== UI ===================== */

    private void revealContent() {
        webView.setVisibility(View.VISIBLE);
        if (loadingPanel.getVisibility() != View.VISIBLE) return;
        loadingPanel.animate()
                .alpha(0f)
                .setDuration(220)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        loadingPanel.setVisibility(View.GONE);
                        loadingPanel.setAlpha(1f);
                    }
                })
                .start();
    }

    private void showError() {
        hasError = true;
        progress.setVisibility(View.GONE);
        loadingPanel.setVisibility(View.GONE);
        webView.setVisibility(View.INVISIBLE);
        errorPanel.setAlpha(0f);
        errorPanel.setVisibility(View.VISIBLE);
        errorPanel.animate().alpha(1f).setDuration(180).start();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (!hasError && webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    /* ===================== SPEECH — V2.0 (bicara & mendengar) ===================== */

    private static final int REQ_AUDIO = 2001;

    private void startSpeechRecognition() {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            toast("Speech recognition tidak tersedia di perangkat ini");
            return;
        }
        if (speechRecognizer == null) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
        }
        if (speechRecognitionListener == null) {
            speechRecognitionListener = new RecognitionListener() {
                @Override
                public void onReadyForSpeech(Bundle params) {
                    speechListening = true;
                    toast("Silakan bicara...");
                }

                @Override
                public void onBeginningOfSpeech() {
                }

                @Override
                public void onRmsChanged(float rmsdB) {
                }

                @Override
                public void onBufferReceived(byte[] buffer) {
                }

                @Override
                public void onEndOfSpeech() {
                    speechListening = false;
                }

                @Override
                public void onError(int errorCode) {
                    speechListening = false;
                    if (errorCode == SpeechRecognizer.ERROR_NO_MATCH
                            || errorCode == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        toast("Tidak ada suara terdeteksi");
                    } else if (errorCode == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        toast("Izin mikrofon ditolak");
                    } else if (errorCode == SpeechRecognizer.ERROR_NETWORK
                            || errorCode == SpeechRecognizer.ERROR_NETWORK_TIMEOUT) {
                        toast("Jaringan bermasalah untuk speech recognition");
                    } else {
                        toast("Gagal mendengar (kode " + errorCode + ")");
                    }
                }

                @Override
                public void onResults(Bundle results) {
                    speechListening = false;
                    ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (matches != null && !matches.isEmpty()) {
                        insertTextIntoComposer(matches.get(0));
                    }
                }

                @Override
                public void onPartialResults(Bundle partialResults) {
                }

                @Override
                public void onEvent(int eventType, Bundle params) {
                }
            };
            speechRecognizer.setRecognitionListener(speechRecognitionListener);
        }
        if (speechListening) {
            speechRecognizer.stopListening();
            speechListening = false;
            return;
        }
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID");
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "id-ID");
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        speechRecognizer.startListening(intent);
        speechListening = true;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_AUDIO && grantResults.length > 0
                && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            startSpeechRecognition();
        } else if (requestCode == REQ_AUDIO) {
            toast("Izin mikrofon dibutuhkan untuk fitur bicara");
        }
    }

    private void toast(String message) {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show();
    }

    private void insertTextIntoComposer(String text) {
        if (webView == null) return;
        String js = "window.__ocReceiveFile && window.__ocReceiveFile(" + JSONObject.quote("suara") + "," + JSONObject.quote("\n@suara\n```\n" + text + "\n```\n") + ")";
        webView.evaluateJavascript(js, null);
    }

    private void toggleSpeechOutput() {
        ensureTextToSpeech();
        ttsEnabled = !ttsEnabled;
        if (!ttsEnabled) {
            if (textToSpeech != null) textToSpeech.stop();
            toast("Baca suara: mati");
            return;
        }
        toast("Baca suara: aktif");
        speakLastAnswer();
    }

    private void ensureTextToSpeech() {
        if (textToSpeech != null) return;
        textToSpeech = new TextToSpeech(this, new TextToSpeech.OnInitListener() {
            @Override
            public void onInit(int status) {
                ttsReady = (status == TextToSpeech.SUCCESS);
                if (!ttsReady) {
                    toast("Mesin TTS tidak tersedia di HP ini");
                    return;
                }
                Locale loc = new Locale("id", "ID");
                int res = textToSpeech.isLanguageAvailable(loc);
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    loc = Locale.getDefault();
                    toast("Suara Indonesia tidak ada, pakai bahasa default HP");
                }
                textToSpeech.setLanguage(loc);
                textToSpeech.setSpeechRate(1.0f);
                textToSpeech.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
                    @Override
                    public void onStart(String utteranceId) {
                    }

                    @Override
                    public void onDone(String utteranceId) {
                    }

                    @Override
                    public void onError(String utteranceId) {
                        toast("Gagal membaca suara (mesin TTS error)");
                    }
                });
                if (pendingSpeak != null) {
                    String t = pendingSpeak;
                    pendingSpeak = null;
                    doSpeak(t);
                }
            }
        });
    }

    private void doSpeak(String text) {
        if (text == null || text.trim().isEmpty()) return;
        if (text.length() > 4000) text = text.substring(0, 4000);
        if (textToSpeech == null) {
            ensureTextToSpeech();
            pendingSpeak = text;
            return;
        }
        if (!ttsReady) {
            pendingSpeak = text;
            toast("Menyiapkan suara, coba lagi sebentar");
            return;
        }
        int r = textToSpeech.speak(text, TextToSpeech.QUEUE_FLUSH, null, "oc_tts_answer");
        if (r != TextToSpeech.SUCCESS) {
            toast("TTS gagal dipanggil (kode " + r + ")");
        }
    }

    private void speakLastAnswer() {
        if (authToken == null || authToken.isEmpty()) {
            toast("Token belum siap, coba lagi sebentar");
            // fallback ke DOM
            fetchDomText();
            return;
        }
        String sid = currentSessionId;
        if (sid == null || sid.isEmpty()) {
            // ambil dari URL WebView
            try {
                String u = webView.getUrl();
                if (u != null) {
                    java.util.regex.Matcher m = java.util.regex.Pattern.compile("/session/([^/?#]+)").matcher(u);
                    if (m.find()) sid = m.group(1);
                }
            } catch (Exception ignored) { }
        }
        if (sid == null || sid.isEmpty()) {
            toast("Session ID belum ditemukan");
            fetchDomText();
            return;
        }
        final String fSid = sid;
        final String fToken = authToken;
        toast("Mengambil jawaban terakhir...");
        new Thread(new Runnable() {
            @Override
            public void run() {
                String result = fetchLastAssistantText(fSid, fToken);
                uiHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (result != null && !result.trim().isEmpty()) {
                            toast("OK: " + (result.length() > 40 ? result.substring(0, 40) + "…" : result));
                            doSpeak(result);
                        } else {
                            toast("API kosong, fallback DOM...");
                            fetchDomText();
                        }
                    }
                });
            }
        }).start();
    }

    private String fetchLastAssistantText(String sid, String token) {
        java.net.HttpURLConnection conn = null;
        try {
            String auth = android.util.Base64.encodeToString(("opencode:" + token).getBytes("UTF-8"), android.util.Base64.NO_WRAP);
            java.net.URL url = new java.net.URL("http://127.0.0.1:49374/api/session/" + sid + "/message?limit=20&order=desc");
            conn = (java.net.HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setRequestProperty("Authorization", "Basic " + auth);
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            if (conn.getResponseCode() != 200) return null;
            java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(conn.getInputStream(), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
            org.json.JSONObject root = new org.json.JSONObject(sb.toString());
            org.json.JSONArray data = root.optJSONArray("data");
            if (data == null) return null;
            for (int i = 0; i < data.length(); i++) {
                org.json.JSONObject m = data.optJSONObject(i);
                if (m == null) continue;
                if (!"assistant".equals(m.optString("type"))) continue;
                org.json.JSONArray content = m.optJSONArray("content");
                if (content == null) continue;
                StringBuilder text = new StringBuilder();
                for (int j = 0; j < content.length(); j++) {
                    org.json.JSONObject p = content.optJSONObject(j);
                    if (p == null) continue;
                    if ("text".equals(p.optString("type"))) {
                        String t = p.optString("text", "");
                        if (!t.trim().isEmpty()) {
                            if (text.length() > 0) text.append("\n");
                            text.append(t.trim());
                        }
                    }
                }
                if (text.length() > 0) return text.toString();
            }
            return null;
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private void fetchDomText() {
        if (webView == null) { doSpeak("Tes suara satu dua tiga"); return; }
        String js = "(function(){var s=(window.getSelection?String(window.getSelection()):'').trim();if(s)return JSON.stringify({mode:'sel',t:s});" +
                "var b=document.querySelectorAll('[data-markdown-block]');var best=null,bt=-1/0;" +
                "if(b&&b.length){for(var i=0;i<b.length;i++){var r=b[i].getBoundingClientRect();var t=(r&&isFinite(r.top))?r.top:i;if(t>=bt){bt=t;best=b[i];}}}" +
                "var txt=(best&&best.innerText)?best.innerText.trim():'';" +
                "if(txt)return JSON.stringify({mode:'md',t:txt});" +
                "var body=(document.body&&document.body.innerText)?document.body.innerText.trim():'';" +
                "if(body.length>800)body=body.slice(-800);" +
                "return JSON.stringify({mode:'body',t:body});})()";
        webView.evaluateJavascript(js, new ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                String text = "";
                try {
                    if (value != null && !"null".equals(value)) {
                        org.json.JSONObject o = new org.json.JSONObject(value);
                        text = o.optString("t", "");
                    }
                } catch (Exception ignored) { }
                if (text.trim().isEmpty()) {
                    doSpeak("Tes suara satu dua tiga");
                } else {
                    doSpeak(text);
                }
            }
        });
    }
}

package io.github.todayplus.bogle;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.*;
import android.speech.*;
import android.speech.tts.TextToSpeech;
import android.view.WindowManager;
import android.webkit.*;
import java.io.*;
import java.util.*;
import org.json.JSONObject;

public class MainActivity extends Activity {
  static volatile boolean visible;
  private static final String HOST = "appassets.androidplatform.net";
  private WebView web;
  private TextToSpeech tts;
  private boolean ttsReady;
  private SpeechRecognizer sr;
  private GeolocationPermissions.Callback geo;
  private String geoOrigin;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    Alarms.channels(this);
    Updater.prepare(this);
    lock(getIntent());
    web = new WebView(this);
    web.setBackgroundColor(getColor(R.color.gold));
    setContentView(web);
    WebSettings s = web.getSettings();
    s.setJavaScriptEnabled(true);
    s.setDomStorageEnabled(true);
    s.setGeolocationEnabled(true);
    s.setMediaPlaybackRequiresUserGesture(false);
    s.setAllowFileAccess(false);
    s.setTextZoom(100);
    web.addJavascriptInterface(new Bridge(), "BogleNative");
    web.setWebViewClient(new WebViewClient() {
      @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
        Uri u = r.getUrl();
        if (!HOST.equals(u.getHost())) return null;
        String p = u.getPath() == null || u.getPath().equals("/") ? "index.html" : u.getPath().substring(1);
        String t = p.endsWith(".html") ? "text/html" : p.endsWith(".png") ? "image/png" : p.endsWith(".webmanifest") ? "application/manifest+json" : "application/octet-stream";
        try {
          File f = Updater.page(MainActivity.this);
          if (p.equals("index.html") && f.exists()) return new WebResourceResponse(t, "utf-8", new FileInputStream(f));
          return new WebResourceResponse(t, "utf-8", getAssets().open(p));
        }
        catch (IOException e) { return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", new HashMap<>(), new ByteArrayInputStream(new byte[0])); }
      }
      @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
        if (HOST.equals(r.getUrl().getHost())) return false;
        try { startActivity(new Intent(Intent.ACTION_VIEW, r.getUrl())); } catch (ActivityNotFoundException ignored) { }
        return true;
      }
    });
    web.setWebChromeClient(new WebChromeClient() {
      @Override public void onGeolocationPermissionsShowPrompt(String o, GeolocationPermissions.Callback c) {
        if (has(Manifest.permission.ACCESS_FINE_LOCATION)) { c.invoke(o, true, false); return; }
        geo = c; geoOrigin = o;
        requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 2);
      }
    });
    tts = new TextToSpeech(this, st -> { if (st == TextToSpeech.SUCCESS) { tts.setLanguage(Locale.KOREAN); ttsReady = true; } });
    web.loadUrl("https://" + HOST + "/index.html");
  }

  /** 알람으로 열렸을 때만 잠금화면 위에 보인다. */
  private void lock(Intent i) {
    boolean r = i != null && i.getBooleanExtra("ring", false);
    if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(r); setTurnScreenOn(r); }
    else if (r) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
  }

  @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); lock(i); }

  @Override protected void onStart() {
    super.onStart();
    visible = true;
    getSystemService(NotificationManager.class).cancelAll();
    if (Updater.pageReady && Updater.idle(this)) { Updater.pageReady = false; web.reload(); }
    Updater.check(this, false);
  }

  @Override protected void onStop() {
    super.onStop();
    visible = false;
    stopListening();
    lock(null);
    Alarms.ongoing(this);
    Updater.background(this);
  }

  @Override protected void onDestroy() {
    if (tts != null) tts.shutdown();
    if (sr != null) sr.destroy();
    web.destroy();
    super.onDestroy();
  }

  @Override public void onBackPressed() { moveTaskToBack(true); }

  private boolean has(String p) { return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }

  @Override public void onRequestPermissionsResult(int code, String[] p, int[] g) {
    boolean ok = g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED;
    if (code == 2 && geo != null) { geo.invoke(geoOrigin, ok, false); geo = null; }
    if (code == 3) { if (ok) startListening(); else js("bogleEnd('not-allowed')"); }
  }

  private void js(String x) { web.evaluateJavascript(x, null); }

  private void stopListening() { if (sr != null) { sr.cancel(); sr.destroy(); sr = null; js("bogleEnd('')"); } }

  private void startListening() {
    if (!SpeechRecognizer.isRecognitionAvailable(this)) { js("bogleEnd('unavailable')"); return; }
    if (sr != null) sr.destroy();
    sr = SpeechRecognizer.createSpeechRecognizer(this);
    sr.setRecognitionListener(new RecognitionListener() {
      private void end() { if (sr != null) { sr.destroy(); sr = null; } js("bogleEnd('')"); }
      @Override public void onResults(Bundle b) {
        ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (r != null && !r.isEmpty()) js("bogleHeard(" + JSONObject.quote(r.get(0)) + ")");
        end();
      }
      @Override public void onError(int e) { end(); }
      @Override public void onReadyForSpeech(Bundle b) { }
      @Override public void onBeginningOfSpeech() { }
      @Override public void onRmsChanged(float v) { }
      @Override public void onBufferReceived(byte[] b) { }
      @Override public void onEndOfSpeech() { }
      @Override public void onPartialResults(Bundle b) { }
      @Override public void onEvent(int t, Bundle b) { }
    });
    sr.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR"));
  }

  /** 웹 화면에서 window.BogleNative 로 부르는 기능 */
  private final class Bridge {
    @JavascriptInterface public void schedule(String json) {
      runOnUiThread(() -> {
        Alarms.set(MainActivity.this, json);
        if (json.length() > 2 && Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS) && !Alarms.prefs(MainActivity.this).getBoolean("asked", false)) {
          Alarms.prefs(MainActivity.this).edit().putBoolean("asked", true).apply();
          requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
      });
    }
    @JavascriptInterface public void keep(boolean on) {
      runOnUiThread(() -> { if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); });
    }
    @JavascriptInterface public void speak(String x, int vol) {
      runOnUiThread(() -> { if (!ttsReady) return; Bundle b = new Bundle(); b.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, vol / 100f); tts.speak(x, TextToSpeech.QUEUE_ADD, b, "b"); });
    }
    @JavascriptInterface public String version() { return "2." + Updater.version(MainActivity.this); }
    @JavascriptInterface public void update() { runOnUiThread(() -> Updater.check(MainActivity.this, true)); }
    @JavascriptInterface public void listen() {
      runOnUiThread(() -> { if (has(Manifest.permission.RECORD_AUDIO)) startListening(); else requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 3); });
    }
  }
}

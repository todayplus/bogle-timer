package io.github.todayplus.bogle;

import android.app.*;
import android.content.*;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/**
 * 1) 화면(index.html)은 GitHub Pages의 최신본을 받아 두었다가 다음에 열 때 쓴다.
 * 2) 앱 자체(APK)는 새 버전이 있으면 받아서 설치한다. 서명이 다르면 안드로이드가 설치를 거부한다.
 */
final class Updater {
  private static final String PAGE = "https://todayplus.github.io/bogle-timer/index.html";
  private static final String REL = "https://github.com/todayplus/bogle-timer/releases/download/android/";
  private static final long GAP = 3 * 3600_000L;
  private static final String TAG = "BogleUpdate";
  static volatile boolean pageReady;
  private static volatile boolean busy, asked;
  private static final Handler ui = new Handler(Looper.getMainLooper());

  static SharedPreferences prefs(Context c) { return c.getSharedPreferences("update", 0); }

  static long version(Context c) {
    try {
      android.content.pm.PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
      return Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode;
    } catch (Exception e) { return 0; }
  }

  static File page(Context c) { return new File(c.getFilesDir(), "index.html"); }
  private static File apk(Context c) { return new File(c.getCacheDir(), "update.apk"); }

  /** 앱이 새로 설치되면 예전에 받아 둔 화면과 설치 파일을 버린다. */
  static void prepare(Context c) {
    if (prefs(c).getLong("v", 0) == version(c)) return;
    page(c).delete(); apk(c).delete();
    prefs(c).edit().clear().putLong("v", version(c)).apply();
  }

  static void check(Activity a, boolean manual) {
    if (busy) return;
    if (!manual && System.currentTimeMillis() - prefs(a).getLong("at", 0) < GAP) { offer(a); return; }
    busy = true;
    Context c = a.getApplicationContext();
    new Thread(() -> {
      String msg = "최신 버전입니다";
      boolean fresh = false;
      try { // 화면을 못 받아도 아래 앱 확인은 계속한다
        byte[] b = get(PAGE, 5_000_000);
        String s = new String(b, StandardCharsets.UTF_8);
        if (b.length > 20_000 && s.contains("BogleNative") && s.trim().endsWith("</html>") && !java.util.Arrays.equals(b, current(c))) {
          File t = new File(c.getFilesDir(), "index.tmp");
          Files.write(t.toPath(), b);
          Files.move(t.toPath(), page(c).toPath(), StandardCopyOption.REPLACE_EXISTING);
          pageReady = true; msg = "새 화면을 받았습니다. 앱을 다시 열면 적용됩니다";
        }
      } catch (Exception e) { Log.w(TAG, "page", e); }
      try {
        long v = Long.parseLong(new String(get(REL + "version.txt", 100), StandardCharsets.UTF_8).trim());
        if (v > version(c)) {
          if (prefs(c).getLong("apk", 0) != v || !apk(c).exists()) {
            prefs(c).edit().remove("apk").apply();
            Files.write(apk(c).toPath(), get(REL + "bogle-timer.apk", 50_000_000));
            prefs(c).edit().putLong("apk", v).apply();
          }
          fresh = true;
        }
        prefs(c).edit().putLong("at", System.currentTimeMillis()).apply();
      } catch (Exception e) { Log.w(TAG, "apk", e); msg = "업데이트를 확인하지 못했습니다. 인터넷 연결을 확인해 주세요"; }
      busy = false;
      String m = msg; boolean f = fresh;
      Log.i(TAG, "checked: now=" + version(c) + " fresh=" + f + " page=" + pageReady);
      ui.post(() -> {
        if (f) { if (manual) asked = false; offer(a); }
        else if (manual) Toast.makeText(c, m, Toast.LENGTH_LONG).show();
      });
    }).start();
  }

  private static byte[] current(Context c) throws IOException {
    if (page(c).exists()) return Files.readAllBytes(page(c).toPath());
    try (InputStream i = c.getAssets().open("index.html")) { return read(i, 5_000_000); }
  }

  private static byte[] get(String u, int max) throws IOException {
    HttpURLConnection h = (HttpURLConnection) new URL(u).openConnection();
    h.setConnectTimeout(10000); h.setReadTimeout(20000); h.setUseCaches(false);
    try {
      if (h.getResponseCode() != 200 || !"https".equals(h.getURL().getProtocol())) throw new IOException("HTTP " + h.getResponseCode());
      try (InputStream i = h.getInputStream()) { return read(i, max); }
    } finally { h.disconnect(); }
  }

  private static byte[] read(InputStream i, int max) throws IOException {
    ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[16384]; int n;
    while ((n = i.read(b)) > 0) { o.write(b, 0, n); if (o.size() > max) throw new IOException("too big"); }
    return o.toByteArray();
  }

  static boolean idle(Context c) { return Alarms.prefs(c).getString("list", "[]").length() <= 2; }
  static boolean ready(Context c) { return prefs(c).getLong("apk", 0) > version(c) && apk(c).exists(); }

  /** 앱이 스스로 설치한 적이 있고 안드로이드 12 이상이면 확인창 없이 설치할 수 있다. */
  private static boolean silent(Context c) {
    if (Build.VERSION.SDK_INT < 31 || prefs(c).getBoolean("needUser", false) || !c.getPackageManager().canRequestPackageInstalls()) return false;
    try { return c.getPackageName().equals(c.getPackageManager().getInstallSourceInfo(c.getPackageName()).getInstallingPackageName()); }
    catch (Exception e) { return false; }
  }

  /** 앱을 벗어났고 도는 타이머가 없을 때 조용히 설치한다. */
  static void background(Context c) { if (ready(c) && idle(c) && silent(c)) install(c); }

  private static void offer(Activity a) {
    Log.i(TAG, "offer: ready=" + ready(a) + " silent=" + silent(a) + " idle=" + idle(a) + " visible=" + MainActivity.visible);
    if (!ready(a) || silent(a) || asked || a.isFinishing() || !MainActivity.visible || !idle(a)) return;
    asked = true;
    new AlertDialog.Builder(a).setTitle("보글타이머 새 버전").setMessage("새 버전이 준비됐습니다. 저장한 레시피와 설정은 그대로 남습니다.")
        .setPositiveButton("업데이트", (d, w) -> {
          if (a.getPackageManager().canRequestPackageInstalls()) { install(a); return; }
          asked = false;
          Toast.makeText(a, "보글타이머의 앱 설치를 허용한 뒤 돌아와 주세요", Toast.LENGTH_LONG).show();
          a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName())));
        }).setNegativeButton("나중에", null).show();
  }

  private static void install(Context x) {
    if (busy) return;
    busy = true;
    Context c = x.getApplicationContext();
    new Thread(() -> {
      try {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(c.getPackageName());
        if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int id = pi.createSession(p);
        try (PackageInstaller.Session s = pi.openSession(id)) {
          byte[] b = Files.readAllBytes(apk(c).toPath());
          try (OutputStream o = s.openWrite("base.apk", 0, b.length)) { o.write(b); s.fsync(o); }
          Intent n = new Intent(c, InstallReceiver.class);
          s.commit(PendingIntent.getBroadcast(c, 950, n, PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0)).getIntentSender());
        }
      } catch (Exception e) { Log.w(TAG, "install", e); ui.post(() -> Toast.makeText(c, "업데이트를 설치하지 못했습니다", Toast.LENGTH_LONG).show()); }
      busy = false;
    }).start();
  }

  public static class InstallReceiver extends BroadcastReceiver {
    @SuppressWarnings("deprecation")
    @Override public void onReceive(Context c, Intent i) {
      int s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
      Log.i(TAG, "install status " + s + " " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
      if (s == PackageInstaller.STATUS_PENDING_USER_ACTION) {
        if (!MainActivity.visible) { prefs(c).edit().putBoolean("needUser", true).apply(); return; }
        Intent n = i.getParcelableExtra(Intent.EXTRA_INTENT);
        if (n != null) c.startActivity(n.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
      } else if (s != PackageInstaller.STATUS_SUCCESS && s != PackageInstaller.STATUS_FAILURE_ABORTED) {
        prefs(c).edit().remove("apk").remove("at").putBoolean("needUser", true).apply();
      }
    }
  }
}

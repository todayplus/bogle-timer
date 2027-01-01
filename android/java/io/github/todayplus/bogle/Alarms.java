package io.github.todayplus.bogle;

import android.app.*;
import android.content.*;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import org.json.*;

/** 웹 화면이 넘겨준 알람 목록을 휴대폰 알람 기능(AlarmManager)에 등록한다. */
final class Alarms {
  static final int MAX = 40, RUN = 1, CUE = 2, RING = 3;
  static final String STOP = "stop";

  static SharedPreferences prefs(Context c) { return c.getSharedPreferences("alarms", 0); }

  static PendingIntent alarm(Context c, int i, JSONObject e) {
    Intent n = new Intent(c, AlarmReceiver.class).setAction("a" + i);
    if (e != null) n.putExtra("t", e.optString("t")).putExtra("b", e.optString("b")).putExtra("r", e.optInt("r"));
    return PendingIntent.getBroadcast(c, i, n, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  }

  static PendingIntent open(Context c, boolean ring) {
    Intent n = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("ring", ring);
    return PendingIntent.getActivity(c, ring ? 901 : 900, n, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  }

  static void set(Context c, String json) {
    prefs(c).edit().putString("list", json).apply();
    AlarmManager am = c.getSystemService(AlarmManager.class);
    try {
      JSONArray a = new JSONArray(json);
      for (int i = 0; i < MAX; i++) {
        JSONObject e = i < a.length() ? a.getJSONObject(i) : null;
        PendingIntent p = alarm(c, i, e);
        if (e == null) { am.cancel(p); continue; }
        long at = e.getLong("at");
        if (at <= System.currentTimeMillis()) { am.cancel(p); continue; }
        try { am.setAlarmClock(new AlarmManager.AlarmClockInfo(at, open(c, false)), p); }
        catch (SecurityException x) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p); }
      }
    } catch (JSONException ignored) { }
  }

  static void channels(Context c) {
    NotificationManager m = c.getSystemService(NotificationManager.class);
    Uri alarm = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
    NotificationChannel r = new NotificationChannel("ring", "타이머 종료 알람", NotificationManager.IMPORTANCE_HIGH);
    r.setSound(alarm, new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
    r.enableVibration(true);
    r.setVibrationPattern(new long[]{0, 500, 300, 500, 300});
    r.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
    NotificationChannel q = new NotificationChannel("cue", "조리 중 알림", NotificationManager.IMPORTANCE_HIGH);
    q.enableVibration(true);
    q.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
    NotificationChannel n = new NotificationChannel("run", "작동 중인 타이머", NotificationManager.IMPORTANCE_LOW);
    m.createNotificationChannel(r); m.createNotificationChannel(q); m.createNotificationChannel(n);
  }

  /** 앱이 화면에 없을 때 가장 먼저 끝나는 타이머의 남은 시간을 알림창에 보여준다. */
  static void ongoing(Context c) {
    NotificationManager m = c.getSystemService(NotificationManager.class);
    try {
      JSONArray a = new JSONArray(prefs(c).getString("list", "[]"));
      for (int i = 0; i < a.length(); i++) {
        JSONObject e = a.getJSONObject(i);
        if (e.optInt("r") == 0 || e.getLong("at") <= System.currentTimeMillis() + 500) continue;
        m.notify(RUN, new Notification.Builder(c, "run").setSmallIcon(R.drawable.ic_stat).setContentTitle(e.optString("t").replace(" 완료", "")).setContentText("남은 시간")
            .setWhen(e.getLong("at")).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open(c, false)).build());
        return;
      }
    } catch (JSONException ignored) { }
    m.cancel(RUN);
  }

  static void show(Context c, String t, String b, boolean ring) {
    channels(c);
    Notification.Builder n = new Notification.Builder(c, ring ? "ring" : "cue").setSmallIcon(R.drawable.ic_stat).setColor(0xFFD3231B).setContentTitle(t).setContentText(b)
        .setContentIntent(open(c, ring)).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PUBLIC);
    if (ring) {
      PendingIntent stop = PendingIntent.getBroadcast(c, 902, new Intent(c, AlarmReceiver.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
      n.setCategory(Notification.CATEGORY_ALARM).setFullScreenIntent(open(c, true), true).setTimeoutAfter(300000)
          .addAction(new Notification.Action.Builder(null, "알람 끄기", stop).build());
    }
    Notification x = n.build();
    if (ring) x.flags |= Notification.FLAG_INSISTENT;
    c.getSystemService(NotificationManager.class).notify(ring ? RING : CUE, x);
  }
}

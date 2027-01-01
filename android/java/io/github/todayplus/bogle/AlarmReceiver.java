package io.github.todayplus.bogle;

import android.app.NotificationManager;
import android.content.*;

public class AlarmReceiver extends BroadcastReceiver {
  @Override public void onReceive(Context c, Intent i) {
    if (Alarms.STOP.equals(i.getAction())) { c.getSystemService(NotificationManager.class).cancel(Alarms.RING); return; }
    if (MainActivity.visible) return; // 화면에 떠 있으면 앱이 직접 울린다
    Alarms.show(c, i.getStringExtra("t"), i.getStringExtra("b"), i.getIntExtra("r", 1) == 1);
    Alarms.ongoing(c);
  }
}

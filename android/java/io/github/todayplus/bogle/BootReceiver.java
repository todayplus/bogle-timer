package io.github.todayplus.bogle;

import android.content.*;

public class BootReceiver extends BroadcastReceiver {
  @Override public void onReceive(Context c, Intent i) {
    Alarms.channels(c);
    Alarms.set(c, Alarms.prefs(c).getString("list", "[]"));
    Alarms.ongoing(c);
  }
}

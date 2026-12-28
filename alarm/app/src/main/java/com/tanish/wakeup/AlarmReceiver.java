package com.tanish.wakeup;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        int id = intent.getIntExtra("id", -2);
        if (id == -2) return;
        if (id >= 0) {
            Data.Alarm a = Data.find(ctx, id);
            if (a == null || !a.on) return;
            Sched.schedule(ctx, a);
        }
        Intent s = new Intent(ctx, RingService.class);
        s.putExtra("id", id);
        ctx.startForegroundService(s);
    }
}

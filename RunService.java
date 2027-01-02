package com.pavdew.pyscript;

import android.app.*;
import android.content.Intent;
import android.os.*;

// держит приложение живым, пока выполняется скрипт
public class RunService extends Service {
    private PowerManager.WakeLock lock;

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (intent == null || "stop".equals(intent.getAction())) {
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("run", "Выполнение скрипта", NotificationManager.IMPORTANCE_LOW));
            builder = new Notification.Builder(this, "run");
        } else builder = new Notification.Builder(this);
        PendingIntent open = PendingIntent.getActivity(this, 0,
            new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        startForeground(1, builder.setSmallIcon(R.drawable.play).setContentTitle("Python Script")
            .setContentText("Скрипт работает").setContentIntent(open).setOngoing(true).build());
        if (lock == null) {
            lock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "pyscript:run");
            lock.acquire();
        }
        return START_NOT_STICKY;
    }

    // смахнули приложение из недавних: полностью останавливаем скрипт
    @Override public void onTaskRemoved(Intent root) {
        stopSelf();
        android.os.Process.killProcess(android.os.Process.myPid());
    }

    @Override public void onDestroy() {
        if (lock != null && lock.isHeld()) lock.release();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}

package local.deskbuddies;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

public final class CompanionService extends Service {
    private EventServer server;
    @Override public void onCreate() {
        super.onCreate();
        String channel = "desk_receiver";
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            nm.createNotificationChannel(new NotificationChannel(channel, "伙伴连接", NotificationManager.IMPORTANCE_LOW));
        }
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, channel) : new Notification.Builder(this);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        b.setContentTitle("桌面伙伴正在接收 AI 消息").setContentText("点击返回伙伴 · 端口 " + AppState.PORT)
            .setSmallIcon(R.drawable.ic_buddy).setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), flags));
        startForeground(1, Build.VERSION.SDK_INT >= 16 ? b.build() : b.getNotification());
        server = new EventServer(AppState.get(this));
        server.start();
    }
    @Override public int onStartCommand(Intent intent, int flags, int startId) { return START_STICKY; }
    @Override public IBinder onBind(Intent intent) { return null; }
    @Override public void onDestroy() {
        if (server != null) server.close();
        super.onDestroy();
    }
}

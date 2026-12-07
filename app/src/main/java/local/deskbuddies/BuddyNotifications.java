package local.deskbuddies;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

/** User-configurable alerts. Repeated updates within the same state do not alert again. */
public final class BuddyNotifications {
    private BuddyNotifications() { }
    public static int mode(Context c, String state) {
        android.content.SharedPreferences p = c.getSharedPreferences("notifications", 0);
        return p.getInt("mode_" + state, p.getInt("mode", 3));
    }
    public static void setMode(Context c, String state, int mode) {
        c.getSharedPreferences("notifications", 0).edit().putInt("mode_" + state, mode).apply();
    }

    public static void show(Context c, AgentStore.Agent agent) {
        if (!"waiting".equals(agent.state) && !"done".equals(agent.state) && !"error".equals(agent.state)) return;
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        int mode = mode(c, agent.state);
        NotificationManager manager = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        boolean sound = mode == 1 || mode == 3, vibrate = mode == 2 || mode == 3;
        String channelId = "buddy_alert_" + agent.state + "_" + mode;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(channelId, "伙伴提醒 · " + MainActivity.stateLabel(agent.state) + " · " + new String[]{"静音", "声音", "震动", "声音与震动"}[mode], NotificationManager.IMPORTANCE_DEFAULT);
            channel.enableVibration(vibrate);
            if (vibrate) channel.setVibrationPattern(new long[]{0, 180, 100, 180});
            Uri uri = sound ? Settings.System.DEFAULT_NOTIFICATION_URI : null;
            channel.setSound(uri, sound ? new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build() : null);
            manager.createNotificationChannel(channel);
        }
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, channelId) : new Notification.Builder(c);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        String title = AppState.get(c).environmentName(agent) + " · " + agent.name + " · "
            + MainActivity.stateLabel(agent.state);
        String detail = agent.message.isEmpty() ? agent.task : agent.message;
        builder.setSmallIcon(R.drawable.ic_buddy).setContentTitle(title).setContentText(detail)
            .setAutoCancel(true).setOnlyAlertOnce(false)
            .setContentIntent(PendingIntent.getActivity(c, 1, new Intent(c, MainActivity.class), flags));
        if (Build.VERSION.SDK_INT < 26) {
            int defaults = (sound ? Notification.DEFAULT_SOUND : 0) | (vibrate ? Notification.DEFAULT_VIBRATE : 0);
            builder.setDefaults(defaults);
        }
        Notification notification = Build.VERSION.SDK_INT >= 16 ? builder.build() : builder.getNotification();
        try { manager.notify(100 + (agent.id.hashCode() & 0x3fffffff), notification); }
        catch (SecurityException ignored) { /* Permission may be revoked between check and notify. */ }
    }
}

package com.holdingciler.app;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Bildirim kanalı oluşturma, izin kontrolü ve bildirim gösterme işlerini tek yerde toplar.
 * Hem JS köprüsü (uygulama açıkken) hem de FCM servisi (uygulama kapalıyken) bunu kullanır.
 */
public final class NotificationHelper {

    public static final String CHANNEL_ID = "holdingciler_messages";
    public static final String EXTRA_CHAT_ID = "chatId";

    private static final AtomicInteger SEQ = new AtomicInteger(100);

    private NotificationHelper() { }

    public static void createChannel(Context ctx) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID, "Sohbet Mesajları", NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("Yeni mesaj ve grup bildirimleri");
        ch.enableVibration(true);
        ch.setLockscreenVisibility(android.app.Notification.VISIBILITY_PRIVATE);
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        if (nm != null) nm.createNotificationChannel(ch);
    }

    public static boolean hasPermission(Context ctx) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true;
        return ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static void show(Context ctx, String title, String body, String chatId) {
        if (!hasPermission(ctx)) return;
        try {
            // Servis arka planda doğabilir; kanal garanti olsun.
            createChannel(ctx);

            Intent open = new Intent(ctx, MainActivity.class);
            open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            if (chatId != null) open.putExtra(EXTRA_CHAT_ID, chatId);

            int requestCode = chatId != null ? chatId.hashCode() : 0;
            PendingIntent pi = PendingIntent.getActivity(
                    ctx, requestCode, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

            int smallIcon = ctx.getApplicationInfo().icon != 0
                    ? ctx.getApplicationInfo().icon
                    : android.R.drawable.ic_dialog_email;

            String t = title != null && !title.isEmpty() ? title : "Sohbet Odası";
            String b = body != null ? body : "Yeni mesaj";

            NotificationCompat.Builder nb = new NotificationCompat.Builder(ctx, CHANNEL_ID)
                    .setSmallIcon(smallIcon)
                    .setContentTitle(t)
                    .setContentText(b)
                    .setStyle(new NotificationCompat.BigTextStyle().bigText(b))
                    .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setDefaults(NotificationCompat.DEFAULT_ALL)
                    .setAutoCancel(true)
                    .setContentIntent(pi);

            NotificationManagerCompat.from(ctx).notify(SEQ.incrementAndGet(), nb.build());
        } catch (Exception ignored) { }
    }
}

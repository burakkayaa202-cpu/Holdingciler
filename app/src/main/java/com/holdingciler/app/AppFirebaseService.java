package com.holdingciler.app;

import android.content.Context;

import androidx.annotation.NonNull;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

import java.util.Map;

/**
 * Uygulama kapalıyken / arka plandayken gelen push mesajlarını bildirime çevirir.
 *
 * Sunucu "data-only" mesaj göndermeli (notification alanı OLMAMALI),
 * aksi halde uygulama arka plandayken bu metod çağrılmaz.
 */
public class AppFirebaseService extends FirebaseMessagingService {

    public static final String PREFS = "push";
    public static final String KEY_TOKEN = "fcm_token";

    @Override
    public void onMessageReceived(@NonNull RemoteMessage message) {
        // Uygulama ekrandaysa JS tarafı zaten kendi bildirimini/arayüzünü yönetiyor.
        if (MainActivity.isForeground) return;

        Map<String, String> d = message.getData();
        String title = d.get("title");
        String body = d.get("body");
        String chatId = d.get("chatId");

        // Yedek: sunucu yine de notification alanı gönderdiyse onu kullan.
        if (message.getNotification() != null) {
            if (title == null) title = message.getNotification().getTitle();
            if (body == null) body = message.getNotification().getBody();
        }

        NotificationHelper.show(this, title, body, chatId);
    }

    @Override
    public void onNewToken(@NonNull String token) {
        getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_TOKEN, token).apply();
        // Token'ı sunucuya göndermek için uygulama bir sonraki açılışta
        // NativeApp.getFcmToken() ile alıp kaydeder.
    }
}

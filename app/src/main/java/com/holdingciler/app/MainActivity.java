package com.holdingciler.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.webkit.WebViewAssetLoader;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

public class MainActivity extends AppCompatActivity {

    private static final String HOST = "appassets.androidplatform.net";
    private static final String START_URL = "https://" + HOST + "/assets/index.html";
    private static final String NOTIF_CHANNEL_ID = "holdingciler_messages";
    private static final String EXTRA_CHAT_ID = "chatId";

    private WebView webView;
    private PermissionRequest pendingWebRequest;
    private ValueCallback<Uri[]> filePathCallback;
    private String pendingChatId;
    private boolean pageLoaded = false;
    private final AtomicInteger notifSeq = new AtomicInteger(100);

    private ActivityResultLauncher<String[]> permLauncher;
    private ActivityResultLauncher<Intent> fileLauncher;
    private ActivityResultLauncher<String> contactsLauncher;
    private ActivityResultLauncher<String> notifLauncher;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        createNotificationChannel();

        webView = new WebView(this);
        webView.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(webView);

        registerLaunchers();
        setupWebView();
        setupBackHandling();

        pendingChatId = intent_chatId(getIntent());

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState);
        } else {
            webView.loadUrl(START_URL);
        }
    }

    // ---------------------------------------------------------------- setup

    private void registerLaunchers() {
        permLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                result -> {
                    PermissionRequest req = pendingWebRequest;
                    pendingWebRequest = null;
                    if (req == null) return;
                    // Sadece kullanıcı tüm izinleri verdiyse izin ver, aksi halde reddet.
                    if (!result.containsValue(false)) {
                        req.grant(req.getResources());
                    } else {
                        req.deny();
                    }
                });

        fileLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (filePathCallback == null) return;
                    filePathCallback.onReceiveValue(
                            WebChromeClient.FileChooserParams.parseResult(
                                    result.getResultCode(), result.getData()));
                    filePathCallback = null;
                });

        contactsLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> runJs("window.__contactsPerm&&window.__contactsPerm(" + granted + ")"));

        notifLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> runJs("window.__notifPerm&&window.__notifPerm(" + granted + ")"));
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private void setupWebView() {
        final WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
                .setDomain(HOST)
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setGeolocationEnabled(false);

        webView.addJavascriptInterface(new Bridge(), "NativeApp");

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return loader.shouldInterceptRequest(r.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (HOST.equals(u.getHost())) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, u));
                } catch (Exception ignored) { }
                return true;
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                pageLoaded = true;
                dispatchPendingChat();
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                runOnUiThread(() -> handleWebPermission(request));
            }

            @Override
            public void onPermissionRequestCanceled(PermissionRequest request) {
                if (pendingWebRequest == request) pendingWebRequest = null;
            }

            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb,
                                             FileChooserParams params) {
                if (filePathCallback != null) filePathCallback.onReceiveValue(null);
                filePathCallback = cb;
                try {
                    fileLauncher.launch(params.createIntent());
                } catch (Exception e) {
                    filePathCallback = null;
                    return false;
                }
                return true;
            }
        });
    }

    private void setupBackHandling() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                webView.evaluateJavascript(
                        "(window.__back&&window.__back())?true:false",
                        value -> {
                            if ("true".equals(value)) return;
                            if (webView.canGoBack()) {
                                webView.goBack();
                            } else {
                                setEnabled(false);
                                getOnBackPressedDispatcher().onBackPressed();
                            }
                        });
            }
        });
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationChannel ch = new NotificationChannel(
                NOTIF_CHANNEL_ID,
                "Sohbet Mesajları",
                NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("Yeni mesaj ve grup bildirimleri");
        ch.enableVibration(true);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) nm.createNotificationChannel(ch);
    }

    // ------------------------------------------------------------- helpers

    private void runJs(String js) {
        if (webView != null) webView.evaluateJavascript(js, null);
    }

    private static String intent_chatId(Intent intent) {
        return intent != null ? intent.getStringExtra(EXTRA_CHAT_ID) : null;
    }

    private boolean hasNotificationPermission() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || ContextCompat.checkSelfPermission(this,
                Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    /** Bildirime tıklanınca ilgili sohbeti web tarafına bildirir. */
    private void dispatchPendingChat() {
        if (!pageLoaded || pendingChatId == null) return;
        String id = pendingChatId;
        pendingChatId = null;
        runJs("window.__openChat&&window.__openChat(" + JSONObject.quote(id) + ")");
    }

    private void handleWebPermission(PermissionRequest request) {
        // Sadece kendi içeriğimizden gelen izin isteklerine izin ver.
        if (request.getOrigin() == null || !HOST.equals(request.getOrigin().getHost())) {
            request.deny();
            return;
        }

        List<String> needed = new ArrayList<>();
        for (String r : request.getResources()) {
            if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(r)) {
                addIfMissing(needed, Manifest.permission.CAMERA);
            } else if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r)) {
                addIfMissing(needed, Manifest.permission.RECORD_AUDIO);
            }
        }

        if (needed.isEmpty()) {
            request.grant(request.getResources());
        } else {
            if (pendingWebRequest != null) pendingWebRequest.deny();
            pendingWebRequest = request;
            permLauncher.launch(needed.toArray(new String[0]));
        }
    }

    private void addIfMissing(List<String> list, String perm) {
        if (ContextCompat.checkSelfPermission(this, perm) != PackageManager.PERMISSION_GRANTED) {
            list.add(perm);
        }
    }

    // -------------------------------------------------------------- bridge

    private class Bridge {

        @JavascriptInterface
        public boolean hasNotificationPermission() {
            return MainActivity.this.hasNotificationPermission();
        }

        @JavascriptInterface
        public void requestNotificationPerm() {
            if (hasNotificationPermission()) return;
            runOnUiThread(() -> notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS));
        }

        @JavascriptInterface
        public void openNotificationSettings() {
            runOnUiThread(() -> {
                try {
                    Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                    intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
                    startActivity(intent);
                } catch (Exception ignored) { }
            });
        }

        @JavascriptInterface
        public void notify(String title, String body, String chatId) {
            if (!hasNotificationPermission()) return;
            try {
                Intent openIntent = new Intent(MainActivity.this, MainActivity.class);
                openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                if (chatId != null) openIntent.putExtra(EXTRA_CHAT_ID, chatId);

                // Her sohbet için ayrı requestCode: extra'lar birbirini ezmesin.
                int requestCode = chatId != null ? chatId.hashCode() : 0;
                PendingIntent pi = PendingIntent.getActivity(
                        MainActivity.this,
                        requestCode,
                        openIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

                int smallIcon = getApplicationInfo().icon != 0
                        ? getApplicationInfo().icon
                        : android.R.drawable.ic_dialog_email;

                String safeTitle = title != null && !title.isEmpty() ? title : "Sohbet Odası";
                String safeBody = body != null ? body : "Yeni mesaj";

                NotificationCompat.Builder b = new NotificationCompat.Builder(
                        MainActivity.this, NOTIF_CHANNEL_ID)
                        .setSmallIcon(smallIcon)
                        .setContentTitle(safeTitle)
                        .setContentText(safeBody)
                        .setStyle(new NotificationCompat.BigTextStyle().bigText(safeBody))
                        .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setAutoCancel(true)
                        .setContentIntent(pi);

                NotificationManagerCompat.from(MainActivity.this)
                        .notify(notifSeq.incrementAndGet(), b.build());
            } catch (Exception ignored) { }
        }

        @JavascriptInterface
        public boolean hasContactsPermission() {
            return ContextCompat.checkSelfPermission(MainActivity.this,
                    Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED;
        }

        @JavascriptInterface
        public void requestContacts() {
            runOnUiThread(() -> contactsLauncher.launch(Manifest.permission.READ_CONTACTS));
        }

        @JavascriptInterface
        public String getContacts() {
            JSONArray arr = new JSONArray();
            if (!hasContactsPermission()) return arr.toString();

            String[] proj = {
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
            };
            Set<String> seen = new HashSet<>();

            try (Cursor c = getContentResolver().query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI, proj, null, null,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE LOCALIZED ASC")) {
                if (c != null) {
                    while (c.moveToNext()) {
                        String name = c.getString(0);
                        String phone = c.getString(1);
                        if (phone == null || phone.isEmpty()) continue;
                        // Aynı numarayı (boşluk/tire farkıyla) tekrar ekleme.
                        String key = phone.replaceAll("[^0-9+]", "");
                        if (!seen.add(key)) continue;

                        JSONObject o = new JSONObject();
                        o.put("n", name != null ? name : phone);
                        o.put("p", phone);
                        arr.put(o);
                    }
                }
            } catch (Exception ignored) { }
            return arr.toString();
        }

        @JavascriptInterface
        public void share(String text) {
            runOnUiThread(() -> {
                try {
                    Intent i = new Intent(Intent.ACTION_SEND);
                    i.setType("text/plain");
                    i.putExtra(Intent.EXTRA_TEXT, text);
                    startActivity(Intent.createChooser(i, null));
                } catch (Exception ignored) { }
            });
        }

        @JavascriptInterface
        public void sms(String number, String text) {
            if (number == null) return;
            runOnUiThread(() -> {
                try {
                    Intent i = new Intent(Intent.ACTION_SENDTO,
                            Uri.parse("smsto:" + Uri.encode(number)));
                    i.putExtra("sms_body", text);
                    startActivity(i);
                } catch (Exception ignored) { }
            });
        }
    }

    // ----------------------------------------------------------- lifecycle

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        pendingChatId = intent_chatId(intent);
        dispatchPendingChat();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) webView.onResume();
    }

    @Override
    protected void onPause() {
        if (webView != null) webView.onPause();
        super.onPause();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        webView.saveState(out);
    }

    @Override
    protected void onDestroy() {
        if (filePathCallback != null) {
            filePathCallback.onReceiveValue(null);
            filePathCallback = null;
        }
        if (pendingWebRequest != null) {
            pendingWebRequest.deny();
            pendingWebRequest = null;
        }
        if (webView != null) {
            webView.stopLoading();
            webView.removeJavascriptInterface("NativeApp");
            ViewGroup parent = (ViewGroup) webView.getParent();
            if (parent != null) parent.removeView(webView);
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}

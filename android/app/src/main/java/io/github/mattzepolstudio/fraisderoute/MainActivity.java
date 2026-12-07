package io.github.mattzepolstudio.fraisderoute;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipboardManager;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.core.content.FileProvider;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.io.FileOutputStream;
import java.io.OutputStream;

public class MainActivity extends Activity {

    static final String HOST = "mattzepolstudio.github.io";
    static final String URL = "https://" + HOST + "/frais-de-route/";
    private static final int REQ_FILE = 1;
    private static final int REQ_NOTIF = 2;

    private WebView web;
    private TextView loading;

    /** Si l'appli a planté au lancement précédent, affiche l'erreur (copiable) pour la transmettre. */
    private void showLastCrash() {
        File f = new File(getFilesDir(), App.CRASH_FILE);
        if (!f.exists()) return;
        String txt;
        try { txt = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); } catch (Exception e) { txt = e.toString(); }
        f.delete();
        final String report = txt;
        new AlertDialog.Builder(this)
                .setTitle("L'appli a rencontré une erreur")
                .setMessage("Touchez « Copier » et envoyez le texte au développeur.\n\n" + report)
                .setPositiveButton("Copier", (d, w) -> {
                    ClipboardManager cm = getSystemService(ClipboardManager.class);
                    if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Erreur Frais de route", report));
                    Toast.makeText(this, "Erreur copiée", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Fermer", null)
                .show();
    }
    private ValueCallback<Uri[]> fileCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0B1220);
        loading = new TextView(this);
        loading.setText("Chargement de Frais de route…");
        loading.setTextColor(0xFF9DB8E0);
        loading.setTextSize(18);
        loading.setGravity(Gravity.CENTER);
        try {
            web = new WebView(this);
        } catch (Exception e) {
            loading.setText("Impossible de démarrer : le composant « Android System WebView » est absent ou désactivé.\n\n"
                    + "Ouvrez le Play Store, cherchez « Android System WebView » et mettez-le à jour / activez-le.\n\n" + e);
            loading.setPadding(48, 48, 48, 48);
            root.addView(loading);
            setContentView(root);
            return;
        }
        web.setBackgroundColor(0xFF0B1220);
        root.addView(web);
        root.addView(loading);
        setContentView(root);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setCacheMode(isOnline() ? WebSettings.LOAD_DEFAULT : WebSettings.LOAD_CACHE_ELSE_NETWORK);

        web.addJavascriptInterface(new Bridge(), "AndroidApp");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                if (HOST.equals(u.getHost())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                loading.setVisibility(View.GONE);
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError err) {
                if (req.isForMainFrame()) {
                    view.loadDataWithBaseURL(null, OFFLINE_PAGE, "text/html", "utf-8", null);
                }
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = cb;
                try {
                    startActivityForResult(params.createIntent(), REQ_FILE);
                } catch (Exception e) {
                    fileCallback = null;
                    return false;
                }
                return true;
            }
        });

        if (savedInstanceState != null) web.restoreState(savedInstanceState);
        else web.loadUrl(URL + monthHash(getIntent()));

        try { ReminderReceiver.schedule(this); } catch (Exception ignored) { }

        try {
            if (Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
            }
        } catch (Exception ignored) { }

        showLastCrash();
    }

    /** Ouverture depuis une notification : affiche directement le tableau du mois concerné. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String m = intent.getStringExtra("month");
        if (web != null && m != null && m.matches("\\d{4}-\\d{2}")) {
            int y = Integer.parseInt(m.substring(0, 4)), mo = Integer.parseInt(m.substring(5, 7));
            web.evaluateJavascript("window.fraisOpenMonth && window.fraisOpenMonth(" + y + "," + mo + ")", null);
        }
    }

    private static String monthHash(Intent intent) {
        String m = intent == null ? null : intent.getStringExtra("month");
        return (m != null && m.matches("\\d{4}-\\d{2}")) ? "#mois-" + m : "";
    }

    private boolean isOnline() {
        try {
            ConnectivityManager cm = getSystemService(ConnectivityManager.class);
            if (cm == null) return true;
            NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            return nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Exception e) {
            return true;
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_FILE && fileCallback != null) {
            fileCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data));
            fileCallback = null;
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (web != null) web.saveState(out);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
    }

    @Override
    protected void onPause() {
        if (web != null) web.onPause();
        super.onPause();
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    /** Fonctions appelées depuis la page web (window.AndroidApp). */
    private class Bridge {

        /** Enregistre un fichier : les images dans la Galerie, le reste dans Téléchargements. */
        @JavascriptInterface
        public String saveFile(String b64, String name, String mime) {
            try {
                byte[] data = Base64.decode(b64, Base64.DEFAULT);
                boolean image = mime != null && mime.startsWith("image/");
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                Uri collection;
                String where;
                if (image) {
                    v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Frais de route");
                    collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
                    where = "la Galerie (album Frais de route)";
                } else {
                    v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                    collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
                    where = "Téléchargements";
                }
                ContentResolver cr = getContentResolver();
                Uri uri = cr.insert(collection, v);
                if (uri == null) return "";
                try (OutputStream os = cr.openOutputStream(uri)) {
                    if (os == null) return "";
                    os.write(data);
                }
                return where;
            } catch (Exception e) {
                return "";
            }
        }

        /** Ouvre l'envoi par mail (adresse de la compta, objet et pièce jointe pré-remplis). */
        @JavascriptInterface
        public boolean shareFile(String b64, String name, String mime, String email, String subject, String text) {
            try {
                File dir = new File(getCacheDir(), "partage");
                if (!dir.exists() && !dir.mkdirs()) return false;
                File f = new File(dir, name);
                try (FileOutputStream os = new FileOutputStream(f)) {
                    os.write(Base64.decode(b64, Base64.DEFAULT));
                }
                Uri uri = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".files", f);
                Intent send = new Intent(Intent.ACTION_SEND);
                send.setType(mime);
                send.putExtra(Intent.EXTRA_STREAM, uri);
                send.setClipData(ClipData.newRawUri(name, uri));
                if (email != null && !email.trim().isEmpty()) send.putExtra(Intent.EXTRA_EMAIL, new String[]{email.trim()});
                send.putExtra(Intent.EXTRA_SUBJECT, subject);
                send.putExtra(Intent.EXTRA_TEXT, text);
                send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                Intent chooser = Intent.createChooser(send, "Envoyer le tableau à la compta");
                chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                runOnUiThread(() -> startActivity(chooser));
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        /** Reçoit l'état des mois (saisis / envoyés) pour les rappels de fin de mois. */
        @JavascriptInterface
        public void syncState(String json) {
            getSharedPreferences(ReminderReceiver.PREFS, MODE_PRIVATE).edit().putString("state", json).apply();
        }
    }

    private static final String OFFLINE_PAGE =
            "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'></head>"
            + "<body style='background:#0b1220;color:#e8eefb;font-family:sans-serif;text-align:center;padding:60px 24px'>"
            + "<div style='font-size:48px'>📶</div><h2>Pas de connexion</h2>"
            + "<p style='color:#8a9bbd'>Le premier lancement de l'appli a besoin d'internet. Ensuite, elle fonctionne aussi hors connexion.</p>"
            + "<button onclick=\"location.href='" + URL + "'\" style='margin-top:20px;padding:14px 28px;border:0;border-radius:12px;"
            + "background:#9db8e0;color:#0b1220;font-size:16px;font-weight:bold'>Réessayer</button></body></html>";
}

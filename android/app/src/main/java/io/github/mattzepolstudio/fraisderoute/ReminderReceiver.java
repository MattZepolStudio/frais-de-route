package io.github.mattzepolstudio.fraisderoute;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import org.json.JSONObject;

import java.util.Calendar;
import java.util.Locale;

/** Rappel quotidien à 18 h : dernier jour du mois, ou mois précédent pas encore envoyé. */
public class ReminderReceiver extends BroadcastReceiver {

    static final String PREFS = "frais";
    private static final String CHANNEL = "rappels";
    private static final String[] MOIS = {"janvier", "février", "mars", "avril", "mai", "juin", "juillet",
            "août", "septembre", "octobre", "novembre", "décembre"};

    static void schedule(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (am == null) return;
        PendingIntent pi = PendingIntent.getBroadcast(c, 0, new Intent(c, ReminderReceiver.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 18);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        if (cal.getTimeInMillis() <= System.currentTimeMillis()) cal.add(Calendar.DAY_OF_MONTH, 1);
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(), AlarmManager.INTERVAL_DAY, pi);
    }

    @Override
    public void onReceive(Context ctx, Intent intent) {
        JSONObject months;
        try {
            String json = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("state", "{}");
            months = new JSONObject(json).optJSONObject("months");
        } catch (Exception e) {
            months = null;
        }
        if (months == null) months = new JSONObject();

        Calendar now = Calendar.getInstance();
        int y = now.get(Calendar.YEAR), m = now.get(Calendar.MONTH), d = now.get(Calendar.DAY_OF_MONTH);
        int last = now.getActualMaximum(Calendar.DAY_OF_MONTH);
        int py = m == 0 ? y - 1 : y, pm = m == 0 ? 11 : m - 1;
        String cur = key(y, m), prev = key(py, pm);

        JSONObject p = months.optJSONObject(prev);
        if (p != null && p.optBoolean("data") && !p.optBoolean("sent") && d <= 10) {
            notify(ctx, prev, "Tableau de " + MOIS[pm] + " pas encore envoyé",
                    "Touchez pour l'envoyer à la compta.");
            return;
        }
        JSONObject c = months.optJSONObject(cur);
        if (d == last && (c == null || !c.optBoolean("sent"))) {
            notify(ctx, cur, "Fin du mois : tableau de " + MOIS[m],
                    "Pensez à envoyer vos frais de route à la compta.");
        }
    }

    private static String key(int y, int m) {
        return String.format(Locale.US, "%04d-%02d", y, m + 1);
    }

    private static void notify(Context ctx, String month, String title, String text) {
        if (Build.VERSION.SDK_INT >= 33
                && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        if (nm == null) return;
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Rappels d'envoi",
                NotificationManager.IMPORTANCE_DEFAULT));
        Intent open = new Intent(ctx, MainActivity.class)
                .putExtra("month", month)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(ctx, 1, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_notif)
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build();
        nm.notify(1, n);
    }
}

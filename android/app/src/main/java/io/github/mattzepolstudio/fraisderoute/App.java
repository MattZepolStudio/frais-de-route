package io.github.mattzepolstudio.fraisderoute;

import android.app.Application;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.StringWriter;

/** Enregistre l'erreur en cas de plantage pour l'afficher au lancement suivant. */
public class App extends Application {
    static final String CRASH_FILE = "dernier_plantage.txt";

    @Override
    public void onCreate() {
        super.onCreate();
        final Thread.UncaughtExceptionHandler def = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                StringWriter sw = new StringWriter();
                e.printStackTrace(new PrintWriter(sw));
                try (FileWriter w = new FileWriter(new File(getFilesDir(), CRASH_FILE))) {
                    w.write("Android " + android.os.Build.VERSION.RELEASE + " (API " + android.os.Build.VERSION.SDK_INT + ") - "
                            + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + "\n\n" + sw);
                }
            } catch (Exception ignored) { }
            if (def != null) def.uncaughtException(t, e);
        });
    }
}

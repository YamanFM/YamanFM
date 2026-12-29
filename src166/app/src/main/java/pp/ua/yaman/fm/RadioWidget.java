package pp.ua.yaman.fm;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** Home-screen widgets: 4x1 and 2x2 (play/pause, next, previous). */
public class RadioWidget extends AppWidgetProvider {
    public static class Small extends RadioWidget {}

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { refresh(c); }

    static PendingIntent act(Context c, int code, String a) {
        return PendingIntent.getForegroundService(c, 100 + code, new Intent(c, PlayerService.class).setAction(a), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void refresh(Context c) {
        try {
            Context app = c.getApplicationContext(); MainActivity.initLang(app);
            AppWidgetManager m = AppWidgetManager.getInstance(app);
            String last = app.getSharedPreferences("yfm", Context.MODE_PRIVATE).getString("last_name", "");
            String st = PlayerService.state;
            String name = !PlayerService.curName.isEmpty() && !st.equals("idle") ? PlayerService.curName : last.isEmpty() ? MainActivity.T("راديو يمان", "Yaman FM") : last;
            String txt = st.equals("playing") ? MainActivity.T("يعمل الآن", "Playing now")
                : st.equals("loading") ? (PlayerService.detail.isEmpty() ? MainActivity.T("جاري الاتصال...", "Connecting...") : PlayerService.detail)
                : st.equals("paused") ? MainActivity.T("متوقف مؤقتاً", "Paused")
                : st.equals("error") ? MainActivity.T("تعذر التشغيل، جرّب التالية", "Couldn't play, try next")
                : MainActivity.T("اضغط ▶ للتشغيل", "Tap ▶ to play");
            boolean on = st.equals("playing") || st.equals("loading");
            PendingIntent open = PendingIntent.getActivity(app, 99, new Intent(app, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
            Class<?>[] cls = {RadioWidget.class, Small.class}; int[] lay = {R.layout.widget_4x1, R.layout.widget_2x2};
            for (int i = 0; i < 2; i++) {
                int[] ids = m.getAppWidgetIds(new ComponentName(app, cls[i])); if (ids.length == 0) continue;
                RemoteViews v = new RemoteViews(app.getPackageName(), lay[i]);
                v.setTextViewText(R.id.w_name, name); v.setTextViewText(R.id.w_state, txt);
                v.setImageViewResource(R.id.w_play, on ? R.drawable.w_pause : R.drawable.w_play);
                v.setOnClickPendingIntent(R.id.w_root, open); v.setOnClickPendingIntent(R.id.w_logo, open);
                v.setOnClickPendingIntent(R.id.w_play, act(app, 1, "w_toggle")); v.setOnClickPendingIntent(R.id.w_next, act(app, 2, "w_next")); v.setOnClickPendingIntent(R.id.w_prev, act(app, 3, "w_prev"));
                m.updateAppWidget(ids, v);
            }
        } catch (Exception ignored) {}
    }
}

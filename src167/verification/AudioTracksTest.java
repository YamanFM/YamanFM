package pp.ua.yaman.fm;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.TrackGroup;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.exoplayer.ExoPlayer;
import java.io.FileOutputStream;
import java.lang.reflect.Proxy;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "ar-w360dp-h640dp-mdpi")
public class AudioTracksTest {
    private static final String PREF = "audio_track_language";
    private static Format audio(String lang) {
        return new Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AAC).setLanguage(lang).build();
    }
    private static Tracks.Group group(String id, Format f, boolean supported) {
        return new Tracks.Group(new TrackGroup(id, f), false,
            new int[]{supported ? C.FORMAT_HANDLED : C.FORMAT_UNSUPPORTED_TYPE}, new boolean[]{false});
    }
    private static Tracks tracks(Tracks.Group... groups) { return new Tracks(List.of(groups)); }

    @Test public void groupsAreFilteredAndLanguageTagsNormalized() {
        Tracks.Group ar = group("a", audio("ara"), true);
        Tracks.Group en = group("b", audio("en-US"), true);
        Tracks.Group rejected = group("c", audio("fr"), false);
        Tracks.Group video = group("d", new Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H264).build(), true);
        assertEquals(2, AudioTracks.choices(tracks(ar, en, rejected, video)).size());
        assertEquals("ar", AudioTracks.choices(tracks(ar)).get(0).language);
        assertEquals("en", AudioTracks.choices(tracks(en)).get(0).language);
        assertEquals("ar", AudioTracks.languageOf("ar_YE"));
        assertEquals("", AudioTracks.languageOf("und"));
        TrackGroup bitrateVariants = new TrackGroup("e", audio("ar").buildUpon().setAverageBitrate(64000).build(), audio("ar").buildUpon().setAverageBitrate(96000).build());
        Tracks.Group adaptive = new Tracks.Group(bitrateVariants, true, new int[]{C.FORMAT_HANDLED, C.FORMAT_HANDLED}, new boolean[]{true, true});
        assertEquals(1, AudioTracks.choices(tracks(adaptive)).size());
        assertEquals(2, AudioTracks.choices(tracks(group("f", audio(null), true), group("g", audio(null), true))).size());
    }

    @Test public void media3SelectsArabicEvenWhenEnglishIsMarkedDefault() throws Exception {
        var app = RuntimeEnvironment.getApplication();
        var selector = AudioTracks.newSelector(app);
        var bandwidth = new androidx.media3.exoplayer.upstream.DefaultBandwidthMeter.Builder(app).build();
        selector.init(() -> {}, bandwidth);
        var renderer = new androidx.media3.exoplayer.RendererCapabilities() {
            public String getName() { return "fixture-audio"; }
            public int getTrackType() { return C.TRACK_TYPE_AUDIO; }
            public int supportsFormat(Format f) { return androidx.media3.exoplayer.RendererCapabilities.create(C.FORMAT_HANDLED); }
            public int supportsMixedMimeTypeAdaptation() { return ADAPTIVE_NOT_SUPPORTED; }
        };
        var enDefault = audio("en").buildUpon().setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build();
        var en = new TrackGroup("e", enDefault);
        var ar = new TrackGroup("a", audio("ar-SA"));
        var caps = new androidx.media3.exoplayer.RendererCapabilities[]{renderer};
        var period = new androidx.media3.exoplayer.source.MediaSource.MediaPeriodId("p");
        var timeline = androidx.media3.common.Timeline.EMPTY;
        var two = new androidx.media3.exoplayer.source.TrackGroupArray(en, ar);
        var single = new androidx.media3.exoplayer.source.TrackGroupArray(en);
        assertEquals(ar, selector.selectTracks(caps, two, period, timeline).selections[0].getTrackGroup());
        assertEquals(en, selector.selectTracks(caps, single, period, timeline).selections[0].getTrackGroup());
        selector.setParameters(selector.buildUponParameters().setOverrideForType(new TrackSelectionOverride(en, 0)));
        assertEquals(en, selector.selectTracks(caps, two, period, timeline).selections[0].getTrackGroup());
        selector.release();
    }

    @Test public void manualAudioChoicePersistsMatchesNewGroupAndClearsOnAutomatic() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).get();
        SharedPreferences prefs = RuntimeEnvironment.getApplication().getSharedPreferences("yfm", 0);
        prefs.edit().clear().commit();
        var selector = AudioTracks.newSelector(RuntimeEnvironment.getApplication());
        assertEquals(List.of("ar"), selector.getParameters().preferredAudioLanguages);
        Fake f = new Fake(selector.getParameters().buildUpon().setMaxVideoSize(1280, 720).build());
        AudioTracks ctrl = new AudioTracks(RuntimeEnvironment.getApplication(), f.player);
        Tracks.Group ar1 = group("a1", audio("ar"), true), en1 = group("b1", audio("en-US"), true);
        f.tracks = tracks(ar1, en1);
        ctrl.onTracksChanged(f.tracks);
        assertTrue(ctrl.hasChoices());
        assertTrue(f.parameters.overrides.isEmpty());
        ctrl.show(activity, false, () -> {});
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertEquals("عربي", dialog.getListView().getAdapter().getItem(1).toString());
        assertEquals("English", dialog.getListView().getAdapter().getItem(2).toString());
        dialog.getListView().performItemClick(null, 2, 2);
        assertEquals("en", prefs.getString(PREF, ""));
        assertEquals(new TrackSelectionOverride(en1.getMediaTrackGroup(), 0), f.parameters.overrides.get(en1.getMediaTrackGroup()));
        assertEquals(720, f.parameters.maxVideoHeight);
        ctrl.reset();
        assertTrue(f.parameters.overrides.isEmpty());
        Tracks.Group ar2 = group("a2", audio("ar-MA"), true), en2 = group("b2", audio("eng"), true);
        f.tracks = tracks(en2, ar2);
        ctrl.onTracksChanged(f.tracks);
        assertEquals(new TrackSelectionOverride(en2.getMediaTrackGroup(), 0), f.parameters.overrides.get(en2.getMediaTrackGroup()));
        f.tracks = tracks(ar2);
        ctrl.onTracksChanged(f.tracks);
        assertFalse(ctrl.hasChoices());
        assertTrue(f.parameters.overrides.isEmpty());
        assertEquals("en", prefs.getString(PREF, ""));
        f.tracks = tracks(ar2, group("c", audio("fr"), true));
        ctrl.onTracksChanged(f.tracks);
        assertTrue(f.parameters.overrides.isEmpty());
        f.tracks = tracks(en2, ar2);
        ctrl.onTracksChanged(f.tracks);
        ctrl.show(activity, false, () -> {});
        dialog = ShadowAlertDialog.getLatestAlertDialog();
        ctrl.reset();
        dialog.getListView().performItemClick(null, 0, 0);
        assertEquals("en", prefs.getString(PREF, "")); // stale popup ignored after change
        ctrl.onTracksChanged(f.tracks);
        ctrl.show(activity, false, () -> {});
        ShadowAlertDialog.getLatestAlertDialog().getListView().performItemClick(null, 0, 0);
        assertFalse(prefs.contains(PREF));
        assertTrue(f.parameters.overrides.isEmpty());
        selector.release();
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) public void inspectRadioAndTvLayout() throws Exception {
        UiFixture a = Robolectric.buildActivity(UiFixture.class).get();
        a.sp = RuntimeEnvironment.getApplication().getSharedPreferences("yfm", 0);
        MainActivity.EN = false;
        MainActivity.DIR = View.LAYOUT_DIRECTION_RTL;
        a.root = new FrameLayout(a);
        a.root.setBackgroundColor(MainActivity.BG);
        a.root.setLayoutDirection(MainActivity.DIR);
        a.panes[0] = new LinearLayout(a);
        a.panes[0].setOrientation(LinearLayout.VERTICAL);
        a.scrolls[0] = new ScrollView(a);
        a.scrolls[0].addView(a.panes[0]);
        a.root.addView(a.scrolls[0], new FrameLayout.LayoutParams(-1, -1));
        a.buildRadio();
        a.buildTvOverlay();
        a.setContentView(a.root);
        assertEquals(View.GONE, a.radioTrackBtn.getVisibility());
        assertEquals(View.GONE, a.tvTrackBtn.getVisibility());
        Fake f = new Fake(TrackSelectionParameters.DEFAULT);
        f.tracks = tracks(group("a", audio("ar"), true), group("b", audio("en"), true));
        AudioTracks ctrl = new AudioTracks(a, f.player);
        a.rName.setText("بث اختباري");
        a.rState.setText("يعمل الآن");
        a.radioTrackBtn.setVisibility(ctrl.hasChoices() ? View.VISIBLE : View.GONE);
        a.tvTrackBtn.setVisibility(ctrl.hasChoices() ? View.VISIBLE : View.GONE);
        draw(a.root, "radio-audio-preview.png");
        a.tvOverlay.setVisibility(View.VISIBLE);
        a.tvTitle.setText("بث اختباري");
        draw(a.root, "tv-audio-preview.png");
        ctrl.show(a, false, () -> {});
        draw(ShadowAlertDialog.getLatestAlertDialog().getWindow().getDecorView(), "audio-menu-preview.png");
    }

    private static void draw(View view, String name) throws Exception {
        int w = 360, h = 640;
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h,
            name.startsWith("audio-menu") ? View.MeasureSpec.AT_MOST : View.MeasureSpec.EXACTLY));
        h = Math.max(1, view.getMeasuredHeight());
        view.layout(0, 0, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(b));
        try (FileOutputStream out = new FileOutputStream("build/" + name)) { assertTrue(b.compress(Bitmap.CompressFormat.PNG, 100, out)); }
    }

    public static class UiFixture extends MainActivity {
        @Override void loadAud() {}
        @Override void loadWm() {}
    }

    private static final class Fake {
        Tracks tracks = Tracks.EMPTY;
        TrackSelectionParameters parameters;
        MediaItem item = new MediaItem.Builder().setMediaId("fixture").build();
        final ExoPlayer player = (ExoPlayer) Proxy.newProxyInstance(ExoPlayer.class.getClassLoader(), new Class<?>[]{ExoPlayer.class}, (self, method, args) -> {
            switch (method.getName()) {
                case "getCurrentTracks": return tracks;
                case "getTrackSelectionParameters": return parameters;
                case "getCurrentMediaItem": return item;
                case "setTrackSelectionParameters": parameters = (TrackSelectionParameters) args[0]; return null;
                default: throw new AssertionError(method.getName());
            }
        });
        Fake(TrackSelectionParameters parameters) { this.parameters = parameters; }
    }
}

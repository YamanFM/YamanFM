package pp.ua.yaman.fm;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.TrackGroup;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** اختيار للمسار المحلي فقط. نحفظ اللغة، ولا نحفظ رقم المسار لأنه يتغير بين البثوث. */
final class AudioTracks {
    private static final String PREF = "audio_track_language";
    private static final String NO_LANGUAGE = "";

    @OptIn(markerClass = UnstableApi.class)
    static DefaultTrackSelector newSelector(Context context) {
        DefaultTrackSelector selector = new DefaultTrackSelector(context);
        selector.setParameters(selector.buildUponParameters().setPreferredAudioLanguage("ar"));
        return selector;
    }

    @OptIn(markerClass = UnstableApi.class)
    static ExoPlayer.Builder configureSelector(Context context, ExoPlayer.Builder builder) {
        return builder.setTrackSelector(newSelector(context));
    }

    private final SharedPreferences prefs;
    private final ExoPlayer player;
    private Choice manual;
    private long generation;

    AudioTracks(Context context, ExoPlayer player) {
        this.prefs = context.getSharedPreferences("yfm", Context.MODE_PRIVATE);
        this.player = player;
    }

    /** Clear exact track references before reusing the player, even when groups have equal IDs. */
    void reset() {
        generation++;
        manual = null;
        apply(null);
    }

    void onTracksChanged(Tracks tracks) {
        List<Choice> options = choices(tracks);
        if (options.size() < 2) {
            apply(null);
            return;
        }
        if (manual != null) {
            for (Choice c : options) {
                if (c.sameTrack(manual)) {
                    apply(c);
                    return;
                }
            }
            manual = null;
        }
        apply(preferred(options, prefs.getString(PREF, NO_LANGUAGE)));
    }

    boolean hasChoices() { return choices(player.getCurrentTracks()).size() > 1; }

    void show(Context context, boolean english, Runnable updateOtherPlayer) {
        List<Choice> options = choices(player.getCurrentTracks());
        if (options.size() < 2) return;
        MediaItem item = player.getCurrentMediaItem();
        long openedOn = generation;
        String title = english ? "Audio" : "الصوت";
        String[] names = new String[options.size() + 1];
        String preference = prefs.getString(PREF, NO_LANGUAGE);
        Choice automaticMatch = manual != null ? manual : preferred(options, preference);
        int checked = 0;
        names[0] = english ? "Automatic (Arabic preferred)" : "تلقائي (العربية أولاً)";
        for (int i = 0; i < options.size(); i++) {
            Choice option = options.get(i);
            String label = option.displayLanguage(english);
            int total = 0, rank = 0;
            for (int j = 0; j < options.size(); j++) {
                if (!label.equals(options.get(j).displayLanguage(english))) continue;
                total++;
                if (j <= i) rank++;
            }
            names[i + 1] = total > 1 ? label + " (" + rank + ")" : label;
            if (option.sameTrack(automaticMatch)) checked = i + 1;
        }
        new AlertDialog.Builder(context).setTitle(title)
            .setSingleChoiceItems(names, checked, (dialog, index) -> {
                dialog.dismiss();
                if (openedOn != generation || item != player.getCurrentMediaItem()) return;
                List<Choice> current = choices(player.getCurrentTracks());
                if (current.size() < 2) return;
                if (index == 0) {
                    manual = null;
                    prefs.edit().remove(PREF).apply();
                } else {
                    Choice selected = options.get(index - 1);
                    Choice resolved = null;
                    for (Choice option : current) if (option.sameTrack(selected)) { resolved = option; break; }
                    if (resolved == null) return;
                    manual = resolved;
                    SharedPreferences.Editor edit = prefs.edit();
                    if (manual.language.isEmpty()) edit.remove(PREF);
                    else edit.putString(PREF, manual.language);
                    edit.apply();
                }
                apply(manual);
                updateOtherPlayer.run();
            })
            .setNegativeButton(english ? "Close" : "إغلاق", null).show();
    }

    /** Changes audio overrides only, preserving all video quality settings. */
    private void apply(Choice choice) {
        TrackSelectionParameters old = player.getTrackSelectionParameters();
        TrackSelectionParameters.Builder next = old.buildUpon().clearOverridesOfType(C.TRACK_TYPE_AUDIO);
        if (choice != null) next.setOverrideForType(new TrackSelectionOverride(choice.group, choice.index));
        TrackSelectionParameters selected = next.build();
        if (!selected.equals(old)) player.setTrackSelectionParameters(selected);
    }

    void syncPreference() {
        manual = null;
        onTracksChanged(player.getCurrentTracks());
    }

    static Choice preferred(List<Choice> options, String preferred) {
        if (preferred.isEmpty()) return null;
        for (Choice c : options) if (preferred.equals(c.language)) return c;
        return null;
    }

    /** Supported audio renditions only. Bitrate variants within one rendition are not extra audio options. */
    static List<Choice> choices(Tracks tracks) {
        List<Choice> options = new ArrayList<>();
        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() != C.TRACK_TYPE_AUDIO) continue;
            for (int i = 0; i < group.length; i++) {
                if (!group.isTrackSupported(i)) continue;
                Format format = group.getTrackFormat(i);
                Choice candidate = new Choice(group.getMediaTrackGroup(), i, format);
                boolean duplicate = false;
                if (group.isAdaptiveSupported()) {
                    for (Choice c : options) {
                        if (c.sameRendition(candidate)) { duplicate = true; break; }
                    }
                }
                if (!duplicate) options.add(candidate);
            }
        }
        return options;
    }

    static String languageOf(String language) {
        if (language == null || language.trim().isEmpty()) return NO_LANGUAGE;
        String tag = language.trim().replace('_', '-');
        String primary = Locale.forLanguageTag(tag).getLanguage().toLowerCase(Locale.ROOT);
        if ("ara".equals(primary)) return "ar";
        if ("eng".equals(primary)) return "en";
        return "und".equals(primary) || "zxx".equals(primary) || "mul".equals(primary) ? NO_LANGUAGE : primary;
    }

    static final class Choice {
        final TrackGroup group;
        final int index;
        final String language;
        final String label;
        final int role;

        Choice(TrackGroup group, int index, Format format) {
            this.group = group;
            this.index = index;
            this.language = languageOf(format.language);
            this.label = format.label == null ? "" : format.label.trim();
            this.role = format.roleFlags;
        }

        boolean sameRendition(Choice other) {
            return group == other.group && language.equals(other.language) && label.equals(other.label) && role == other.role;
        }

        boolean sameTrack(Choice other) {
            return other != null && index == other.index && group.equals(other.group);
        }

        String displayLanguage(boolean english) {
            String name;
            if ("ar".equals(language)) name = english ? "Arabic" : "عربي";
            else if ("en".equals(language)) name = "English";
            else if (language.isEmpty()) return label.isEmpty() ? (english ? "Unspecified language" : "لغة غير محددة") : label;
            else name = Locale.forLanguageTag(language).getDisplayLanguage(english ? Locale.ENGLISH : Locale.forLanguageTag("ar"));
            return label.isEmpty() || label.equalsIgnoreCase(name) ? name : name + " · " + label;
        }
    }
}

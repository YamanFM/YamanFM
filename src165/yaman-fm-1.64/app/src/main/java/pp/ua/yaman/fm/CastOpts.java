package pp.ua.yaman.fm;

import android.content.Context;
import com.google.android.gms.cast.framework.CastOptions;
import com.google.android.gms.cast.framework.OptionsProvider;
import com.google.android.gms.cast.framework.SessionProvider;
import java.util.List;

/** Cast options: the built-in Default Media Receiver, so no Cast app id or developer account is needed. */
public class CastOpts implements OptionsProvider {
    @Override public CastOptions getCastOptions(Context c) {
        return new CastOptions.Builder()
                .setReceiverApplicationId("CC1AD845")
                .build();
    }
    @Override public List<SessionProvider> getAdditionalSessionProviders(Context c) { return null; }
}

# Our own classes stay whole: the app is small and a few names are reached from the system
# (widget receivers, the Cast options provider named in the manifest).
-keep class pp.ua.yaman.fm.** { *; }

# Cast and its plumbing build objects by name at run time, so their classes stay intact.
-keep class com.google.android.gms.cast.** { *; }
-keep class com.google.android.gms.common.** { *; }
-keep class androidx.mediarouter.** { *; }
-dontwarn com.google.android.gms.**

# Keep the build inside this machine's time budget: shrink and rename, skip the slow optimisation pass.
# A full-optimisation build needs more CPU than one build here gets; see HANDOFF.md.
-dontoptimize

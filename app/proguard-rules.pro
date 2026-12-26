# Manifest components need to remain accessible to Android.
-keep class com.nihal.triberdrive.MainActivity { public <init>(); }
-keep class com.nihal.triberdrive.SessionAccessService { public <init>(); }

# Strip debug logs in release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Keep IronKey model/data/security classes intact under R8
-keep class com.ironkey.app.** { *; }

# SQLCipher
-keep class net.zetetic.** { *; }
-keep class net.zetetic.database.** { *; }

# BouncyCastle Argon2
-keep class org.bouncycastle.crypto.generators.Argon2BytesGenerator { *; }
-keep class org.bouncycastle.crypto.params.Argon2Parameters** { *; }
-dontwarn org.bouncycastle.**

# Room
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-dontwarn androidx.room.paging.**

# ZXing & CameraX
-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**

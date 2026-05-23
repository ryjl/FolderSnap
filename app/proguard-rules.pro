# Add project specific Proguard rules here.
# By default, R8 automatically loads consumer rules from libraries.

# Keep Room database schemas and builders safe
-keepclassmembers class * extends androidx.room.RoomDatabase {
    <init>(...);
}

# Keep Room generated implementations and entity names used by schema validation.
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class com.abumusa.multispace.data.db.** { *; }

# The optional cloud provider is loaded reflectively so the default build (no Firebase)
# keeps compiling; keep it when it is present.
-keep class com.abumusa.multispace.cloud.FirebaseCloudProvider { *; }

# Android components declared in the manifest.
-keep class com.abumusa.multispace.MultiSpaceApp { *; }
-keep class com.abumusa.multispace.engine.admin.MultiSpaceDeviceAdminReceiver { *; }
-keep class com.abumusa.multispace.engine.notif.MultiSpaceNotificationListener { *; }

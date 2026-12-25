# Project specific ProGuard/R8 rules (Stardust, v1.0.0 release).
# R8 full mode + resource shrinking are enabled in app/build.gradle.kts.
# No blanket -dontobfuscate: only genuinely missing/reflective members belong here.
#
# Keep-rule audit:
# - Room 2.8.5: androidx.room:room-runtime already ships a consumer proguard.txt with
#   `-keep class * extends androidx.room.RoomDatabase { void <init>(); }`, which covers
#   the generated StardustDatabase_Impl looked up by name in Room.getGeneratedImplementation().
#   Generated DAO/entity code (StarDao_Impl, CategoryDao_Impl, FocusSessionDao_Impl) calls
#   constructors and StardustConverters directly; StarStatus is read via entries/name, not reflection.
#   -> no app keep rules needed for Room entities/DAOs/converters.
# - Ktor 3.6.3 CIO: LanHttpServer calls embeddedServer(factory = CIO) directly (no ServiceLoader
#   engine lookup). LAN/Web/optical-darkroom JSON is encoded by the hand-written StardustJson +
#   LanJsonCodec; app code has no @Serializable/kotlinx.serialization serializer, so no serializer
#   keep rules are needed. (kotlinx-serialization-core is only a transitive library internal.)
# - Manifest components (StardustApp, MainActivity, QuickCaptureActivity, ShareReceiver,
#   StardustTileService, ShortcutPinReceiver, LanServerService): AAPT2's generated aapt_rules.txt
#   already keeps each class + its constructor. shortcuts.xml targets QuickCaptureActivity,
#   which is also a manifest component.
#
# Ktor's optional IDE-debugger detector (io.ktor.util.debug.IntellijIdeaDebugDetector) references
# desktop-only java.lang.management classes that do not exist on Android. R8 rejects these missing
# classes; the call is wrapped in a catch(Throwable) and is only a debug probe, so silence exactly
# those two references (this is not a keep rule and does not disable shrinking/obfuscation):
-dontwarn java.lang.management.ManagementFactory
-dontwarn java.lang.management.RuntimeMXBean

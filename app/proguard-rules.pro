# WebView invokes these methods by name from the bundled HTML.
-keepclassmembers class * { @android.webkit.JavascriptInterface <methods>; }
# The OCR library resolves its Java callbacks from native code.
-keep class com.googlecode.tesseract.android.** { *; }
# The release instrumentation APK exercises these app and course APIs across APKs.
-keep class app.shiyu.journal.** { *; }
-keep class app.van.timetable.domain.** { *; }
-keep class app.van.timetable.data.Store { *; }
-keep class app.van.timetable.system.Files { *; }
-keep class app.van.timetable.system.DocumentFiles { *; }
-keep class app.van.timetable.system.ImportedFile { *; }
-keep class app.van.timetable.system.Scheduler { *; }
-keep class app.van.timetable.ai.AiApi { *; }
-keep class app.van.timetable.ai.ApiConfig { *; }
-keep class app.van.timetable.ai.Task { *; }
-keep class app.van.timetable.ai.ChatReply { *; }
# Kotlin entry points called directly by the separately compiled course-import audit.
-keep class app.van.timetable.system.DocumentSource { *** getPages(...); }
-keep class kotlin.ResultKt* { *** throwOnFailure(...); }
-keep class kotlin.TuplesKt* { *** to(...); }
-keep class kotlin.Unit { *** INSTANCE; }
-keep class kotlin.collections.CollectionsKt* { *** collectionSizeOrDefault(...); *** emptyList(...); *** first(...); *** last(...); *** listOf(...); *** single(...); }
-keep class kotlin.collections.IntIterator { *** nextInt(...); }
-keep class kotlin.coroutines.intrinsics.IntrinsicsKt* { *** getCOROUTINE_SUSPENDED(...); }
-keep class kotlin.coroutines.jvm.internal.Boxing { *** boxBoolean(...); *** boxInt(...); *** boxLong(...); }
-keep class kotlin.coroutines.jvm.internal.ContinuationImpl { <init>(...); }
-keep class kotlin.coroutines.jvm.internal.SpillingKt* { *** nullOutSpilledVariable(...); }
-keep class kotlin.coroutines.jvm.internal.SuspendLambda { <init>(...); }
-keep class kotlin.io.ByteStreamsKt* { *** copyTo$default(...); }
-keep class kotlin.io.CloseableKt* { *** closeFinally(...); }
-keep class kotlin.io.FilesKt* { *** writeText$default(...); }
-keep class kotlin.jvm.functions.Function1 { *** invoke(...); }
-keep class kotlin.jvm.internal.Intrinsics { *** areEqual(...); *** checkNotNull(...); *** checkNotNullExpressionValue(...); *** checkNotNullParameter(...); }
-keep class kotlin.jvm.internal.Ref$LongRef { *** element; <init>(...); }
-keep class kotlin.ranges.RangesKt* { *** coerceAtMost(...); *** until(...); }
-keep class kotlin.text.StringsKt* { *** contains$default(...); }
-keep class kotlinx.coroutines.BuildersKt* { *** runBlocking$default(...); *** runBlocking(...); }
-keep class kotlinx.coroutines.DelayKt* { *** delay(...); }
-keep class kotlinx.coroutines.Dispatchers { *** getIO(...); }
-keep class kotlinx.coroutines.TimeoutKt* { *** withTimeout(...); }

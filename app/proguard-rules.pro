# ============================================================
# 静连 App — R8 混淆保留规则
# ============================================================

# ---------- Shizuku（Binder/AIDL，混淆后会导致命令执行失效，必须完整保留） ----------
-keep class rikka.shizuku.** { *; }
-keep class dev.rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
-keep class moe.shizuku.server.** { *; }
# AIDL 生成的 Stub/Proxy 接口（IRemoteProcess / IShizukuService）
-keep class moe.shizuku.server.IShizukuService { *; }
-keep class moe.shizuku.server.IShizukuService$Stub { *; }
-keep class moe.shizuku.server.IRemoteProcess { *; }
-keep class moe.shizuku.server.IRemoteProcess$Stub { *; }
# 保留 Binder 接口的 transact 相关（防止 Parcel 反序列化失败）
-keepclassmembers class * extends android.os.IInterface {
    <methods>;
}

# ---------- OkHttp / Okio ----------
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class okhttp3.** { *; }
-keep class okio.** { *; }
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.bouncycastle.jsse.**
-dontwarn org.openjsse.**
-dontwarn org.codehaus.mojo.animal_sniffer.**

# ---------- EncryptedSharedPreferences（Tink）----------
-keep class androidx.security.crypto.** { *; }
-keep class com.google.crypto.tink.** { *; }
-dontwarn com.google.crypto.tink.**
-dontwarn javax.annotation.**
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.protobuf.**

# ---------- JSON（org.json / JSONObject 反射） ----------
-keep class org.json.** { *; }
-dontwarn org.json.**

# ---------- Kotlin 协程 ----------
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-dontwarn kotlinx.coroutines.**

# ---------- Kotlin 标准库反射（避免 data class copy/equals 失效） ----------
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-keep class kotlin.Metadata { *; }
-dontwarn kotlin.**

# ---------- Compose（一般不需要，但保留以防状态类被误删） ----------
-dontwarn androidx.compose.**

# ---------- 本项目数据模型（AuthConfig 的 JSON 序列化依赖字段名） ----------
# 若 toJson/fromJson 用 optString 按字段名读取，字段名被混淆不影响（用的是硬编码 key）。
# 但 data class 的 copy/component 方法若被 R8 内联可能影响，保守保留。
-keep class com.nua.campusauth.data.model.** { *; }

# ---------- 保留注解与泛型签名（Binder/Parcelable/WebView JS Bridge 需要） ----------
-keepattributes *Annotation*, JavascriptInterface
-keepattributes RuntimeVisibleAnnotations
-keepattributes RuntimeInvisibleAnnotations

# ---------- WebView JS 桥接（防止 R8 在 Release 包中混淆/裁剪协议探测回调） ----------
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.nua.campusauth.probe.ProbeJsBridge { *; }

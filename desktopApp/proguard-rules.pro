# Windows 版の難読化規則（→ docs/adr/0060）
#
# **ここに書き漏らすと、配布物でだけ落ちる。** コンパイルも起動も通るので、
# 気づくのは実際にその経路を通したとき。docs/09 §6 の確認手順を必ず通すこと。

# ---- 追跡できる状態を保つ -------------------------------------------------
#
# 難読化してもスタックトレースの行番号は残す（ADR-0060 決定4）。
# 消すと利用者から受け取ったトレースから原因を追えない。
# 2026-08-13 の ActiveParent の件は行番号から辿り着いた（ADR-0057）。
-keepattributes SourceFile,LineNumberTable

# 総称型・注釈・内部クラスの情報。Retrofit と kotlinx.serialization が読む。
-keepattributes Signature,InnerClasses,EnclosingMethod
-keepattributes RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations
-keepattributes AnnotationDefault

# ---- FFM の名前引き -------------------------------------------------------
#
# **一番たちが悪い。** MiniAudioStreamSource が `MethodHandles.findVirtual` で
# "read" / "seek" を**文字列で**引いている。改名されると NoSuchMethodException だが、
# 落ちるのは**曲をストリームした瞬間**で、起動もログインも一覧も通ってしまう。
#
# 引いているのは**インターフェース**（docs/adr/0069 決定4）。実装が2つに増えたので、
# 口と実装の**両方**を残す。インターフェースだけ残しても、実装側が改名されれば
# 呼び先が無くなる。
-keep interface com.mixednuts.nutplayer.desktop.stream.AudioBytes {
    public int read(java.lang.foreign.MemorySegment, int);
    public int seek(long);
}

-keepclassmembers class * implements com.mixednuts.nutplayer.desktop.stream.AudioBytes {
    public int read(java.lang.foreign.MemorySegment, int);
    public int seek(long);
}

# **`invokeExact` は signature-polymorphic**。呼び出し側の記述子がそのまま意味を持つ
# 特別なメソッドで、ProGuard は「そんな引数のメソッドは無い」と言ってくる。
# 実際には JVM が解決するので、この警告は正しくない。黙らせる。
-dontwarn java.lang.invoke.**

# ---- Retrofit -------------------------------------------------------------
#
# 注釈と総称型からプロキシを組み立てる。interface が消えると通信が全滅する。
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation

-keep interface com.mixednuts.nutplayer.remote.api.** { *; }
-keepclassmembers,allowshrinking,allowobfuscation interface com.mixednuts.nutplayer.remote.api.** {
    @retrofit2.http.* <methods>;
}

-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn retrofit2.**
-dontwarn javax.annotation.**

# ---- kotlinx.serialization ------------------------------------------------
#
# `@Serializable` から生成される `$serializer` が消えると、
# 設定・セッション・プレイリストのどれも読めなくなる。
# **黙って壊れる。** PlaylistStore は読めないファイルを退避するので、
# 利用者からは「プレイリストが消えた」ように見える。
-keepattributes *Annotation*

-keepclassmembers class ** {
    *** Companion;
}
-keepclasseswithmembers class ** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class com.mixednuts.nutplayer.**$$serializer { *; }
-keepclassmembers class com.mixednuts.nutplayer.** {
    *** Companion;
    *** INSTANCE;
}

-dontwarn kotlinx.serialization.**

# ---- Compose / Skiko ------------------------------------------------------
#
# ネイティブの読み込みと、実行時に名前で引く部分。
-keep class org.jetbrains.skia.** { *; }
-keep class org.jetbrains.skiko.** { *; }
-dontwarn org.jetbrains.skia.**
-dontwarn org.jetbrains.skiko.**

# ---- Kotlin ---------------------------------------------------------------
-dontwarn kotlin.**
-dontwarn kotlinx.coroutines.**

# コルーチンのデバッグ用プローブ。消えると落ちる版がある。
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}

# ---- 入口 -----------------------------------------------------------------
#
# jpackage が呼ぶ main。改名されると起動できない。
-keep class com.mixednuts.nutplayer.desktop.MainKt {
    public static void main(java.lang.String[]);
}

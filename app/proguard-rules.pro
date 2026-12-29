-keepattributes Signature,InnerClasses,EnclosingMethod
-renamesourcefileattribute ''
-repackageclasses 'o'
-allowaccessmodification
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
}

# gRPC (OkHttp transport, NameResolver SPI, LoadBalancer SPI)
-keep class io.grpc.ManagedChannelProvider { *; }
-keep class io.grpc.NameResolverProvider { *; }
-keep class io.grpc.LoadBalancerProvider { *; }
-keep class io.grpc.ServerProvider { *; }
-keep class * extends io.grpc.ManagedChannelProvider { *; }
-keep class * extends io.grpc.NameResolverProvider { *; }
-keep class * extends io.grpc.LoadBalancerProvider { *; }
-keep class * extends io.grpc.ServerProvider { *; }
-keep class io.grpc.okhttp.** { *; }
-keep class io.grpc.internal.** { *; }
-dontwarn io.grpc.**
-dontwarn javax.annotation.**
-dontwarn javax.naming.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
-dontwarn com.google.j2objc.annotations.**
-dontwarn com.google.errorprone.annotations.**

# Kadb & BouncyCastle X.509/RSA/SPAKE2
-keep class com.flyfishxu.kadb.cert.KadbCert { *; }
-keep class com.flyfishxu.kadb.cert.CertUtils { *; }
-keepclassmembers class com.flyfishxu.kadb.** { *; }
-dontwarn com.flyfishxu.kadb.**

-keep class org.bouncycastle.jce.provider.BouncyCastleProvider { *; }
-keep class org.bouncycastle.jcajce.provider.digest.** { *; }
-keep class org.bouncycastle.jcajce.provider.asymmetric.rsa.** { *; }
-keep class org.bouncycastle.jcajce.provider.asymmetric.RSA** { *; }
-keep class org.bouncycastle.jcajce.provider.asymmetric.x509.** { *; }
-keep class org.bouncycastle.jcajce.provider.asymmetric.X509** { *; }
-keep class org.bouncycastle.cert.** { *; }
-keep class org.bouncycastle.operator.** { *; }
-dontwarn org.bouncycastle.**

# OkHttp, Okio & Kotlin
-dontwarn okhttp3.**
-dontwarn okio.**
-keepclassmembers class * {
    @kotlin.jvm.Volatile <fields>;
}
-dontwarn kotlin.**
-dontwarn kotlinx.**

# Optional extensions
-keep class dev.sola.OlaMapFixTab {
    public static void attach(android.app.Activity, dev.sola.Conn, dev.sola.Bus, dev.sola.PanelDeck, dev.sola.Ui$RouteGroup);
}
-keep class dev.sola.EcuConfigPanels {
    public <init>(dev.sola.TestingTab, android.app.Activity, dev.sola.Conn, dev.sola.Bus, dev.sola.PanelDeck);
}
-dontwarn dev.sola.OlaMapFixTab
-dontwarn dev.sola.EcuConfigPanels

# JavaScript-Schnittstelle der WebView erhalten
-keepclassmembers class com.lebensmitteldruck.app.AppBridge {
    @android.webkit.JavascriptInterface <methods>;
}

# Giu nguyen cau noi JavaScript cho WebView o ban Release
-keepattributes JavascriptInterface
-keepattributes *Annotation*
-keepclassmembers class vn.lichviet.offline.MainActivity$AndroidBridge {
    @android.webkit.JavascriptInterface <methods>;
}
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Giu toan bo 5 Widget va cac Receiver he thong
-keep public class vn.lichviet.offline.LichVietWidget4x1
-keep public class vn.lichviet.offline.LichVietWidget2x1
-keep public class vn.lichviet.offline.LichVietWidget2x2
-keep public class vn.lichviet.offline.LichVietWidget4x2
-keep public class vn.lichviet.offline.LichVietWidget4x3
-keep public class vn.lichviet.offline.ReminderReceiver
-keep public class vn.lichviet.offline.SystemEventReceiver

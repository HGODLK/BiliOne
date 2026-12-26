# 网页验证码回传结果用的桥，名字要和网页里写的一样。
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# 崩溃日志里能看到行号。
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

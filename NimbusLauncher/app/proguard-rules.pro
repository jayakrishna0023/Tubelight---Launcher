# Services and activities are kept automatically through the manifest.
# Keep custom views' constructors in case they are ever inflated from XML.
-keepclassmembers class * extends android.view.View {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
}
-dontwarn org.jetbrains.annotations.**

-keep class eu.faircode.netguard.** { *; }

-keepclasseswithmembernames class * {
    native <methods>;
}

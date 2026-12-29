# NetGard native engine: the JNI library resolves its Java methods and
# fields BY NAME from C code (Java_eu_faircode_netguard_ServiceSinkhole_*
# symbols, plus GetMethodID/GetFieldID lookups for the Packet, Allowed,
# Usage and ResourceRecord DTOs and the ServiceSinkhole callbacks).
# Renaming or removing any of them silently breaks traffic forwarding
# in minified builds, so keep the whole package untouched.
-keep class eu.faircode.netguard.** { *; }

# Native method declarations must survive both shrinking and renaming
# (the matching C symbols are generated from these exact signatures).
-keepclasseswithmembernames class * {
    native <methods>;
}

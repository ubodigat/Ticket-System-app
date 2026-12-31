# kotlinx-datetime's JVM implementation references ZoneRulesProvider from JDK internals.
# Android exposes time-zone rules through ZoneId/ZoneRules but hides this provider.
# This rule only permits compilation; it does not prove that every date/time path is safe.
# Verify date/time flows on a signed, minified release build before production.
-dontwarn java.time.zone.ZoneRulesProvider

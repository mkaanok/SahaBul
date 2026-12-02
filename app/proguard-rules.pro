# Firestore, model sınıflarını yansıma (reflection) ile okur/yazar: isimleri korunmalı
-keep class com.halisaha.app.data.model.** { *; }
# Gson, API cevap sınıflarını yansıma ile doldurur
-keep class com.halisaha.app.data.remote.** { *; }
-keepattributes Signature, *Annotation*

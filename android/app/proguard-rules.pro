# R8 keeps what kotlinx.serialization and Firebase ask for through their own consumer rules.

# PdfBox-Android's JPXFilter refers to an optional JPEG 2000 codec (com.gemalto.jp2) that the app does not ship;
# a JPX image inside a PDF is then left unread. R8 wrote these two lines in missing_rules.txt.
-dontwarn com.gemalto.jp2.JP2Decoder
-dontwarn com.gemalto.jp2.JP2Encoder

# A typed answer on the phone: firebase-ai-ondevice builds the name of X_MlKitCompanion from X's run time name
# (Class.forName), so every answer class keeps its name. Renamed, every typed read on the phone failed before the model
# was asked, in release builds only (25 Nov 2026). The build's typedAnswerNames check fails if one is renamed.
-keepnames class com.midknightltd.highwaterlist.data.*Answer

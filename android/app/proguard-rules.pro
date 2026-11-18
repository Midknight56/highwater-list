# R8 keeps what kotlinx.serialization and Firebase ask for through their own consumer rules.

# PdfBox-Android's JPXFilter refers to an optional JPEG 2000 codec (com.gemalto.jp2) that the app does not ship;
# a JPX image inside a PDF is then left unread. R8 wrote these two lines in missing_rules.txt.
-dontwarn com.gemalto.jp2.JP2Decoder
-dontwarn com.gemalto.jp2.JP2Encoder

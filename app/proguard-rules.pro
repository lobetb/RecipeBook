# R8 rules for RecipeBook. Room, Hilt, Compose, Coil and Gson ship their own rules;
# these cover what the app itself does by reflection or by name.

# Readable stack traces in Play Console crash reports (with the uploaded mapping file).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Gson needs generic signatures for TypeToken<List<String>> (instructions in the database).
-keepattributes Signature
-keepattributes *Annotation*

# Shared recipe files (.recipebook JSON) are (de)serialized by Gson through reflection: the field
# names are the file format, so they must never be renamed or removed.
-keep class com.blobet.recipebook.util.RecipeSharePayload { *; }
-keep class com.blobet.recipebook.util.RecipeSharePayload$* { *; }

# Enums are saved in preferences by name (layout, sort, unit system...): keep their names so a
# new build still reads settings saved by the previous one.
-keepclassmembers enum com.blobet.recipebook.** {
    <fields>;
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

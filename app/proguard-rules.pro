# Framework entry points instantiated from the manifest. Keep only the public constructors.
-keep,allowoptimization class app.rinmado.palette.RecommendedWidget { public <init>(); }
-keep,allowoptimization class app.rinmado.palette.PaletteWidgets$Search { public <init>(); }
-keep,allowoptimization class app.rinmado.palette.NoticeListener { public <init>(); }

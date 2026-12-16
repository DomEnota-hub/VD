"""Gallery route regressions: old viewers cannot survive; the live chrome owns the audited control."""
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "app/src/main/java/com/domenota/arcanum"

class MlViewerRouteTest(unittest.TestCase):
    def test_only_new_media_route(self):
        for name in ("PhotoViewer.kt", "PrivateVideoViewer.kt", "VideoAnnotations.kt"):
            self.assertFalse((SRC / name).exists(), name)
        all_sources = "\n".join(p.read_text(encoding="utf-8") for p in SRC.rglob("*.kt"))
        for old in ("MLVideoControls(", "PrivateZoomablePhoto(", "PrivateVideoViewer(", "PhotoViewer("):
            # PhotoViewer( is not a suffix of the new route or its implementation.
            self.assertNotIn(old, all_sources, old)
        browser = (SRC / "LibraryBrowser.kt").read_text(encoding="utf-8")
        self.assertIn('"IMAGE", "VIDEO" -> RootViewerPortal { key(item.id)', browser)
        root = (SRC / "ArcanumRoot.kt").read_text(encoding="utf-8")
        portal = (SRC / "RootChrome.kt").read_text(encoding="utf-8")
        self.assertIn("if(libraryAuthorized?.invoke()==true) chrome.viewer?.let", root)
        self.assertIn("Modifier.matchParentSize().background(Color.Black)", root)
        self.assertIn("CompositionLocalProvider(LocalViewerInActivity provides true) {slot.content()}", root)
        self.assertIn("root.viewer=slot", portal)
        self.assertIn("onDispose {if(root.viewer?.token===token)root.viewer=null}", portal)
        self.assertIn("ArcanumMediaViewer(item, contextRows", browser)

    def test_donor_and_ownership_guard(self):
        core = (SRC / "MlViewerCore.kt").read_text(encoding="utf-8")
        viewer = (SRC / "ArcanumMediaViewer.kt").read_text(encoding="utf-8")
        self.assertIn("7f72377bd6c7be8d2264d8825a19350246047de5", core)
        self.assertIn("fun LocalVideoPlayer(", core)
        self.assertIn("fun ZoomablePhoto(", core)
        chrome = (SRC / "GalleryVideoChrome.kt").read_text(encoding="utf-8")
        self.assertIn("GalleryVideoChrome(", core)
        self.assertIn("AppSlider(", chrome)
        native = (SRC / "NativeVideoHost.kt").read_text(encoding="utf-8")
        self.assertIn("useController = false", native)
        self.assertIn("NativeVideoHost(viewContext", core)
        self.assertIn("if(!view.isAttachedToWindow || !view.isLaidOut", native)
        self.assertIn("if(!authorized())", native)
        self.assertIn("post(reconcile)", native)
        self.assertIn("cancelPending()", native)
        self.assertIn("target.prepare()", native)
        self.assertIn("38ced7faf658e82b8f486090f504bbda9804d592", viewer)
        # The host now delegates both strips to one overlay. Follow the live
        # invocation, then verify the actual lower-panel call in that component,
        # not merely the existence of a GalleryV10Bottom declaration.
        self.assertIn("ViewerActionOverlay(", viewer)
        self.assertIn("visible=chrome && !locked && !fullscreen", viewer)
        self.assertIn('video=item.kind=="VIDEO",landscape=isLandscape', viewer)
        overlays = (SRC / "GalleryViewerV10Chrome.kt").read_text(encoding="utf-8")
        overlay = overlays.split("internal fun BoxScope.ViewerActionOverlay(", 1)[1]
        overlay = overlay.split("private fun GalleryVideoHeader(", 1)[0]
        self.assertIn("if(!visible)return", overlay)
        self.assertIn("if(video)GalleryVideoHeader(", overlay)
        self.assertIn("else GalleryV10Header(", overlay)
        self.assertIn("if(!video || !landscape)Box(Modifier.align(Alignment.BottomCenter)", overlay)
        self.assertIn("GalleryV10Bottom(favorite,onShare,onTags,onFavorite,onDelete,onMenu)", overlay)
        self.assertIn("galleryChromeState=chromeState", viewer)
        self.assertIn("var chromeVisible by (galleryChromeState ?: localChromeState)", core)
        self.assertIn("GalleryV10Popup(", viewer)
        self.assertIn("ViewerMetadataField.TAGS", viewer)
        icons = (SRC / "GalleryViewerV10Icons.kt").read_text(encoding="utf-8")
        for key in ("share", "heart", "trash", "more", "rotate", "lock"):
            self.assertIn(f'"{key}" to "', icons)
        for key in ("photoedit", "cut", "wallpaper", "cast", "open"):
            self.assertNotIn(f'"{key}" to "', icons)
        self.assertIn("FileDataSource.Factory()", core)
        self.assertIn('ownedViewerFile(context,row,"VIDEO")', viewer)
        self.assertIn("photos.canView()", core)
        self.assertIn("ViewerViewportWindow(onBack)", viewer)
        self.assertIn("if(LocalViewerInActivity.current)content() else ProtectedFullscreenWindow", viewer)
        window = (SRC / "ProtectedFullscreenWindow.kt").read_text(encoding="utf-8")
        self.assertIn("securePolicy = SecureFlagPolicy.Inherit", window)
        # Full-width Compose measurement replaces the competing imperative
        # window layout. Guard the new owner, full viewport, and inherited security.
        self.assertIn("usePlatformDefaultWidth = false", window)
        self.assertIn("Box(Modifier.fillMaxSize()", window)
        self.assertNotIn(".setLayout(", window)
        self.assertNotIn("WindowManager.LayoutParams.MATCH_PARENT", window)
        self.assertIn("decorFitsSystemWindows = false", window)
        self.assertIn("if (immersive) Modifier else", window)
        self.assertIn("protectedDialogSafeModifier(owner,fullEditor)", window)
        self.assertIn("Modifier.absolutePadding(", window)
        self.assertIn(".consumeWindowInsets(WindowInsets(", window)
        activity = (SRC / "MainActivity.kt").read_text(encoding="utf-8")
        self.assertIn("window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)", activity)
        self.assertNotIn("clearFlags(", viewer)
        self.assertNotIn("clearFlags(", window)
        self.assertIn("if (!authorized()) return", viewer)
        self.assertIn("if (view.player !== target)", native)
        self.assertIn("playerHost[0]?.dispose()", core)
        self.assertIn("app:surface_type=\"texture_view\"", (ROOT / "app/src/main/res/layout/ml_gallery_player_view.xml").read_text(encoding="utf-8"))
        self.assertIn("onRelease = { released ->", core)
        self.assertIn("LocalVideoPlayer(", viewer)
        self.assertIn("ZoomablePhoto(", viewer)
        self.assertNotIn("Начать сначала", core)
        self.assertNotIn("Продолжить просмотр", core)
        self.assertNotIn("VideoMarkerToolbar(", viewer)

if __name__ == "__main__":
    unittest.main()

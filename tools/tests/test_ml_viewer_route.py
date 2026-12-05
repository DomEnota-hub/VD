"""V3 regressions: the obsolete implementations must not survive as fallbacks."""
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
        self.assertIn('"IMAGE", "VIDEO" -> key(item.id)', browser)
        self.assertIn("ArcanumMediaViewer(item, contextRows", browser)

    def test_donor_and_ownership_guard(self):
        core = (SRC / "MlViewerCore.kt").read_text(encoding="utf-8")
        viewer = (SRC / "ArcanumMediaViewer.kt").read_text(encoding="utf-8")
        self.assertIn("7f72377bd6c7be8d2264d8825a19350246047de5", core)
        self.assertIn("fun LocalVideoPlayer(", core)
        self.assertIn("fun ZoomablePhoto(", core)
        self.assertIn("AppSlider(", core)
        self.assertIn("FileDataSource.Factory()", core)
        self.assertIn('ownedViewerFile(context,row,"VIDEO")', viewer)
        self.assertIn("photos.canView()", core)
        self.assertIn("SecureFlagPolicy.Inherit", viewer)
        self.assertIn("LocalVideoPlayer(", viewer)
        self.assertIn("ZoomablePhoto(", viewer)
        self.assertNotIn("Начать сначала", core)
        self.assertNotIn("Продолжить просмотр", core)
        self.assertNotIn("VideoMarkerToolbar(", viewer)

if __name__ == "__main__":
    unittest.main()

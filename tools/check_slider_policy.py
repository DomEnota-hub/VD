"""UI-001. Mandatory fail-closed source guard for slider appearance.

No platform/default seek control in application sources. One audited implementation
uses the Material input semantics with BOTH drawing slots explicitly replaced.
The exact implementation is locked, not just its name or the presence of a comment.
"""
import re
import sys
from pathlib import Path

COMPONENT = "core/designsystem/src/main/java/com/domenota/arcanum/designsystem/AppSlider.kt"
APPROVED_SOURCE = "package com.domenota.arcanum.designsystem\n\nimport androidx.compose.foundation.Canvas\nimport androidx.compose.foundation.background\nimport androidx.compose.foundation.layout.Box\nimport androidx.compose.foundation.layout.fillMaxWidth\nimport androidx.compose.foundation.layout.height\nimport androidx.compose.foundation.layout.size\nimport androidx.compose.foundation.shape.CircleShape\nimport androidx.compose.material3.ExperimentalMaterial3Api\nimport androidx.compose.material3.MaterialTheme\nimport androidx.compose.material3.Slider\nimport androidx.compose.runtime.Composable\nimport androidx.compose.ui.Modifier\nimport androidx.compose.ui.geometry.Offset\nimport androidx.compose.ui.graphics.Color\nimport androidx.compose.ui.graphics.StrokeCap\nimport androidx.compose.ui.unit.dp\n\n// UI-001: ML round thumb and continuous thin track. No default handle.\n@OptIn(ExperimentalMaterial3Api::class)\n@Composable\nfun AppSlider(\n    value: Float,\n    onValueChange: (Float) -> Unit,\n    modifier: Modifier = Modifier,\n    enabled: Boolean = true,\n    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,\n    onValueChangeFinished: (() -> Unit)? = null,\n    activeColor: Color = MaterialTheme.colorScheme.primary,\n    inactiveColor: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .3f),\n) {\n    val color = activeColor.copy(alpha = if (enabled) 1f else .4f)\n    Slider(\n        value = value, onValueChange = onValueChange, modifier = modifier,\n        enabled = enabled, valueRange = valueRange, onValueChangeFinished = onValueChangeFinished,\n        thumb = { Box(Modifier.size(12.dp).background(color, CircleShape)) },\n        track = { state ->\n            Canvas(Modifier.fillMaxWidth().height(12.dp)) {\n                val fraction = ((state.value - valueRange.start) /\n                    (valueRange.endInclusive - valueRange.start).coerceAtLeast(.0001f)).coerceIn(0f, 1f)\n                val from = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr) 0f else size.width\n                val to = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr) size.width else 0f\n                drawLine(inactiveColor, Offset(from, size.height / 2), Offset(to, size.height / 2),\n                    strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)\n                if (fraction > 0f) drawLine(color, Offset(from, size.height / 2),\n                    Offset(from + (to - from) * fraction, size.height / 2),\n                    strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)\n            }\n        },\n    )\n}\n"
FORBIDDEN = re.compile(
    r"\b(?:Slider|RangeSlider|VerticalSlider|SliderDefaults|RangeSliderState|SliderState|SeekBar|AppCompatSeekBar|TimeBar|DefaultTimeBar)\b"
)
EXCLUDED_DIRS = {".git", ".gradle", ".idea", ".working", "build", "node_modules", "__pycache__"}
TEST_SOURCE_SETS = {"test", "androidTest", "testFixtures", "commonTest", "jvmTest", "androidUnitTest", "androidInstrumentedTest"}

def violations(root):
    root = Path(root)
    errors = []
    approved = root / COMPONENT
    if not approved.is_file() or approved.read_text(encoding="utf-8") != APPROVED_SOURCE:
        errors.append(f"{COMPONENT}: audited round-control implementation missing or changed")
    for path in sorted(root.rglob("*")):
        rel = path.relative_to(root)
        parts = rel.parts
        if any(part in EXCLUDED_DIRS for part in parts) or "src" not in parts:
            continue
        source_index = parts.index("src") + 1
        if source_index >= len(parts):
            continue
        source_set = parts[source_index]
        if source_set in TEST_SOURCE_SETS or source_set.startswith(("test", "androidTest")):
            continue
        if not path.is_file() or path.suffix not in {".kt", ".java", ".xml"}:
            continue
        if rel.as_posix() == COMPONENT:
            continue
        for line_no, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
            # Deliberately conservative: includes aliases, qualified names, XML and comments.
            if FORBIDDEN.search(line):
                errors.append(f"{rel.as_posix()}:{line_no}: forbidden raw slider control")
    return errors

def main():
    root = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).resolve().parents[1]
    errors = violations(root)
    if errors:
        print("FATAL UI-001: vertical/default slider is forbidden; use audited AppSlider.", file=sys.stderr)
        print("\n".join(errors), file=sys.stderr)
        return 1
    print("PASS UI-001: approved round thumb / thin continuous track; no raw slider controls")
    return 0

if __name__ == "__main__":
    sys.exit(main())

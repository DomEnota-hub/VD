"""UI-001. Mandatory fail-closed source guard for slider appearance.

No platform/default seek control in application sources. One audited implementation
uses empty Material drawing slots by default and an audited explicit player touch band.
The exact implementation is locked, not just its name or the presence of a comment.
"""
import re
import sys
from pathlib import Path

COMPONENT = "core/designsystem/src/main/java/com/domenota/arcanum/designsystem/AppSlider.kt"
APPROVED_SOURCE = "package com.domenota.arcanum.designsystem\n\nimport androidx.compose.foundation.Canvas\nimport androidx.compose.foundation.gestures.awaitEachGesture\nimport androidx.compose.foundation.gestures.awaitFirstDown\nimport androidx.compose.foundation.layout.Box\nimport androidx.compose.foundation.layout.fillMaxWidth\nimport androidx.compose.foundation.layout.height\nimport androidx.compose.foundation.layout.size\nimport androidx.compose.material3.ExperimentalMaterial3Api\nimport androidx.compose.material3.MaterialTheme\nimport androidx.compose.material3.Slider\nimport androidx.compose.runtime.Composable\nimport androidx.compose.runtime.getValue\nimport androidx.compose.runtime.rememberUpdatedState\nimport androidx.compose.ui.Alignment\nimport androidx.compose.ui.Modifier\nimport androidx.compose.ui.geometry.Offset\nimport androidx.compose.ui.graphics.Color\nimport androidx.compose.ui.graphics.StrokeCap\nimport androidx.compose.ui.input.pointer.pointerInput\nimport androidx.compose.ui.platform.LocalLayoutDirection\nimport androidx.compose.ui.semantics.ProgressBarRangeInfo\nimport androidx.compose.ui.semantics.disabled\nimport androidx.compose.ui.semantics.progressBarRangeInfo\nimport androidx.compose.ui.semantics.semantics\nimport androidx.compose.ui.semantics.setProgress\nimport androidx.compose.ui.unit.LayoutDirection\nimport androidx.compose.ui.unit.dp\nimport kotlin.math.min\n\n// UI-001: Material input/semantics by default; the player may use an explicit touch band.\n// One Canvas owns the complete visual geometry, including the round thumb.\n@OptIn(ExperimentalMaterial3Api::class)\n@Composable\nfun AppSlider(\n    value: Float,\n    onValueChange: (Float) -> Unit,\n    modifier: Modifier = Modifier,\n    enabled: Boolean = true,\n    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,\n    onValueChangeFinished: (() -> Unit)? = null,\n    activeColor: Color = MaterialTheme.colorScheme.primary,\n    inactiveColor: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .3f),\n    fullBandInput: Boolean = false,\n    onValueChangeCancelled: (() -> Unit)? = null,\n) {\n    val color = activeColor.copy(alpha = if (enabled) 1f else .4f)\n    val fraction = ((value - valueRange.start) /\n        (valueRange.endInclusive - valueRange.start).coerceAtLeast(.0001f)).coerceIn(0f,1f)\n    val latestChange by rememberUpdatedState(onValueChange)\n    val latestFinish by rememberUpdatedState(onValueChangeFinished)\n    val latestCancel by rememberUpdatedState(onValueChangeCancelled)\n    val direction=LocalLayoutDirection.current\n    Box(if(fullBandInput)modifier.height(48.dp) else modifier,contentAlignment=Alignment.Center) {\n        if(!fullBandInput)Slider(\n            value=value,onValueChange=onValueChange,modifier=Modifier.fillMaxWidth(),\n            enabled=enabled,valueRange=valueRange,onValueChangeFinished=onValueChangeFinished,\n            thumb={Box(Modifier.size(12.dp))},\n            track={Box(Modifier.fillMaxWidth().height(12.dp))},\n        )\n        // Only the visible timeline uses this hit path. Ownership is established\n        // by the first down; movement outside the band does not transfer it.\n        val band=if(fullBandInput) Modifier.semantics {\n            progressBarRangeInfo=ProgressBarRangeInfo(value.coerceIn(valueRange.start,valueRange.endInclusive),valueRange)\n            if(!enabled)disabled() else setProgress { requested ->\n                latestChange(requested.coerceIn(valueRange.start,valueRange.endInclusive))\n                latestFinish?.invoke()\n                true\n            }\n        }.then(if(enabled)Modifier.pointerInput(valueRange,direction) {\n            fun valueAt(x:Float):Float {\n                val radius=min(6.dp.toPx(),min(size.width.toFloat(),size.height.toFloat())/2f)\n                val travel=(size.width-2f*radius).coerceAtLeast(1f)\n                val ltr=((x-radius)/travel).coerceIn(0f,1f)\n                val position=if(direction==LayoutDirection.Ltr)ltr else 1f-ltr\n                return valueRange.start+position*(valueRange.endInclusive-valueRange.start)\n            }\n            awaitEachGesture {\n                val down=awaitFirstDown(requireUnconsumed=true)\n                if(down.position.x !in 0f..size.width.toFloat() ||\n                    down.position.y !in 0f..size.height.toFloat())return@awaitEachGesture\n                down.consume()\n                var committed=false\n                try {\n                    latestChange(valueAt(down.position.x))\n                    while(true){\n                        val event=awaitPointerEvent()\n                        val change=event.changes.firstOrNull{it.id==down.id} ?: break\n                        if(change.isConsumed)break\n                        change.consume()\n                        latestChange(valueAt(change.position.x))\n                        if(!change.pressed){\n                            committed=true\n                            latestFinish?.invoke()\n                            break\n                        }\n                    }\n                }finally{\n                    if(!committed)latestCancel?.invoke()\n                }\n            }\n        } else Modifier) else Modifier\n        Canvas(Modifier.matchParentSize().then(band)) {\n            val radius=min(6.dp.toPx(),min(size.width,size.height)/2f)\n            val left=radius\n            val right=size.width-radius\n            val from=if(layoutDirection==LayoutDirection.Ltr)left else right\n            val to=if(layoutDirection==LayoutDirection.Ltr)right else left\n            val centerY=size.height/2f\n            val x=from+(to-from)*fraction\n            val center=Offset(x,centerY)\n            drawLine(inactiveColor,Offset(from,centerY),Offset(to,centerY),\n                strokeWidth=4.dp.toPx(),cap=StrokeCap.Round)\n            if(fraction>0f)drawLine(color,Offset(from,centerY),center,\n                strokeWidth=4.dp.toPx(),cap=StrokeCap.Round)\n            drawCircle(color,radius,center)\n        }\n    }\n}\n"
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
